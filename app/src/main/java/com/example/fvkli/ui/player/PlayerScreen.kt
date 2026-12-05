package com.example.fvkli.ui.player

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.fvkli.R
import com.example.fvkli.core.util.TimeUtils
import com.example.fvkli.models.Track
import com.example.fvkli.player.AudioPlayer
import com.example.fvkli.ui.components.common.FloatingMenuCard
import com.example.fvkli.ui.components.common.FloatingMenuDivider
import com.example.fvkli.ui.components.common.FloatingMenuRow
import com.example.fvkli.ui.theme.FvkColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.text.style.TextAlign
import com.example.fvkli.ui.components.common.PlaybackIcons
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
private val SPEED_PRESETS = listOf(0.75f, 1.0f, 1.5f, 2.0f)

@Composable
fun PlayerScreen(
    visible: Boolean,
    track: Track?,
    previousTrack: Track? = null,
    nextTrack: Track? = null,
    isPlaying: Boolean,
    isShuffleEnabled: Boolean,
    isRepeatOneEnabled: Boolean,
    playbackSpeed: Float,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeatOne: () -> Unit,
    onPlaybackSpeedChange: (Float, Boolean) -> Unit,
    onEdit: (Track) -> Unit = {},
    onAddOrMoveToPlaylist: (Track) -> Unit = {},
    onRemoveFromPlaylist: (Track) -> Unit = {},
    onDelete: (Track) -> Unit = {},
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val expandProgress = remember { Animatable(0f) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showSpeedPopup by remember { mutableStateOf(false) }

    var displayedTrack by remember { mutableStateOf(track) }
    if (track != null) {
        displayedTrack = track
    }

    LaunchedEffect(visible) {
        showMoreMenu = false
        showSpeedPopup = false
        if (visible) {
            expandProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f)
            )
        } else {
            expandProgress.snapTo(0f)
            if (track == null) displayedTrack = null
        }
    }

    val activeTrack = displayedTrack
    if ((!visible && expandProgress.value == 0f) || activeTrack == null) return

    fun triggerClose() {
        showMoreMenu = false
        showSpeedPopup = false
        scope.launch {
            expandProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
            onClose()
        }
    }

    if (visible && !showMoreMenu && !showSpeedPopup) {
        BackHandler(onBack = ::triggerClose)
    }

    val p = expandProgress.value.coerceIn(0f, 1f)
    val sheetCornerRadius = 20.dp * (1f - p)
    val isAnimating = p < 0.995f
    val innerScale = 0.94f + 0.06f * p

    val offsetX = remember { Animatable(0f) }
    val swipeThresholdPx = with(density) { 96.dp.toPx() }

    val bgEntryAlpha = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            bgEntryAlpha.snapTo(0f)
            bgEntryAlpha.animateTo(1f, tween(durationMillis = 900))
        }
    }

    var settledTrackId by remember { mutableStateOf(activeTrack.id) }
    val activeOffsetX = if (activeTrack.id != settledTrackId) 0f else offsetX.value

    LaunchedEffect(activeTrack.id) {
        showMoreMenu = false
        showSpeedPopup = false
        offsetX.snapTo(0f)
        settledTrackId = activeTrack.id
    }

    var positionMs by remember(activeTrack.id) { mutableLongStateOf(AudioPlayer.getCurrentPosition()) }
    var durationMs by remember(activeTrack.id) { mutableLongStateOf(AudioPlayer.getDuration()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(visible, activeTrack.id, activeTrack.trimStartMs, activeTrack.trimEndMs) {
        if (!visible) return@LaunchedEffect
        val previousDuration = durationMs
        repeat(20) { attempt ->
            if (!isDragging) {
                positionMs = AudioPlayer.getCurrentPosition()
                durationMs = AudioPlayer.getDuration()
            }
            if (durationMs > 0L && (durationMs != previousDuration || attempt >= 5)) {
                return@LaunchedEffect
            }
            delay(100L)
        }
    }

    LaunchedEffect(visible, activeTrack.id, isPlaying) {
        if (!visible || !isPlaying) return@LaunchedEffect
        while (true) {
            if (!isDragging) {
                positionMs = AudioPlayer.getCurrentPosition()
                durationMs = AudioPlayer.getDuration()
            }
            delay(300L)
        }
    }

    val safeDuration = durationMs.coerceAtLeast(1L).toFloat()
    val sliderValue = if (isDragging) {
        dragPosition
    } else {
        positionMs.toFloat().coerceIn(0f, safeDuration)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        var sheetBottomY by remember { mutableFloatStateOf(0f) }
        var modesRowTopY by remember { mutableFloatStateOf(0f) }
        val maxTravelPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val compactHeight = maxHeight < 640.dp
        val maxCoverByHeight = (maxHeight * if (compactHeight) 0.34f else 0.42f).coerceIn(120.dp, 360.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f * p))
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = (1f - p) * maxTravelPx
                    if (isAnimating) {
                        shape = RoundedCornerShape(sheetCornerRadius)
                        clip = true
                    } else {
                        shape = RectangleShape
                        clip = false
                    }
                }
                .background(FvkColors.Background)
                .onGloballyPositioned { sheetBottomY = it.boundsInWindow().bottom }
                .pointerInput(Unit) {}
                .pointerInput(maxTravelPx) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (expandProgress.value < 0.78f) {
                                triggerClose()
                            } else {
                                scope.launch {
                                    expandProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 400f)
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch { expandProgress.animateTo(1f, spring()) }
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val currentDrag = (1f - expandProgress.value) * maxTravelPx
                            val nextDrag = (currentDrag + dragAmount).coerceIn(0f, maxTravelPx)
                            scope.launch {
                                expandProgress.snapTo(1f - (nextDrag / maxTravelPx))
                            }
                        }
                    )
                }
        ) {
            val supportsBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

            Crossfade(
                targetState = activeTrack.coverFile,
                animationSpec = tween(durationMillis = 800),
                label = "bgCrossfade",
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (supportsBlur) bgEntryAlpha.value else bgEntryAlpha.value * 0.28f
                    }
            ) { cover ->
                if (cover != null) {
                    AsyncImage(
                        model = cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (supportsBlur) {
                                    Modifier
                                        .graphicsLayer {
                                            scaleX = 1.35f
                                            scaleY = 1.35f
                                        }
                                        .blur(55.dp)
                                } else {
                                    Modifier
                                }
                            )
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = if (supportsBlur) {
                                listOf(
                                    FvkColors.Surface.copy(alpha = 0.62f),
                                    FvkColors.Background.copy(alpha = 0.86f),
                                    Color(0xFF0C0C0C)
                                )
                            } else {
                                listOf(
                                    FvkColors.SurfaceDark.copy(alpha = 0.72f),
                                    FvkColors.Background.copy(alpha = 0.92f),
                                    Color(0xFF0C0C0C)
                                )
                            }
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = innerScale
                        scaleY = innerScale
                    }
                    .systemBarsPadding()
                    .padding(vertical = if (compactHeight) 6.dp else 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    IconButton(
                        onClick = ::triggerClose,
                        modifier = Modifier
                            .size(48.dp)
                            .offset(y = (-6).dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Close",
                            tint = FvkColors.TextPrimary,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.logo_li_no_bg),
                            contentDescription = "LI Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.height(if (compactHeight) 28.dp else 36.dp)
                        )
                    }

                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .offset(y = (-6).dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Track options",
                            tint = FvkColors.TextPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(0.5f))

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val sideCoverAlpha = if (p >= 0.995f && activeOffsetX != 0f) 1f else 0f
                    val cardSize = minOf((maxWidth - 56.dp).coerceAtLeast(120.dp), maxCoverByHeight)
                    val gap = 34.dp
                    val stepPx = with(density) { (cardSize + gap).toPx() }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(activeTrack.id, nextTrack != null, previousTrack != null) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        scope.launch {
                                            when {
                                                offsetX.value < -swipeThresholdPx && nextTrack != null -> {
                                                    offsetX.animateTo(-stepPx, tween(200))
                                                    onNext()
                                                    delay(400L)
                                                    if (offsetX.value != 0f) offsetX.animateTo(0f, spring())
                                                }
                                                offsetX.value > swipeThresholdPx && previousTrack != null -> {
                                                    offsetX.animateTo(stepPx, tween(200))
                                                    onPrevious()
                                                    delay(400L)
                                                    if (offsetX.value != 0f) offsetX.animateTo(0f, spring())
                                                }
                                                else -> {
                                                    offsetX.animateTo(0f, spring())
                                                }
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        scope.launch { offsetX.animateTo(0f, spring()) }
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        val canDrag = (dragAmount < 0 && nextTrack != null) ||
                                                (dragAmount > 0 && previousTrack != null)
                                        val factor = if (canDrag) 1f else 0.25f
                                        scope.launch {
                                            offsetX.snapTo(offsetX.value + dragAmount * factor)
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (previousTrack != null) {
                            key("prev_${previousTrack.id}") {
                                CoverCard(
                                    track = previousTrack,
                                    modifier = Modifier
                                        .graphicsLayer { alpha = sideCoverAlpha }
                                        .size(cardSize)
                                        .offset { IntOffset((-stepPx + activeOffsetX).roundToInt(), 0) }
                                )
                            }
                        }

                        CoverCard(
                            track = activeTrack,
                            modifier = Modifier
                                .size(cardSize)
                                .offset { IntOffset(activeOffsetX.roundToInt(), 0) }
                        )

                        if (nextTrack != null) {
                            key("next_${nextTrack.id}") {
                                CoverCard(
                                    track = nextTrack,
                                    modifier = Modifier
                                        .graphicsLayer { alpha = sideCoverAlpha }
                                        .size(cardSize)
                                        .offset { IntOffset((stepPx + activeOffsetX).roundToInt(), 0) }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(if (compactHeight) 12.dp else 28.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp)
                ) {
                    Text(
                        text = activeTrack.title,
                        color = FvkColors.TextPrimary,
                        fontSize = if (compactHeight) 20.sp else 23.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = activeTrack.artist,
                        color = FvkColors.TextPrimary.copy(alpha = 0.65f),
                        fontSize = if (compactHeight) 14.sp else 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(if (compactHeight) 8.dp else 18.dp))

                    Slider(
                        value = sliderValue,
                        onValueChange = {
                            isDragging = true
                            dragPosition = it
                        },
                        onValueChangeFinished = {
                            AudioPlayer.seekTo(dragPosition.toLong())
                            positionMs = dragPosition.toLong()
                            isDragging = false
                        },
                        valueRange = 0f..safeDuration,
                        modifier = Modifier.fillMaxWidth(),
                        colors = SliderDefaults.colors(
                            thumbColor = FvkColors.TextPrimary,
                            activeTrackColor = FvkColors.Accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = TimeUtils.formatDuration(sliderValue.toLong()),
                            color = FvkColors.TextPrimary.copy(alpha = 0.55f),
                            fontSize = 12.sp
                        )
                        Text(
                            text = TimeUtils.formatDuration(durationMs),
                            color = FvkColors.TextPrimary.copy(alpha = 0.55f),
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(if (compactHeight) 8.dp else 18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = FvkColors.TextPrimary,
                                modifier = Modifier.size(40.dp)
                            )
                        }

                        IconButton(
                            onClick = onPlayPause,
                            modifier = Modifier
                                .size(if (compactHeight) 62.dp else 70.dp)
                                .shadow(12.dp, CircleShape)
                                .clip(CircleShape)
                                .background(FvkColors.TextPrimary)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.Black,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = FvkColors.TextPrimary,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(if (compactHeight) 14.dp else 24.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { modesRowTopY = it.boundsInWindow().top },
                        contentAlignment = Alignment.Center
                    ) {
                        PlaybackModesRow(
                            isShuffleEnabled = isShuffleEnabled,
                            isRepeatOneEnabled = isRepeatOneEnabled,
                            playbackSpeed = playbackSpeed,
                            isSpeedPopupOpen = showSpeedPopup,
                            onToggleShuffle = onToggleShuffle,
                            onToggleRepeatOne = onToggleRepeatOne,
                            onSpeedClick = { showSpeedPopup = true },
                            onSpeedReset = { onPlaybackSpeedChange(1f, true) }
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(0.75f))
            }

            AnimatedVisibility(
                visible = showSpeedPopup,
                enter = fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.94f),
                exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.94f)
            ) {
                BackHandler { showSpeedPopup = false }
                val bottomClearanceDp = if (sheetBottomY > modesRowTopY && modesRowTopY > 0f) {
                    with(density) { (sheetBottomY - modesRowTopY).toDp() } + 16.dp
                } else {
                    if (compactHeight) 118.dp else 156.dp
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.45f),
                                0.78f to Color.Black.copy(alpha = 0.32f),
                                1f to Color.Black.copy(alpha = 0.08f)
                            )
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { showSpeedPopup = false }
                        ),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    SpeedControlPopup(
                        speed = playbackSpeed,
                        onSpeedChange = { value, persist -> onPlaybackSpeedChange(value, persist) },
                        modifier = Modifier.padding(
                            start = 24.dp,
                            end = 24.dp,
                            bottom = bottomClearanceDp
                        )
                    )
                }
            }

            AnimatedVisibility(
                visible = showMoreMenu,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150))
            ) {
                BackHandler { showMoreMenu = false }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { showMoreMenu = false }
                        )
                ) {
                    val inPlaylist = activeTrack.playlistId != null
                    FloatingMenuCard(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .systemBarsPadding()
                            .padding(top = 52.dp, end = 16.dp)
                            .width(IntrinsicSize.Max)
                            .widthIn(min = 200.dp)
                    ) {
                        FloatingMenuRow(
                            text = if (inPlaylist) "Move to playlist" else "Add to playlist",
                            icon = if (inPlaylist) {
                                Icons.Rounded.DriveFileMove
                            } else {
                                Icons.AutoMirrored.Rounded.PlaylistAdd
                            }
                        ) {
                            showMoreMenu = false
                            onAddOrMoveToPlaylist(activeTrack)
                        }
                        if (inPlaylist) {
                            FloatingMenuDivider()
                            FloatingMenuRow("Remove from playlist", Icons.Rounded.PlaylistRemove) {
                                showMoreMenu = false
                                onRemoveFromPlaylist(activeTrack)
                            }
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Edit", Icons.Filled.Edit) {
                            showMoreMenu = false
                            onEdit(activeTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Delete", Icons.Filled.Delete, FvkColors.Danger) {
                            showMoreMenu = false
                            onDelete(activeTrack)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaybackModesRow(
    isShuffleEnabled: Boolean,
    isRepeatOneEnabled: Boolean,
    playbackSpeed: Float,
    isSpeedPopupOpen: Boolean,
    onToggleShuffle: () -> Unit,
    onToggleRepeatOne: () -> Unit,
    onSpeedClick: () -> Unit,
    onSpeedReset: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val itemShape = remember { RoundedCornerShape(12.dp) }
    val isCustomSpeed = abs(playbackSpeed - 1f) > 0.01f

    val shuffleTint by animateColorAsState(
        targetValue = if (isShuffleEnabled) FvkColors.Accent else Color.White.copy(alpha = 0.65f),
        animationSpec = tween(160),
        label = "shuffleTint"
    )
    val speedTint by animateColorAsState(
        targetValue = if (isCustomSpeed || isSpeedPopupOpen) FvkColors.Accent else Color.White.copy(alpha = 0.72f),
        animationSpec = tween(160),
        label = "speedTint"
    )
    val speedOpenBg by animateColorAsState(
        targetValue = if (isSpeedPopupOpen) FvkColors.Accent.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(160),
        label = "speedOpenBg"
    )
    val repeatTint by animateColorAsState(
        targetValue = if (isRepeatOneEnabled) FvkColors.Accent else Color.White.copy(alpha = 0.65f),
        animationSpec = tween(160),
        label = "repeatTint"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(itemShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleShuffle()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = PlaybackIcons.Shuffle,
                contentDescription = "Shuffle",
                tint = shuffleTint,
                modifier = Modifier.size(22.dp)
            )
        }

        Box(
            modifier = Modifier
                .widthIn(min = 52.dp)
                .height(44.dp)
                .clip(itemShape)
                .background(speedOpenBg)
                .combinedClickable(
                    onClick = onSpeedClick,
                    onLongClick = {
                        if (isCustomSpeed) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSpeedReset()
                        }
                    }
                )
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = formatPlaybackSpeed(playbackSpeed),
                color = speedTint,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }

        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(itemShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleRepeatOne()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = PlaybackIcons.Repeat,
                contentDescription = "Repeat one",
                tint = repeatTint,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun SpeedControlPopup(
    speed: Float,
    onSpeedChange: (Float, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var sliderSpeed by remember(speed) { mutableFloatStateOf(speed) }
    val isCustom = abs(sliderSpeed - 1f) > 0.01f

    val resetColor by animateColorAsState(
        targetValue = if (isCustom) FvkColors.TextSecondary else FvkColors.TextMuted.copy(alpha = 0.35f),
        animationSpec = tween(150),
        label = "resetColor"
    )

    FloatingMenuCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Playback speed",
                    color = FvkColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Reset",
                        color = resetColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = isCustom) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                sliderSpeed = 1f
                                onSpeedChange(1f, true)
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )

                    Text(
                        text = formatPlaybackSpeed(sliderSpeed),
                        color = if (isCustom) FvkColors.Accent else FvkColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.End
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Slider(
                value = sliderSpeed,
                onValueChange = { raw ->
                    val snapped = AudioPlayer.sanitizeSpeed(raw)
                    if (abs(snapped - sliderSpeed) >= 0.049f) {
                        sliderSpeed = snapped
                        onSpeedChange(snapped, false)
                    }
                },
                onValueChangeFinished = {
                    onSpeedChange(sliderSpeed, true)
                },
                valueRange = AudioPlayer.MIN_SPEED..AudioPlayer.MAX_SPEED,
                modifier = Modifier.fillMaxWidth(),
                colors = SliderDefaults.colors(
                    thumbColor = FvkColors.TextPrimary,
                    activeTrackColor = FvkColors.Accent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("0.5x", color = FvkColors.TextMuted, fontSize = 11.sp)
                Text("1x", color = FvkColors.TextMuted, fontSize = 11.sp)
                Text("4x", color = FvkColors.TextMuted, fontSize = 11.sp)
            }

            Spacer(modifier = Modifier.height(10.dp))

            PresetSpeedRow(
                presets = SPEED_PRESETS,
                currentSpeed = sliderSpeed,
                onSelect = { preset ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    sliderSpeed = preset
                    onSpeedChange(preset, true)
                }
            )
        }
    }
}
@Composable
private fun PresetSpeedRow(
    presets: List<Float>,
    currentSpeed: Float,
    onSelect: (Float) -> Unit
) {
    val chipShape = remember { RoundedCornerShape(10.dp) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.forEach { preset ->
            val selected = abs(currentSpeed - preset) < 0.01f
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(chipShape)
                    .background(
                        if (selected) FvkColors.Accent.copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.07f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (selected) FvkColors.Accent.copy(alpha = 0.55f)
                        else Color.White.copy(alpha = 0.08f),
                        shape = chipShape
                    )
                    .clickable { onSelect(preset) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = formatPlaybackSpeed(preset),
                    color = if (selected) FvkColors.Accent else FvkColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

private fun formatPlaybackSpeed(speed: Float): String {
    val hundredths = (speed * 100f).roundToInt()
    val whole = hundredths / 100
    val frac = hundredths % 100
    return when {
        frac == 0 -> "${whole}x"
        frac % 10 == 0 -> "${whole}.${frac / 10}x"
        else -> "${whole}.${frac.toString().padStart(2, '0')}x"
    }
}

@Composable
private fun CoverCard(
    track: Track,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cardShape = RoundedCornerShape(20.dp)
    val imageRequest = remember(track.coverFile) {
        ImageRequest.Builder(context)
            .data(track.coverFile)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier
            .shadow(elevation = 20.dp, shape = cardShape)
            .clip(cardShape)
            .background(FvkColors.Surface)
            .border(1.dp, FvkColors.Divider, cardShape),
        contentAlignment = Alignment.Center
    ) {
        if (track.coverFile != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = "Track Cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color.Gray,
                modifier = Modifier.size(96.dp)
            )
        }
    }
}