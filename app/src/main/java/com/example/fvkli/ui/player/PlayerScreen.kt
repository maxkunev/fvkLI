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
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.example.fvkli.ui.components.common.PlaybackIcons
import com.example.fvkli.ui.theme.FvkColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import com.example.fvkli.models.TrackAudioEffects
import com.example.fvkli.ui.components.common.FloatingMenuToggleRow
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import com.example.fvkli.core.util.CoverColorExtractor
import com.example.fvkli.core.util.CoverGlowPalette
import com.example.fvkli.player.AudioVisualFrame
import com.example.fvkli.player.FvkAudioEngine
import kotlin.math.exp
import androidx.compose.material.icons.automirrored.rounded.Shortcut
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import com.example.fvkli.ui.components.common.FvkSliderThumb
import com.example.fvkli.ui.components.common.FvkSliderTrack

private val SPEED_PRESETS = listOf(0.75f, 1.25f, 1.5f, 2.0f)
private const val SLOWED_DEFAULT_SPEED = 0.85f
private const val SPED_UP_DEFAULT_SPEED = 1.20f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    visible: Boolean,
    track: Track?,
    previousTrack: Track? = null,
    nextTrack: Track? = null,
    isPlaying: Boolean,
    isShuffleEnabled: Boolean,
    isRepeatOneEnabled: Boolean,
    audioEffects: TrackAudioEffects,
    onAudioEffectsChange: (TrackAudioEffects, Boolean) -> Unit,
    verticalCoverSwipe: Boolean = false,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeatOne: () -> Unit,
    onEdit: (Track) -> Unit = {},
    onShare: (Track) -> Unit = {},
    onCreateVideo: (Track) -> Unit = {},
    smartNormalizationEnabled: Boolean = false,
    beatGlowEnabled: Boolean = true,
    coverVisualizerEnabled: Boolean = true,
    onToggleSmartNormalization: () -> Unit = {},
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

    fun resetAllSpeedAndEffects() {
        onAudioEffectsChange(TrackAudioEffects(), true)
    }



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

    val swipeOffset = remember { Animatable(0f) }
    val swipeThresholdPx = with(density) { 96.dp.toPx() }
    val glowPalette = rememberCoverPalette(activeTrack, beatGlowEnabled)
    val prevGlowPalette = if (previousTrack != null) {
        rememberCoverPalette(previousTrack, beatGlowEnabled)
    } else {
        null
    }
    val nextGlowPalette = if (nextTrack != null) {
        rememberCoverPalette(nextTrack, beatGlowEnabled)
    } else {
        null
    }



    val latestVisualFrame = remember { arrayOf(AudioVisualFrame.EMPTY) }
    val smoothBars = remember { FloatArray(AudioVisualFrame.BAR_COUNT) }
    var smoothBeat by remember { mutableFloatStateOf(0f) }
    var smokeTime by remember { mutableFloatStateOf(0f) }
    var smokeFlow by remember { mutableFloatStateOf(0f) }
    var visualFade by remember { mutableFloatStateOf(0f) }
    var visualDrawTick by remember { mutableIntStateOf(0) }

    val visualsActive = visible && (beatGlowEnabled || coverVisualizerEnabled)

    LaunchedEffect(visualsActive, isPlaying) {
        if (visualsActive && isPlaying) {
            FvkAudioEngine.visualFrame.collect { frame ->
                latestVisualFrame[0] = frame
            }
        } else {
            latestVisualFrame[0] = AudioVisualFrame.EMPTY
        }
    }

    LaunchedEffect(visualsActive, isPlaying) {
        if (!visualsActive) {
            smoothBeat = 0f
            visualFade = 0f
            smoothBars.fill(0f)
            visualDrawTick++
            return@LaunchedEffect
        }

        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos

                val frame = if (isPlaying) latestVisualFrame[0] else AudioVisualFrame.EMPTY
                val targetFade = if (isPlaying) 1f else 0f
                val fadeCoeff = 1f - exp(-dt / if (isPlaying) 0.14f else 0.24f)
                visualFade += (targetFade - visualFade) * fadeCoeff

                val targetBeat = frame.beatEnergy
                val beatTau = if (targetBeat > smoothBeat) 0.032f else 0.21f
                smoothBeat += (targetBeat - smoothBeat) * (1f - exp(-dt / beatTau))


                val srcBars = frame.bars
                val attackCoeff = 1f - exp(-dt / 0.028f)
                val releaseCoeff = 1f - exp(-dt / 0.155f)
                var maxBar = 0f
                for (i in smoothBars.indices) {
                    val target = if (i < srcBars.size) srcBars[i] else 0f
                    val cur = smoothBars[i]
                    val coeff = if (target > cur) attackCoeff else releaseCoeff
                    val next = cur + (target - cur) * coeff
                    smoothBars[i] = next
                    if (next > maxBar) maxBar = next
                }

                visualDrawTick++

                if (!isPlaying && visualFade < 0.003f && smoothBeat < 0.003f && maxBar < 0.003f) {
                    visualFade = 0f
                    smoothBeat = 0f
                    smoothBars.fill(0f)
                    visualDrawTick++
                    lastNanos = -1L
                }
            }
            if (lastNanos == -1L) break
        }
    }

    val bgEntryAlpha = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            bgEntryAlpha.snapTo(0f)
            bgEntryAlpha.animateTo(1f, tween(durationMillis = 900))
        }
    }

    var settledTrackId by remember { mutableStateOf(activeTrack.id) }
    val activeSwipeOffset = if (activeTrack.id != settledTrackId) 0f else swipeOffset.value

    LaunchedEffect(activeTrack.id) {
        showMoreMenu = false
        showSpeedPopup = false
        swipeOffset.snapTo(0f)
        settledTrackId = activeTrack.id
    }

    LaunchedEffect(verticalCoverSwipe) {
        swipeOffset.snapTo(0f)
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
            delay(50L)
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

        var sheetOriginInWindow by remember { mutableStateOf(Offset.Zero) }
        var coverCenterInWindow by remember { mutableStateOf(Offset.Zero) }
        var coverHalfSizePx by remember { mutableFloatStateOf(0f) }
        var coverStepPx by remember { mutableFloatStateOf(0f) }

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
                .onGloballyPositioned { coords ->
                    val bounds = coords.boundsInWindow()
                    sheetOriginInWindow = Offset(bounds.left, bounds.top)
                    sheetBottomY = bounds.bottom
                }
                .pointerInput(Unit) {}
                .pointerInput(maxTravelPx, verticalCoverSwipe) {
                    if (verticalCoverSwipe) return@pointerInput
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
            if (beatGlowEnabled) {
                PlayerSmokeLayer(
                    trackId = activeTrack.id,
                    palette = glowPalette,
                    prevPalette = prevGlowPalette,
                    nextPalette = nextGlowPalette,
                    isPlaying = isPlaying,
                    playbackSpeed = audioEffects.speed,
                    verticalSwipe = verticalCoverSwipe,
                    coverCenterProvider = {
                        if (coverCenterInWindow != Offset.Zero) {
                            val base = coverCenterInWindow - sheetOriginInWindow
                            val drift = activeSwipeOffset * 0.25f
                            if (verticalCoverSwipe) {
                                Offset(base.x, base.y + drift)
                            } else {
                                Offset(base.x + drift, base.y)
                            }
                        } else {
                            Offset.Zero
                        }
                    },
                    coverHalfSizeProvider = { coverHalfSizePx },
                    beatProvider = { smoothBeat },
                    swipeProgressProvider = {
                        val step = if (coverStepPx > 1f) coverStepPx else swipeThresholdPx * 3.5f
                        (activeSwipeOffset / step).coerceIn(-1f, 1f)
                    },
                    visibilityProvider = { p },
                    modifier = Modifier.fillMaxSize()
                )
            }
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

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            val bounds = coords.boundsInWindow()
                            coverCenterInWindow = Offset(
                                x = (bounds.left + bounds.right) * 0.5f,
                                y = (bounds.top + bounds.bottom) * 0.5f
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val sideCoverAlpha = if (p >= 0.995f && activeSwipeOffset != 0f) 1f else 0f
                    val cardSize = minOf((maxWidth - 56.dp).coerceAtLeast(120.dp), maxCoverByHeight)
                    coverHalfSizePx = with(density) { (cardSize * 0.5f).toPx() }
                    val gap = 34.dp
                    val stepPx = with(density) { (cardSize + gap).toPx() }
                    coverStepPx = stepPx
                    val dragFraction = (abs(activeSwipeOffset) / stepPx).coerceIn(0f, 1f)
                    val swipeCalmFactor = (1f - dragFraction * 1.45f).coerceIn(0f, 1f) * p

                    val activeCardAlpha = if (verticalCoverSwipe) {
                        (1f - dragFraction * 0.55f).coerceIn(0.35f, 1f)
                    } else {
                        1f
                    }
                    val prevCardAlpha = if (verticalCoverSwipe) {
                        if (p >= 0.995f && activeSwipeOffset > 0f) (dragFraction * 1.25f).coerceIn(0f, 1f) else 0f
                    } else {
                        sideCoverAlpha
                    }
                    val nextCardAlpha = if (verticalCoverSwipe) {
                        if (p >= 0.995f && activeSwipeOffset < 0f) (dragFraction * 1.25f).coerceIn(0f, 1f) else 0f
                    } else {
                        sideCoverAlpha
                    }

                    fun finishCoverSwipe() {
                        scope.launch {
                            when {
                                swipeOffset.value < -swipeThresholdPx && nextTrack != null -> {
                                    swipeOffset.animateTo(-stepPx, tween(200))
                                    onNext()
                                    delay(400L)
                                    if (swipeOffset.value != 0f) swipeOffset.animateTo(0f, spring())
                                }
                                swipeOffset.value > swipeThresholdPx && previousTrack != null -> {
                                    swipeOffset.animateTo(stepPx, tween(200))
                                    onPrevious()
                                    delay(400L)
                                    if (swipeOffset.value != 0f) swipeOffset.animateTo(0f, spring())
                                }
                                else -> {
                                    swipeOffset.animateTo(0f, spring())
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (verticalCoverSwipe) {
                                    Modifier
                                        .height(cardSize + 24.dp)
                                        .clipToBounds()
                                } else {
                                    Modifier
                                }
                            )
                            .pointerInput(
                                activeTrack.id,
                                nextTrack != null,
                                previousTrack != null,
                                verticalCoverSwipe
                            ) {
                                if (verticalCoverSwipe) {
                                    detectVerticalDragGestures(
                                        onDragEnd = ::finishCoverSwipe,
                                        onDragCancel = {
                                            scope.launch { swipeOffset.animateTo(0f, spring()) }
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            val canDrag = (dragAmount < 0 && nextTrack != null) ||
                                                    (dragAmount > 0 && previousTrack != null)
                                            val factor = if (canDrag) 1f else 0.25f
                                            scope.launch {
                                                swipeOffset.snapTo(swipeOffset.value + dragAmount * factor)
                                            }
                                        }
                                    )
                                } else {
                                    detectHorizontalDragGestures(
                                        onDragEnd = ::finishCoverSwipe,
                                        onDragCancel = {
                                            scope.launch { swipeOffset.animateTo(0f, spring()) }
                                        },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            val canDrag = (dragAmount < 0 && nextTrack != null) ||
                                                    (dragAmount > 0 && previousTrack != null)
                                            val factor = if (canDrag) 1f else 0.25f
                                            scope.launch {
                                                swipeOffset.snapTo(swipeOffset.value + dragAmount * factor)
                                            }
                                        }
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (previousTrack != null) {
                            key("prev_${previousTrack.id}") {
                                CoverCard(
                                    track = previousTrack,
                                    modifier = Modifier
                                        .graphicsLayer { alpha = prevCardAlpha }
                                        .size(cardSize)
                                        .offset {
                                            val delta = (-stepPx + activeSwipeOffset).roundToInt()
                                            if (verticalCoverSwipe) IntOffset(0, delta) else IntOffset(delta, 0)
                                        }
                                )
                            }
                        }

                        CoverCard(
                            track = activeTrack,
                            showVisualizer = coverVisualizerEnabled,
                            visualizerBars = smoothBars,
                            visualizerAlphaProvider = { visualFade * swipeCalmFactor },
                            visualizerTickProvider = { visualDrawTick },
                            modifier = Modifier
                                .graphicsLayer { alpha = activeCardAlpha }
                                .size(cardSize)
                                .offset {
                                    val delta = activeSwipeOffset.roundToInt()
                                    if (verticalCoverSwipe) IntOffset(0, delta) else IntOffset(delta, 0)
                                }
                        )

                        if (nextTrack != null) {
                            key("next_${nextTrack.id}") {
                                CoverCard(
                                    track = nextTrack,
                                    modifier = Modifier
                                        .graphicsLayer { alpha = nextCardAlpha }
                                        .size(cardSize)
                                        .offset {
                                            val delta = (stepPx + activeSwipeOffset).roundToInt()
                                            if (verticalCoverSwipe) IntOffset(0, delta) else IntOffset(delta, 0)
                                        }
                                )
                            }
                        }
                    }
                }

                Spacer(
                    modifier = Modifier.height(
                        when {
                            compactHeight && verticalCoverSwipe -> 4.dp
                            compactHeight -> 12.dp
                            verticalCoverSwipe -> 16.dp
                            else -> 28.dp
                        }
                    )
                )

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
                        thumb = { FvkSliderThumb() },
                        track = { state ->
                            val span = (state.valueRange.endInclusive - state.valueRange.start).coerceAtLeast(1e-6f)
                            FvkSliderTrack(
                                endFraction = (state.value - state.valueRange.start) / span,
                                inactiveColor = Color.White.copy(alpha = 0.2f)
                            )
                        }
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
                            playbackSpeed = audioEffects.speed,
                            hasActiveEffects = audioEffects.hasActiveEffects,
                            isSpeedPopupOpen = showSpeedPopup,
                            onToggleShuffle = onToggleShuffle,
                            onToggleRepeatOne = onToggleRepeatOne,
                            onSpeedClick = { showSpeedPopup = true },
                            onSpeedReset = ::resetAllSpeedAndEffects
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(0.75f))
            }

            AnimatedVisibility(
                visible = showSpeedPopup,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150))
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
                        .background(Color.Black.copy(alpha = 0.35f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { showSpeedPopup = false }
                        ),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    SpeedControlPopup(
                        audioEffects = audioEffects,
                        onAudioEffectsChange = onAudioEffectsChange,
                        onResetAll = ::resetAllSpeedAndEffects,
                        modifier = Modifier
                            .animateEnterExit(
                                enter = scaleIn(tween(180), initialScale = 0.95f),
                                exit = scaleOut(tween(140), targetScale = 0.95f)
                            )
                            .padding(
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
                        FloatingMenuRow("Create video", Icons.Rounded.MovieCreation) {
                            showMoreMenu = false
                            onCreateVideo(activeTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Share", Icons.AutoMirrored.Rounded.Shortcut) {
                            showMoreMenu = false
                            onShare(activeTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuToggleRow(
                            text = "Normalization",
                            checked = smartNormalizationEnabled,
                            onToggle = onToggleSmartNormalization
                        )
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
    hasActiveEffects: Boolean,
    isSpeedPopupOpen: Boolean,
    onToggleShuffle: () -> Unit,
    onToggleRepeatOne: () -> Unit,
    onSpeedClick: () -> Unit,
    onSpeedReset: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val itemShape = remember { RoundedCornerShape(12.dp) }
    val isModified = abs(playbackSpeed - 1f) > 0.01f || hasActiveEffects

    val shuffleTint by animateColorAsState(
        targetValue = if (isShuffleEnabled) FvkColors.Accent else Color.White.copy(alpha = 0.65f),
        animationSpec = tween(160),
        label = "shuffleTint"
    )
    val speedTint by animateColorAsState(
        targetValue = if (isModified || isSpeedPopupOpen) FvkColors.Accent else Color.White.copy(alpha = 0.72f),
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
                .height(40.dp)
                .clip(itemShape)
                .background(speedOpenBg)
                .combinedClickable(
                    onClick = onSpeedClick,
                    onLongClick = {
                        if (isModified) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSpeedReset()
                        }
                    }
                )
                .padding(horizontal = 10.dp),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedControlPopup(
    audioEffects: TrackAudioEffects,
    onAudioEffectsChange: (TrackAudioEffects, Boolean) -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var sliderSpeed by remember { mutableFloatStateOf(audioEffects.speed) }
    var isDraggingSlider by remember { mutableStateOf(false) }

    LaunchedEffect(audioEffects.speed, isDraggingSlider) {
        if (!isDraggingSlider) {
            sliderSpeed = audioEffects.speed
        }
    }

    val isCustomSpeed = abs(sliderSpeed - 1f) > 0.01f
    val isSlowedActive = audioEffects.isPitchLinked && sliderSpeed < 0.99f
    val isSpedUpActive = audioEffects.isPitchLinked && sliderSpeed > 1.01f
    val hasAnyModification = isCustomSpeed ||
            audioEffects.isPitchLinked ||
            audioEffects.reverbEnabled ||
            audioEffects.bassEnabled

    val resetColor by animateColorAsState(
        targetValue = if (hasAnyModification) FvkColors.TextSecondary else FvkColors.TextMuted.copy(alpha = 0.35f),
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
                    text = "Effects",
                    color = FvkColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Text(
                    text = "Reset",
                    color = resetColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = hasAnyModification) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isDraggingSlider = false
                            sliderSpeed = 1f
                            onResetAll()
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EffectChip(
                    label = "Slowed",
                    selected = isSlowedActive,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isDraggingSlider = false
                        val next = if (isSlowedActive) {
                            audioEffects.copy(speed = 1f, isPitchLinked = false)
                        } else {
                            audioEffects.copy(speed = SLOWED_DEFAULT_SPEED, isPitchLinked = true)
                        }
                        sliderSpeed = next.speed
                        onAudioEffectsChange(next, true)
                    },
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(6.dp))

                EffectChip(
                    label = "Sped Up",
                    selected = isSpedUpActive,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isDraggingSlider = false
                        val next = if (isSpedUpActive) {
                            audioEffects.copy(speed = 1f, isPitchLinked = false)
                        } else {
                            audioEffects.copy(speed = SPED_UP_DEFAULT_SPEED, isPitchLinked = true)
                        }
                        sliderSpeed = next.speed
                        onAudioEffectsChange(next, true)
                    },
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(20.dp)
                        .background(Color.White.copy(alpha = 0.14f))
                )
                Spacer(modifier = Modifier.width(8.dp))

                EffectChip(
                    label = "Reverb",
                    selected = audioEffects.reverbEnabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAudioEffectsChange(
                            audioEffects.copy(
                                speed = sliderSpeed,
                                reverbEnabled = !audioEffects.reverbEnabled
                            ),
                            true
                        )
                    },
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(6.dp))

                EffectChip(
                    label = "Bass",
                    selected = audioEffects.bassEnabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAudioEffectsChange(
                            audioEffects.copy(
                                speed = sliderSpeed,
                                bassEnabled = !audioEffects.bassEnabled
                            ),
                            true
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(
                color = FvkColors.Divider,
                modifier = Modifier.padding(vertical = 10.dp)
            )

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

                Text(
                    text = formatPlaybackSpeed(sliderSpeed),
                    color = if (isCustomSpeed) FvkColors.Accent else FvkColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.End
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Slider(
                value = speedToSliderProgress(sliderSpeed),
                onValueChange = { progress ->
                    isDraggingSlider = true
                    val snapped = sliderProgressToSpeed(progress)
                    if (abs(snapped - sliderSpeed) >= 0.049f) {
                        sliderSpeed = snapped
                        onAudioEffectsChange(audioEffects.copy(speed = snapped), false)
                    }
                },
                onValueChangeFinished = {
                    isDraggingSlider = false
                    val keepPitchLink = audioEffects.isPitchLinked && abs(sliderSpeed - 1f) > 0.01f
                    onAudioEffectsChange(
                        audioEffects.copy(
                            speed = sliderSpeed,
                            isPitchLinked = keepPitchLink
                        ),
                        true
                    )
                },
                valueRange = 0f..1f,
                modifier = Modifier.fillMaxWidth(),
                thumb = { FvkSliderThumb(height = 24.dp) },
                track = { state ->
                    val span = (state.valueRange.endInclusive - state.valueRange.start).coerceAtLeast(1e-6f)
                    FvkSliderTrack(
                        endFraction = (state.value - state.valueRange.start) / span,
                        showStartThumb = true,
                        inactiveColor = Color.White.copy(alpha = 0.16f),
                        trackHeight = 10.dp,
                        thumbHeight = 24.dp
                    )
                }
            )

            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "0.5x",
                    color = FvkColors.TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                Text(
                    text = "1x",
                    color = FvkColors.TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
                Text(
                    text = "4x",
                    color = FvkColors.TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            PresetSpeedRow(
                presets = SPEED_PRESETS,
                currentSpeed = sliderSpeed,
                onSelect = { preset ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isDraggingSlider = false
                    sliderSpeed = preset
                    onAudioEffectsChange(audioEffects.copy(speed = preset), true)
                }
            )
        }
    }
}

@Composable
private fun EffectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chipShape = remember { RoundedCornerShape(10.dp) }
    Box(
        modifier = modifier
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
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) FvkColors.Accent else FvkColors.TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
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

private fun speedToSliderProgress(speed: Float): Float {
    val clamped = speed.coerceIn(AudioPlayer.MIN_SPEED, AudioPlayer.MAX_SPEED)
    return if (clamped <= 1f) {
        ((clamped - AudioPlayer.MIN_SPEED) / (1f - AudioPlayer.MIN_SPEED)) * 0.5f
    } else {
        0.5f + ((clamped - 1f) / (AudioPlayer.MAX_SPEED - 1f)) * 0.5f
    }.coerceIn(0f, 1f)
}

private fun sliderProgressToSpeed(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val raw = if (p <= 0.5f) {
        AudioPlayer.MIN_SPEED + (p / 0.5f) * (1f - AudioPlayer.MIN_SPEED)
    } else {
        1f + ((p - 0.5f) / 0.5f) * (AudioPlayer.MAX_SPEED - 1f)
    }
    return AudioPlayer.sanitizeSpeed(raw)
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
    showVisualizer: Boolean = false,
    visualizerBars: FloatArray? = null,
    visualizerAlphaProvider: () -> Float = { 0f },
    visualizerTickProvider: () -> Int = { 0 },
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

        if (showVisualizer && visualizerBars != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                visualizerTickProvider()
                val alpha = visualizerAlphaProvider().coerceIn(0f, 1f)
                if (alpha <= 0.005f || visualizerBars.isEmpty()) return@Canvas

                val barCount = visualizerBars.size
                val horizontalMargin = size.width * 0.165f
                val waveWidth = (size.width - horizontalMargin * 2f).coerceAtLeast(1f)
                val step = waveWidth / (barCount - 1).coerceAtLeast(1)
                val barWidth = (step * 0.42f).coerceIn(1.2.dp.toPx(), 1.95.dp.toPx())
                val shadowWidth = barWidth + 1.8.dp.toPx()

                val centerY = size.height * 0.75f
                val maxHalfHeight = size.height * 0.095f
                val minHalfHeight = barWidth * 0.55f

                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.Black.copy(alpha = 0.22f * alpha),
                        0.65f to Color.Black.copy(alpha = 0.08f * alpha),
                        1.0f to Color.Transparent,
                        center = Offset(size.width * 0.5f, centerY),
                        radius = size.width * 0.38f
                    ),
                    radius = size.width * 0.38f,
                    center = Offset(size.width * 0.5f, centerY)
                )

                for (i in 0 until barCount) {
                    val v = visualizerBars[i].coerceIn(0f, 1f)
                    val halfH = minHalfHeight + (maxHalfHeight - minHalfHeight) * v
                    val x = horizontalMargin + i * step
                    val top = Offset(x, centerY - halfH)
                    val bottom = Offset(x, centerY + halfH)

                    drawLine(
                        color = Color.Black.copy(alpha = 0.28f * alpha),
                        start = top,
                        end = bottom,
                        strokeWidth = shadowWidth,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = (0.74f + 0.24f * v) * alpha),
                        start = top,
                        end = bottom,
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}
@Composable
private fun rememberCoverPalette(
    track: Track,
    enabled: Boolean
): CoverGlowPalette {
    val coverFile = track.coverFile
    val cached = remember(coverFile, enabled) {
        if (enabled) CoverColorExtractor.getCached(coverFile) else CoverGlowPalette.NeutralWhite
    }
    val extracted by produceState(
        initialValue = cached ?: CoverGlowPalette.NeutralWhite,
        key1 = coverFile,
        key2 = enabled
    ) {
        value = if (enabled) {
            CoverColorExtractor.extract(coverFile)
        } else {
            CoverGlowPalette.NeutralWhite
        }
    }
    return cached ?: extracted
}

