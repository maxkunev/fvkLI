package com.example.fvkli.ui.player

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import coil.compose.AsyncImage
import com.example.fvkli.R
import com.example.fvkli.core.util.CoverColorExtractor
import com.example.fvkli.core.util.CoverGlowPalette
import com.example.fvkli.core.util.ShareHelper
import com.example.fvkli.core.util.TimeUtils
import com.example.fvkli.core.video.ExportBackground
import com.example.fvkli.core.video.TrackVideoExporter
import com.example.fvkli.core.video.VideoExportProgress
import com.example.fvkli.core.video.VideoExportRequest
import com.example.fvkli.models.Track
import com.example.fvkli.models.TrackAudioEffects
import com.example.fvkli.player.AudioVisualFrame
import com.example.fvkli.player.FvkAudioEngine
import com.example.fvkli.player.FvkAudioProcessor
import com.example.fvkli.player.FvkAudioProcessorChain
import com.example.fvkli.ui.theme.FvkColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import com.example.fvkli.ui.components.common.FvkSliderThumb
import com.example.fvkli.ui.components.common.FvkSliderTrack

private enum class ClipPreset(val label: String, val durationMs: Long?) {
    SEC_15("15s", 15_000L),
    SEC_30("30s", 30_000L),
    SEC_60("60s", 60_000L),
    CUSTOM("Custom", null)
}

@OptIn(UnstableApi::class)
@Composable
fun VideoExportScreen(
    track: Track?,
    audioEffects: TrackAudioEffects,
    initialPositionMs: Long,
    smartNormalizationEnabled: Boolean,
    onClose: () -> Unit
) {
    AnimatedVisibility(
        visible = track != null,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        if (track != null) {
            VideoExportContent(
                track = track,
                audioEffects = audioEffects,
                initialPositionMs = initialPositionMs,
                smartNormalizationEnabled = smartNormalizationEnabled,
                onClose = onClose
            )
        }
    }
}


@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoExportContent(
    track: Track,
    audioEffects: TrackAudioEffects,
    initialPositionMs: Long,
    smartNormalizationEnabled: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val speed = audioEffects.speed.coerceIn(0.5f, 4.0f)

    val effectTags = remember(audioEffects) { TrackVideoExporter.extractEffectTags(audioEffects) }
    val hasTags = effectTags.isNotEmpty()

    val palette by produceState(
        initialValue = CoverColorExtractor.getCached(track.coverFile) ?: CoverGlowPalette.NeutralWhite,
        key1 = track.coverFile
    ) {
        value = CoverColorExtractor.extract(track.coverFile)
    }

    var effectiveRealDurationMs by remember(track.id) { mutableLongStateOf(30_000L) }
    var durationLoaded by remember(track.id) { mutableStateOf(false) }

    var selectedPreset by remember(track.id) { mutableStateOf(ClipPreset.SEC_30) }
    var clipStartRealMs by remember(track.id) { mutableLongStateOf(0L) }
    var customStartRealMs by remember(track.id) { mutableLongStateOf(0L) }
    var customEndRealMs by remember(track.id) { mutableLongStateOf(30_000L) }

    var showEqualizer by remember { mutableStateOf(true) }
    var showTrackInfo by remember { mutableStateOf(true) }
    var showTags by remember(hasTags) { mutableStateOf(hasTags) }
    var showParticles by remember { mutableStateOf(true) }

    var contentScale by remember { mutableFloatStateOf(1.0f) }
    var contentOffsetYNorm by remember { mutableFloatStateOf(0.0f) }
    var isDraggingContent by remember { mutableStateOf(false) }
    var exportBackground by remember { mutableStateOf<ExportBackground>(ExportBackground.LiquidMesh) }

    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableStateOf(VideoExportProgress(0f, "Preparing...")) }
    var exportJob by remember { mutableStateOf<Job?>(null) }
    var exportedFile by remember { mutableStateOf<File?>(null) }
    var savedToGallery by remember { mutableStateOf(false) }
    var isSavingGallery by remember { mutableStateOf(false) }

    val hasTikTok = remember { ShareHelper.findInstalledTikTokPackage(context) != null }

    // Пикер кастомного фото или видео для фона
    val bgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            exportBackground = if (mime.startsWith("video/")) {
                ExportBackground.CustomVideo(uri)
            } else {
                ExportBackground.CustomImage(uri)
            }
        }
    }

    // Чистим папку временных экспортов при входе и при закрытии экрана
    LaunchedEffect(track.id) {
        withContext(Dispatchers.IO) {
            TrackVideoExporter.clearAllExports(context)
        }
    }



    // Локальный превью-плеер со всеми эффектами трека
    val previewVisualRef = remember { arrayOf(AudioVisualFrame.EMPTY) }
    var isPreviewPlaying by remember { mutableStateOf(false) }

    var previewRelPosMs by remember(track.id) { mutableLongStateOf(0L) }
    var isScrubbingPreview by remember { mutableStateOf(false) }
    var bgSyncVersion by remember(track.id) { mutableIntStateOf(0) }

    val previewPlayer = remember(track.id) {
        createPreviewPlayer(
            context = context,
            track = track,
            effects = audioEffects,
            smartNormalizationEnabled = smartNormalizationEnabled,
            onFrame = { frame -> previewVisualRef[0] = frame }
        )
    }

    fun resetPreviewToClipStart(startRealMs: Long) {
        previewRelPosMs = 0L
        previewPlayer.seekTo((startRealMs * speed).toLong())
        bgSyncVersion++
    }

    LaunchedEffect(track.id, speed) {
        val rawMs = withContext(Dispatchers.IO) {
            TrackVideoExporter.readSourceDurationMs(track.file)
        }.coerceAtLeast(1_000L)
        val minMs = track.trimStartMs.coerceAtLeast(0L)
        val maxMs = track.trimEndMs?.takeIf { it > minMs }?.coerceAtMost(rawMs) ?: rawMs
        val mediaSpanMs = (maxMs - minMs).coerceAtLeast(1_000L)
        val realSpanMs = (mediaSpanMs / speed).toLong().coerceAtLeast(1_000L)

        effectiveRealDurationMs = realSpanMs
        customStartRealMs = 0L
        customEndRealMs = realSpanMs

        selectedPreset = when {
            realSpanMs >= 30_000L -> ClipPreset.SEC_30
            realSpanMs >= 15_000L -> ClipPreset.SEC_15
            else -> ClipPreset.CUSTOM
        }
        val initialDur = selectedPreset.durationMs?.coerceAtMost(realSpanMs) ?: realSpanMs
        val maxStart = (realSpanMs - initialDur).coerceAtLeast(0L)
        val initialRealPos = (initialPositionMs / speed).toLong().coerceAtLeast(0L)
        clipStartRealMs = if (initialRealPos <= maxStart) initialRealPos else 0L
        resetPreviewToClipStart(clipStartRealMs)
        durationLoaded = true
    }

    val minCustomLenMs = min(3_000L, effectiveRealDurationMs)
    val activeStartRealMs: Long
    val activeClipDurationMs: Long
    if (selectedPreset == ClipPreset.CUSTOM) {
        val safeStart = customStartRealMs.coerceIn(0L, (effectiveRealDurationMs - minCustomLenMs).coerceAtLeast(0L))
        val safeEnd = customEndRealMs.coerceIn((safeStart + minCustomLenMs).coerceAtMost(effectiveRealDurationMs), effectiveRealDurationMs)
        activeStartRealMs = safeStart
        activeClipDurationMs = (safeEnd - safeStart).coerceAtLeast(1_000L)
    } else {
        val dur = (selectedPreset.durationMs ?: effectiveRealDurationMs).coerceAtMost(effectiveRealDurationMs)
        val maxStart = (effectiveRealDurationMs - dur).coerceAtLeast(0L)
        activeStartRealMs = clipStartRealMs.coerceIn(0L, maxStart)
        activeClipDurationMs = dur
    }
    val maxPresetStartRealMs = (effectiveRealDurationMs - activeClipDurationMs).coerceAtLeast(0L)


    DisposableEffect(lifecycleOwner, previewPlayer) {
        isPreviewPlaying = previewPlayer.isPlaying
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPreviewPlaying = playing
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                previewPlayer.pause()
            }
        }
        previewPlayer.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            previewPlayer.removeListener(listener)
            previewPlayer.release()
        }
    }


    LaunchedEffect(isPreviewPlaying, activeStartRealMs, activeClipDurationMs, speed) {
        if (!isPreviewPlaying) return@LaunchedEffect
        val startMediaMs = (activeStartRealMs * speed).toLong()
        val endMediaMs = ((activeStartRealMs + activeClipDurationMs) * speed).toLong()
        while (true) {
            if (!isScrubbingPreview) {
                val posMediaMs = previewPlayer.currentPosition
                if (posMediaMs >= endMediaMs - 40L || posMediaMs < startMediaMs - 500L) {
                    previewPlayer.seekTo(startMediaMs)
                    previewRelPosMs = 0L
                    bgSyncVersion++
                } else {
                    val posRealMs = (posMediaMs / speed).toLong()
                    previewRelPosMs = (posRealMs - activeStartRealMs).coerceIn(0L, activeClipDurationMs)
                }
            }
            delay(50L)
        }
    }

    val idleBars = remember {
        FloatArray(AudioVisualFrame.BAR_COUNT) { i ->
            val center = AudioVisualFrame.BAR_COUNT / 2f
            val d = abs(i - center) / center
            (0.18f + 0.42f * (1f - d.pow(1.4f)) * (0.65f + 0.35f * sin(i * 0.9f))).coerceIn(0.08f, 0.72f)
        }
    }
    val previewBars = remember { idleBars.copyOf() }
    var previewBeat by remember { mutableFloatStateOf(0f) }
    var previewDrawTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(isPreviewPlaying, exportedFile, isExporting) {
        if (exportedFile != null || isExporting) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos

                if (isPreviewPlaying) {
                    val frame = previewVisualRef[0]
                    val beatTau = if (frame.beatEnergy > previewBeat) 0.032f else 0.21f
                    previewBeat += (frame.beatEnergy - previewBeat) * (1f - exp(-dt / beatTau))

                    val att = 1f - exp(-dt / 0.028f)
                    val rel = 1f - exp(-dt / 0.155f)
                    for (i in previewBars.indices) {
                        val target = if (i < frame.bars.size) frame.bars[i] else 0f
                        val cur = previewBars[i]
                        previewBars[i] = cur + (target - cur) * if (target > cur) att else rel
                    }
                } else {
                    previewBeat *= (1f - dt * 4f).coerceIn(0f, 1f)
                    val k = (dt * 6f).coerceIn(0f, 1f)
                    for (i in previewBars.indices) {
                        previewBars[i] += (idleBars[i] - previewBars[i]) * k
                    }
                }
                previewDrawTick++
            }
        }
    }

    fun discardExportedTempFile() {
        val fileToDelete = exportedFile
        exportedFile = null
        savedToGallery = false
        if (fileToDelete != null) {
            scope.launch(Dispatchers.IO) {
                delay(80L)
                TrackVideoExporter.deleteExportFile(fileToDelete)
            }
        }
    }

    fun togglePreviewPlayback() {
        if (isExporting || exportedFile != null) return
        if (previewPlayer.isPlaying) {
            previewPlayer.pause()
        } else {
            val resumeRel = if (previewRelPosMs >= activeClipDurationMs - 150L) {
                0L
            } else {
                previewRelPosMs.coerceIn(0L, activeClipDurationMs)
            }
            previewRelPosMs = resumeRel
            val targetMediaMs = ((activeStartRealMs + resumeRel) * speed).toLong()
            if (abs(previewPlayer.currentPosition - targetMediaMs) > 120L) {
                previewPlayer.seekTo(targetMediaMs)
            }
            previewPlayer.play()
        }
    }

    fun startExport() {
        if (isExporting) return
        previewPlayer.pause()
        discardExportedTempFile()
        isExporting = true
        exportProgress = VideoExportProgress(0.01f, "Starting...")

        exportJob = scope.launch {
            try {
                val outFile = TrackVideoExporter.export(
                    context = context,
                    request = VideoExportRequest(
                        track = track,
                        effects = audioEffects,
                        smartNormalizationEnabled = smartNormalizationEnabled,
                        clipStartRealMs = activeStartRealMs,
                        clipDurationRealMs = activeClipDurationMs,
                        showEqualizer = showEqualizer,
                        showTrackInfo = showTrackInfo,
                        showTags = showTags && hasTags,
                        showParticles = showParticles,
                        contentScale = contentScale,
                        contentOffsetYNorm = contentOffsetYNorm,
                        background = exportBackground
                    ),
                    onProgress = { progress -> exportProgress = progress }
                )
                exportedFile = outFile
            } catch (_: CancellationException) {
                Toast.makeText(context, "Export cancelled", Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) {
                Toast.makeText(
                    context,
                    "Export failed: ${e.message ?: "unknown error"}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isExporting = false
                exportJob = null
            }
        }
    }

    fun handleClose() {
        exportJob?.cancel()
        previewPlayer.pause()
        discardExportedTempFile()
        onClose()
    }

    BackHandler {
        if (isExporting) {
            exportJob?.cancel()
        } else {
            handleClose()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FvkColors.Background)
            .systemBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Верхняя панель
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = ::handleClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = FvkColors.TextPrimary
                )
            }
            Text(
                text = when {
                    isExporting -> "Exporting"
                    exportedFile != null -> "Video ready"
                    else -> "Create video"
                },
                color = FvkColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center
            )
            if (!isExporting) {
                Text(
                    text = "9:16",
                    color = FvkColors.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            } else {
                Spacer(modifier = Modifier.width(48.dp))
            }
        }

        // Основная область: Экспорт (CapCut-стиль) / Превью / Готовое видео
        if (isExporting) {
            Spacer(modifier = Modifier.weight(0.7f))

            // Компактная карточка превью по центру (как в CapCut)
            val miniShape = RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier
                    .height(256.dp)
                    .aspectRatio(9f / 16f)
                    .shadow(16.dp, miniShape)
                    .clip(miniShape)
                    .background(Color(0xFF0E1015))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), miniShape)
            ) {
                SceneCompositionPreview(
                    track = track,
                    palette = palette,
                    background = exportBackground,
                    isPreviewPlaying = false,
                    playbackSpeed = audioEffects.speed,
                    showEqualizer = showEqualizer,
                    showTrackInfo = showTrackInfo,
                    showTags = showTags && hasTags,
                    effectTags = effectTags,
                    showParticles = false,
                    liveParticles = false,
                    contentScale = contentScale,
                    contentOffsetYNorm = contentOffsetYNorm,
                    previewBeat = 0f,
                    previewBars = idleBars,
                    previewDrawTick = 0,
                    showCenterGuide = false,
                    currentRelMs = previewRelPosMs.coerceIn(0L, activeClipDurationMs),
                    isScrubbing = isScrubbingPreview,
                    bgSyncVersion = bgSyncVersion,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "${(exportProgress.fraction * 100).toInt()}%",
                color = FvkColors.TextPrimary,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = exportProgress.stageLabel,
                color = FvkColors.TextSecondary,
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            LinearProgressIndicator(
                progress = { exportProgress.fraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(6.dp)
                    .clip(CircleShape),
                color = FvkColors.Accent,
                trackColor = Color.White.copy(alpha = 0.14f)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Keep the app open while exporting",
                color = FvkColors.TextMuted,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.weight(1f))

            OutlinedButton(
                onClick = { exportJob?.cancel() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Cancel export",
                    color = FvkColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            Spacer(modifier = Modifier.height(4.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val frameShape = RoundedCornerShape(20.dp)
                val readyFile = exportedFile

                if (readyFile != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                            .shadow(18.dp, frameShape)
                            .clip(frameShape)
                            .background(Color(0xFF0C0C0C))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), frameShape)
                    ) {
                        ExportedVideoPlayerView(
                            videoFile = readyFile,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    var snappedToCenter by remember { mutableStateOf(abs(contentOffsetYNorm) < 0.001f) }
                    var rawDragOffset by remember { mutableFloatStateOf(contentOffsetYNorm) }

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                            .shadow(18.dp, frameShape)
                            .clip(frameShape)
                            .background(Color(0xFF0C0C0C))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), frameShape)
                    ) {
                        val previewHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(onTap = { togglePreviewPlayback() })
                                }
                                .pointerInput(previewHeightPx) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            isDraggingContent = true
                                            rawDragOffset = contentOffsetYNorm
                                            snappedToCenter = abs(contentOffsetYNorm) < 0.001f
                                        },
                                        onDragEnd = { isDraggingContent = false },
                                        onDragCancel = { isDraggingContent = false },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            rawDragOffset = (rawDragOffset + dragAmount / previewHeightPx)
                                                .coerceIn(TrackVideoExporter.MIN_OFFSET_Y, TrackVideoExporter.MAX_OFFSET_Y)
                                            if (abs(rawDragOffset) < 0.015f) {
                                                if (!snappedToCenter) {
                                                    snappedToCenter = true
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                contentOffsetYNorm = 0f
                                            } else {
                                                snappedToCenter = false
                                                contentOffsetYNorm = rawDragOffset
                                            }
                                        }
                                    )
                                }
                        ) {
                            SceneCompositionPreview(
                                track = track,
                                palette = palette,
                                background = exportBackground,
                                isPreviewPlaying = isPreviewPlaying,
                                playbackSpeed = audioEffects.speed,
                                showEqualizer = showEqualizer,
                                showTrackInfo = showTrackInfo,
                                showTags = showTags && hasTags,
                                effectTags = effectTags,
                                showParticles = showParticles,
                                liveParticles = true,
                                contentScale = contentScale,
                                contentOffsetYNorm = contentOffsetYNorm,
                                previewBeat = previewBeat,
                                previewBars = previewBars,
                                previewDrawTick = previewDrawTick,
                                showCenterGuide = isDraggingContent && abs(contentOffsetYNorm) < 0.001f,
                                modifier = Modifier.fillMaxSize()
                            )

                            PreviewScrubberBar(
                                isPlaying = isPreviewPlaying,
                                isDraggingContent = isDraggingContent,
                                currentRelMs = previewRelPosMs.coerceIn(0L, activeClipDurationMs),
                                totalDurationMs = activeClipDurationMs,
                                onTogglePlayPause = ::togglePreviewPlayback,
                                onScrubStart = { isScrubbingPreview = true },
                                onScrubChange = { targetRelMs -> previewRelPosMs = targetRelMs },
                                onScrubEnd = { targetRelMs ->
                                    previewRelPosMs = targetRelMs
                                    previewPlayer.seekTo(((activeStartRealMs + targetRelMs) * speed).toLong())
                                    bgSyncVersion++
                                    isScrubbingPreview = false
                                },
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Нижняя панель: либо кнопки готового видео, либо настройки
            if (exportedFile != null) {
                val readyFile = exportedFile!!
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { ShareHelper.shareVideoToTikTok(context, readyFile) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FvkColors.Accent,
                                contentColor = Color.Black
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (hasTikTok) "Share to TikTok" else "Share video",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (hasTikTok) {
                            OutlinedButton(
                                onClick = { ShareHelper.shareVideo(context, readyFile) },
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "More apps",
                                    tint = FvkColors.TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            enabled = !isSavingGallery && !savedToGallery,
                            onClick = {
                                isSavingGallery = true
                                scope.launch {
                                    TrackVideoExporter.saveToGallery(context, readyFile)
                                        .onSuccess {
                                            savedToGallery = true
                                            Toast.makeText(context, "Saved to Movies/FVKLI", Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                "Save failed: ${err.message}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    isSavingGallery = false
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = if (savedToGallery) Icons.Rounded.Check else Icons.Rounded.Download,
                                contentDescription = null,
                                tint = if (savedToGallery) FvkColors.Accent else FvkColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    savedToGallery -> "Saved to Gallery"
                                    isSavingGallery -> "Saving..."
                                    else -> "Save to Gallery"
                                },
                                color = if (savedToGallery) FvkColors.Accent else FvkColors.TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        OutlinedButton(
                            onClick = { discardExportedTempFile() },
                            modifier = Modifier.height(46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = "Edit",
                                color = FvkColors.TextSecondary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 1. Пресеты длины: 15s / 30s / 60s / Custom
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ClipPreset.entries.forEach { preset ->
                            val available = preset.durationMs == null ||
                                    effectiveRealDurationMs >= preset.durationMs
                            val selected = preset == selectedPreset
                            ExportOptionChip(
                                label = preset.label,
                                selected = selected,
                                enabled = available,
                                onClick = {
                                    selectedPreset = preset
                                    if (preset == ClipPreset.CUSTOM) {
                                        customStartRealMs = 0L
                                        customEndRealMs = effectiveRealDurationMs
                                        resetPreviewToClipStart(0L)
                                    } else {
                                        val newDur = (preset.durationMs ?: effectiveRealDurationMs)
                                            .coerceAtMost(effectiveRealDurationMs)
                                        val newMaxStart = (effectiveRealDurationMs - newDur).coerceAtLeast(0L)
                                        clipStartRealMs = clipStartRealMs.coerceIn(0L, newMaxStart)
                                        resetPreviewToClipStart(clipStartRealMs)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }


                    if (selectedPreset == ClipPreset.CUSTOM && effectiveRealDurationMs > minCustomLenMs) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .systemGestureExclusion(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = TimeUtils.formatDuration(activeStartRealMs),
                                color = FvkColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.width(38.dp),
                                textAlign = TextAlign.Start
                            )
                            RangeSlider(
                                value = activeStartRealMs.toFloat()..(activeStartRealMs + activeClipDurationMs).toFloat(),
                                onValueChange = { range ->
                                    var s = range.start.toLong().coerceIn(0L, effectiveRealDurationMs)
                                    var e = range.endInclusive.toLong().coerceIn(0L, effectiveRealDurationMs)
                                    if (e - s < minCustomLenMs) {
                                        if (s != customStartRealMs) {
                                            s = (e - minCustomLenMs).coerceAtLeast(0L)
                                        } else {
                                            e = (s + minCustomLenMs).coerceAtMost(effectiveRealDurationMs)
                                        }
                                    }
                                    customStartRealMs = s
                                    customEndRealMs = e
                                    previewRelPosMs = 0L
                                },
                                onValueChangeFinished = {
                                    resetPreviewToClipStart(customStartRealMs)
                                },
                                valueRange = 0f..effectiveRealDurationMs.toFloat(),
                                modifier = Modifier.weight(1f),
                                startThumb = { FvkSliderThumb() },
                                endThumb = { FvkSliderThumb() },
                                track = { state ->
                                    val span = (state.valueRange.endInclusive - state.valueRange.start).coerceAtLeast(1e-6f)
                                    FvkSliderTrack(
                                        startFraction = (state.activeRangeStart - state.valueRange.start) / span,
                                        endFraction = (state.activeRangeEnd - state.valueRange.start) / span,
                                        inactiveColor = Color.White.copy(alpha = 0.18f),
                                        showStartThumb = true
                                    )
                                }

                            )
                            Text(
                                text = TimeUtils.formatDuration(activeStartRealMs + activeClipDurationMs),
                                color = FvkColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.width(38.dp),
                                textAlign = TextAlign.End
                            )
                        }
                    } else if (selectedPreset != ClipPreset.CUSTOM && maxPresetStartRealMs > 500L) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .systemGestureExclusion(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = TimeUtils.formatDuration(activeStartRealMs),
                                color = FvkColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.width(38.dp),
                                textAlign = TextAlign.Start
                            )
                            Slider(
                                value = activeStartRealMs.toFloat(),
                                onValueChange = {
                                    clipStartRealMs = it.toLong()
                                    previewRelPosMs = 0L
                                },
                                onValueChangeFinished = {
                                    resetPreviewToClipStart(clipStartRealMs)
                                },
                                valueRange = 0f..maxPresetStartRealMs.toFloat(),
                                modifier = Modifier.weight(1f),
                                thumb = { FvkSliderThumb() },
                                track = { state ->
                                    val span = (state.valueRange.endInclusive - state.valueRange.start).coerceAtLeast(1e-6f)
                                    FvkSliderTrack(
                                        endFraction = (state.value - state.valueRange.start) / span,
                                        inactiveColor = Color.White.copy(alpha = 0.18f)
                                    )
                                }
                            )
                            Text(
                                text = TimeUtils.formatDuration(activeStartRealMs + activeClipDurationMs),
                                color = FvkColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.width(38.dp),
                                textAlign = TextAlign.End
                            )
                        }
                    }

                    // 3. Кастомный фон (Auto / Photo / Video) + Масштаб контента
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val isCustomBg = exportBackground != ExportBackground.LiquidMesh
                        val bgShape = RoundedCornerShape(10.dp)
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(bgShape)
                                .background(
                                    if (isCustomBg) FvkColors.Accent.copy(alpha = 0.22f)
                                    else Color.White.copy(alpha = 0.07f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isCustomBg) FvkColors.Accent.copy(alpha = 0.55f)
                                    else Color.White.copy(alpha = 0.09f),
                                    shape = bgShape
                                )
                                .clickable {
                                    previewPlayer.pause()
                                    bgPickerLauncher.launch(arrayOf("image/*", "video/*"))
                                }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (exportBackground is ExportBackground.CustomVideo) {
                                    Icons.Rounded.Videocam
                                } else {
                                    Icons.Rounded.Image
                                },
                                contentDescription = null,
                                tint = if (isCustomBg) FvkColors.Accent else FvkColors.TextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = when (exportBackground) {
                                    ExportBackground.LiquidMesh -> "BG: Auto"
                                    is ExportBackground.CustomImage -> "Photo"
                                    is ExportBackground.CustomVideo -> "Video"
                                },
                                color = if (isCustomBg) FvkColors.Accent else FvkColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                            if (isCustomBg) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Reset background",
                                    tint = FvkColors.Accent,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clip(CircleShape)
                                        .clickable { exportBackground = ExportBackground.LiquidMesh }
                                )
                            }
                        }

                        Text(
                            text = "Size",
                            color = FvkColors.TextSecondary,
                            fontSize = 12.sp
                        )

                        Slider(
                            value = contentScale,
                            onValueChange = { contentScale = it },
                            valueRange = TrackVideoExporter.MIN_CONTENT_SCALE..TrackVideoExporter.MAX_CONTENT_SCALE,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp),
                            thumb = { FvkSliderThumb(height = 24.dp) },
                            track = { state ->
                                val span = (state.valueRange.endInclusive - state.valueRange.start).coerceAtLeast(1e-6f)
                                FvkSliderTrack(
                                    endFraction = (state.value - state.valueRange.start) / span,
                                    inactiveColor = Color.White.copy(alpha = 0.18f),
                                    trackHeight = 10.dp,
                                    thumbHeight = 24.dp
                                )
                            }
                        )

                        val isLayoutModified = abs(contentScale - 1f) > 0.01f || abs(contentOffsetYNorm) > 0.005f
                        Text(
                            text = "${(contentScale * 100).roundToInt()}%",
                            color = if (isLayoutModified) FvkColors.Accent else FvkColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = isLayoutModified) {
                                    contentScale = 1.0f
                                    contentOffsetYNorm = 0f
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }

                    // 4. Переключатели оформления: Equalizer | Track info | Tags | Particles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExportOptionChip(
                            label = "Equalizer",
                            selected = showEqualizer,
                            onClick = { showEqualizer = !showEqualizer },
                            modifier = Modifier.weight(1f)
                        )
                        ExportOptionChip(
                            label = "Info",
                            selected = showTrackInfo,
                            onClick = { showTrackInfo = !showTrackInfo },
                            modifier = Modifier.weight(1f)
                        )
                        ExportOptionChip(
                            label = "Tags",
                            selected = showTags && hasTags,
                            enabled = hasTags,
                            onClick = { showTags = !showTags },
                            modifier = Modifier.weight(1f)
                        )
                        ExportOptionChip(
                            label = "Particles",
                            selected = showParticles,
                            onClick = { showParticles = !showParticles },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // 5. Кнопка создания видео
                    Button(
                        enabled = durationLoaded,
                        onClick = ::startExport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FvkColors.Accent,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MovieCreation,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Create video (${TimeUtils.formatDuration(activeClipDurationMs)})",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SceneCompositionPreview(
    track: Track,
    palette: CoverGlowPalette,
    background: ExportBackground,
    isPreviewPlaying: Boolean,
    playbackSpeed: Float,
    showEqualizer: Boolean,
    showTrackInfo: Boolean,
    showTags: Boolean,
    effectTags: List<String>,
    showParticles: Boolean,
    liveParticles: Boolean,
    contentScale: Float,
    contentOffsetYNorm: Float,
    previewBeat: Float,
    previewBars: FloatArray,
    previewDrawTick: Int,
    showCenterGuide: Boolean,
    currentRelMs: Long = 0L,
    isScrubbing: Boolean = false,
    bgSyncVersion: Int = 0,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier) {
        val boxW = maxWidth
        val boxH = maxHeight
        val cardSize = boxW * TrackVideoExporter.COVER_BASE_WIDTH_FRAC * contentScale
        val coverCenterY = boxH * (TrackVideoExporter.COVER_BASE_CENTER_Y_FRAC + contentOffsetYNorm)
        val coverTop = coverCenterY - cardSize * 0.5f

        // 1. Фон: Auto (Liquid Mesh) / Custom Photo / Custom Video
        when (background) {
            ExportBackground.LiquidMesh -> {
                if (liveParticles) {
                    PlayerSmokeLayer(
                        trackId = track.id,
                        palette = palette,
                        isPlaying = isPreviewPlaying,
                        playbackSpeed = playbackSpeed,
                        showMesh = true,
                        showParticles = showParticles,
                        coverCenterProvider = { Offset.Zero },
                        coverHalfSizeProvider = { 0f },
                        beatProvider = { previewBeat },
                        visibilityProvider = { 1f },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    val c0 = palette.meshColors.getOrElse(0) { palette.color }
                    val c1 = palette.meshColors.getOrElse(1) { Color(0xFF0C0F14) }
                    val c2 = palette.meshColors.getOrElse(2) { palette.color }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        c0.copy(alpha = 0.72f),
                                        c2.copy(alpha = 0.52f),
                                        c1
                                    )
                                )
                            )
                    )
                }
            }

            is ExportBackground.CustomImage -> {
                AsyncImage(
                    model = background.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.34f))
                )
                if (liveParticles && showParticles) {
                    PlayerSmokeLayer(
                        trackId = track.id,
                        palette = palette,
                        isPlaying = isPreviewPlaying,
                        playbackSpeed = playbackSpeed,
                        showMesh = false,
                        showParticles = true,
                        coverCenterProvider = { Offset.Zero },
                        coverHalfSizeProvider = { 0f },
                        beatProvider = { previewBeat },
                        visibilityProvider = { 1f },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            is ExportBackground.CustomVideo -> {
                if (liveParticles) {
                    BackgroundVideoPreviewView(
                        videoUri = background.uri,
                        isPlaying = isPreviewPlaying,
                        isScrubbing = isScrubbing,
                        currentRelMs = currentRelMs,
                        bgSyncVersion = bgSyncVersion,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF101318))
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.34f))
                )
                if (liveParticles && showParticles) {
                    PlayerSmokeLayer(
                        trackId = track.id,
                        palette = palette,
                        isPlaying = isPreviewPlaying,
                        playbackSpeed = playbackSpeed,
                        showMesh = false,
                        showParticles = true,
                        coverCenterProvider = { Offset.Zero },
                        coverHalfSizeProvider = { 0f },
                        beatProvider = { previewBeat },
                        visibilityProvider = { 1f },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Тонкая горизонтальная направляющая при прилипании к центру во время перетаскивания
        if (showCenterGuide) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = coverCenterY)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(FvkColors.Accent.copy(alpha = 0.45f))
            )
        }

        // 2. Обложка + векторный эквалайзер
        val cardShape = RoundedCornerShape(cardSize * 0.062f)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = coverTop)
                .size(cardSize)
                .shadow(12.dp, cardShape)
                .clip(cardShape)
                .background(Color(0xFF181A20))
                .border(0.8.dp, Color.White.copy(alpha = 0.18f), cardShape),
            contentAlignment = Alignment.Center
        ) {
            if (track.coverFile != null) {
                AsyncImage(
                    model = track.coverFile,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(cardSize * 0.34f)
                )
            }

            if (showEqualizer) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    previewDrawTick
                    val barCount = previewBars.size
                    val margin = size.width * 0.165f
                    val waveW = (size.width - margin * 2f).coerceAtLeast(1f)
                    val step = waveW / (barCount - 1).coerceAtLeast(1)
                    val barW = (step * 0.42f).coerceIn(1f, 4f)
                    val centerY = size.height * 0.75f
                    val maxHalfH = size.height * 0.095f
                    val minHalfH = barW * 0.55f

                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to Color.Black.copy(alpha = 0.22f),
                            0.65f to Color.Black.copy(alpha = 0.08f),
                            1.0f to Color.Transparent,
                            center = Offset(size.width * 0.5f, centerY),
                            radius = size.width * 0.38f
                        ),
                        radius = size.width * 0.38f,
                        center = Offset(size.width * 0.5f, centerY)
                    )
                    for (i in 0 until barCount) {
                        val v = previewBars[i].coerceIn(0f, 1f)
                        val halfH = minHalfH + (maxHalfH - minHalfH) * v
                        val x = margin + i * step
                        drawLine(
                            color = Color.Black.copy(alpha = 0.28f),
                            start = Offset(x, centerY - halfH),
                            end = Offset(x, centerY + halfH),
                            strokeWidth = barW + 1.4f,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = Color.White.copy(alpha = 0.74f + 0.24f * v),
                            start = Offset(x, centerY - halfH),
                            end = Offset(x, centerY + halfH),
                            strokeWidth = barW,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        // 3. Диагональные матовые ленты-уголки с векторным FVKLI (единая отрисовка с экспортом)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val wF = size.width
            val hF = size.height
            val cardPx = wF * TrackVideoExporter.COVER_BASE_WIDTH_FRAC * contentScale
            val left = (wF - cardPx) * 0.5f
            val centerY = hF * (TrackVideoExporter.COVER_BASE_CENTER_Y_FRAC + contentOffsetYNorm)
            val top = centerY - cardPx * 0.5f
            val coverRectF = android.graphics.RectF(left, top, left + cardPx, top + cardPx)
            drawIntoCanvas { canvas ->
                TrackVideoExporter.drawCoverStamp(canvas.nativeCanvas, coverRectF, palette)
            }
        }



        // 4. Название (бегущая строка если длинное), артист и деликатные теги
        val hasAnyBelow = showTrackInfo || (showTags && effectTags.isNotEmpty())
        if (hasAnyBelow) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = coverTop + cardSize + boxH * 0.024f * contentScale)
                    .width(cardSize * 0.96f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (showTrackInfo) {
                    val titleSizeSp = (boxW.value * 0.045f * contentScale).sp
                    val artistSizeSp = (boxW.value * 0.030f * contentScale).sp

                    AppleMusicMarqueeTitle(
                        text = track.title,
                        fontSize = titleSizeSp,
                        animate = liveParticles,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(boxH * 0.004f * contentScale))
                    Text(
                        text = track.artist,
                        color = Color.White.copy(alpha = 0.70f),
                        fontSize = artistSizeSp,
                        lineHeight = artistSizeSp * 1.15f,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
                if (showTags && effectTags.isNotEmpty()) {
                    if (showTrackInfo) {
                        Spacer(modifier = Modifier.height(boxH * 0.014f * contentScale))
                    }
                    val tagFontSp = (boxW.value * 0.021f * contentScale).sp
                    val pillH = (boxH * 0.023f * contentScale).coerceAtLeast(11.dp)
                    val padH = (boxW * 0.024f * contentScale).coerceAtLeast(4.dp)

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(boxW * 0.015f * contentScale),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        effectTags.forEach { tag ->
                            Box(
                                modifier = Modifier
                                    .height(pillH)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.07f))
                                    .border(0.5.dp, Color.White.copy(alpha = 0.13f), CircleShape)
                                    .padding(horizontal = padH),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tag,
                                    color = Color.White.copy(alpha = 0.62f),
                                    fontSize = tagFontSp,
                                    lineHeight = tagFontSp * 1.05f,
                                    fontWeight = FontWeight.Normal,
                                    style = TextStyle(
                                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackgroundVideoPreviewView(
    videoUri: Uri,
    isPlaying: Boolean,
    isScrubbing: Boolean,
    currentRelMs: Long,
    bgSyncVersion: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val latestRelMs by rememberUpdatedState(currentRelMs)

    val player = remember(videoUri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUri))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            prepare()
        }
    }

    fun seekVideoToClipTime(relMs: Long) {
        val dur = player.duration
        val target = if (dur > 0L && dur != androidx.media3.common.C.TIME_UNSET) {
            relMs % dur
        } else {
            relMs
        }
        player.seekTo(target.coerceAtLeast(0L))
    }

    DisposableEffect(player) {
        var initialSynced = false
        val readyListener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && !initialSynced) {
                    initialSynced = true
                    if (latestRelMs > 0L) {
                        seekVideoToClipTime(latestRelMs)
                    }
                }
            }
        }
        player.addListener(readyListener)
        onDispose {
            player.removeListener(readyListener)
            player.release()
        }
    }

    LaunchedEffect(player, isPlaying, isScrubbing) {
        if (isPlaying && !isScrubbing) {
            player.play()
        } else {
            player.pause()
        }
    }

    LaunchedEffect(player, isScrubbing, currentRelMs) {
        if (isScrubbing) {
            seekVideoToClipTime(currentRelMs)
        }
    }

    LaunchedEffect(player, bgSyncVersion) {
        if (bgSyncVersion > 0) {
            seekVideoToClipTime(latestRelMs)
        }
    }

    AndroidView(
        factory = { ctx ->
            var videoW = 0
            var videoH = 0
            TextureView(ctx).apply {
                fun updateCropMatrix(viewW: Int, viewH: Int) {
                    if (viewW <= 0 || viewH <= 0 || videoW <= 0 || videoH <= 0) return
                    val viewAspect = viewW.toFloat() / viewH.toFloat()
                    val videoAspect = videoW.toFloat() / videoH.toFloat()
                    val sx: Float
                    val sy: Float
                    if (videoAspect > viewAspect) {
                        sx = videoAspect / viewAspect
                        sy = 1f
                    } else {
                        sx = 1f
                        sy = viewAspect / videoAspect
                    }
                    val matrix = Matrix()
                    matrix.setScale(sx, sy, viewW * 0.5f, viewH * 0.5f)
                    setTransform(matrix)
                }

                val sizeListener = object : Player.Listener {
                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            videoW = videoSize.width
                            videoH = videoSize.height
                            updateCropMatrix(width, height)
                        }
                    }
                }
                player.addListener(sizeListener)

                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var surface: Surface? = null
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        surface = Surface(st)
                        player.setVideoSurface(surface)
                        updateCropMatrix(w, h)
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        updateCropMatrix(w, h)
                    }
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        player.removeListener(sizeListener)
                        player.setVideoSurface(null)
                        surface?.release()
                        surface = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier
    )
}

@Composable
private fun ExportOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .background(
                when {
                    !enabled -> Color.White.copy(alpha = 0.03f)
                    selected -> FvkColors.Accent.copy(alpha = 0.22f)
                    else -> Color.White.copy(alpha = 0.07f)
                }
            )
            .border(
                width = 1.dp,
                color = when {
                    !enabled -> Color.White.copy(alpha = 0.04f)
                    selected -> FvkColors.Accent.copy(alpha = 0.55f)
                    else -> Color.White.copy(alpha = 0.09f)
                },
                shape = shape
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> FvkColors.TextMuted.copy(alpha = 0.35f)
                selected -> FvkColors.Accent
                else -> FvkColors.TextPrimary
            },
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(UnstableApi::class)
private fun createPreviewPlayer(
    context: Context,
    track: Track,
    effects: TrackAudioEffects,
    smartNormalizationEnabled: Boolean,
    onFrame: (AudioVisualFrame) -> Unit
): ExoPlayer {
    val processor = FvkAudioProcessor(
        initialVisualsEnabled = true,
        onVisualFrame = { _, frame -> onFrame(frame) }
    )
    val gainDb = if (smartNormalizationEnabled) {
        val engineGain = FvkAudioEngine.getEffectiveGainDb(track.id)
        if (abs(engineGain) > 0.001f) engineGain
        else track.gainDb?.let { (it + 4.0f).coerceIn(-10f, 11f) } ?: 0f
    } else {
        0f
    }
    processor.setDspParameters(
        reverb = effects.reverbEnabled,
        bass = effects.bassEnabled,
        gainDb = gainDb
    )

    val renderersFactory = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            return DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(false)
                .setAudioProcessorChain(FvkAudioProcessorChain(processor))
                .build()
        }
    }

    val itemBuilder = MediaItem.Builder()
        .setMediaId(track.id)
        .setUri(Uri.fromFile(track.file))

    val safeStart = track.trimStartMs.coerceAtLeast(0L)
    val safeEnd = track.trimEndMs?.takeIf { it > safeStart }
    if (safeStart > 0L || safeEnd != null) {
        val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(safeStart)
        if (safeEnd != null) clip.setEndPositionMs(safeEnd)
        itemBuilder.setClippingConfiguration(clip.build())
    }

    return ExoPlayer.Builder(context, renderersFactory).build().apply {
        setMediaItem(itemBuilder.build())
        playbackParameters = PlaybackParameters(effects.speed, effects.effectivePitch)
        repeatMode = Player.REPEAT_MODE_ONE
        prepare()
    }
}

@Composable
private fun ExportedVideoPlayerView(
    videoFile: File,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val player = remember(videoFile.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            play()
        }
    }
    var playing by remember(player) { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner, player) {
        val playerListener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playing = playWhenReady
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                player.pause()
            }
        }
        player.addListener(playerListener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            player.removeListener(playerListener)
            player.release()
        }
    }

    Box(
        modifier = modifier.clickable {
            if (player.playWhenReady) {
                player.pause()
            } else {
                player.play()
            }
        }
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        private var surface: Surface? = null
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            surface = Surface(st)
                            player.setVideoSurface(surface)
                        }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            player.setVideoSurface(null)
                            surface?.release()
                            surface = null
                            return true
                        }
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (!playing) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}

@Composable
private fun AppleMusicMarqueeTitle(
    text: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    animate: Boolean,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = remember(fontSize) {
        TextStyle(
            color = Color.White,
            fontSize = fontSize,
            lineHeight = fontSize * 1.15f,
            fontWeight = FontWeight.Bold,
            platformStyle = PlatformTextStyle(includeFontPadding = false)
        )
    }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val maxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val textLayout = remember(text, style) {
            textMeasurer.measure(
                text = AnnotatedString(text),
                style = style,
                maxLines = 1,
                softWrap = false
            )
        }
        val textWidthPx = textLayout.size.width.toFloat()

        if (textWidthPx <= maxWidthPx) {
            Text(
                text = text,
                style = style,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        } else {
            val gapPx = maxWidthPx * TrackVideoExporter.MARQUEE_GAP_FRAC
            val cyclePx = textWidthPx + gapPx
            var marqueeTimeSec by remember(text, maxWidthPx, animate) { mutableFloatStateOf(0f) }

            LaunchedEffect(text, maxWidthPx, animate) {
                if (!animate) return@LaunchedEffect
                var startNanos = 0L
                while (true) {
                    withFrameNanos { frameNanos ->
                        if (startNanos == 0L) startNanos = frameNanos
                        marqueeTimeSec = (frameNanos - startNanos) / 1_000_000_000f
                    }
                }
            }

            val scrollSpeedPx = (maxWidthPx * TrackVideoExporter.MARQUEE_SPEED_FRAC).coerceAtLeast(1f)
            val scrollDurationSec = cyclePx / scrollSpeedPx
            val periodSec = TrackVideoExporter.MARQUEE_HOLD_SEC + scrollDurationSec
            val phaseSec = marqueeTimeSec % periodSec
            val scrollPx = if (phaseSec <= TrackVideoExporter.MARQUEE_HOLD_SEC) {
                0f
            } else {
                (phaseSec - TrackVideoExporter.MARQUEE_HOLD_SEC) * scrollSpeedPx
            }
            val fadeFrac = TrackVideoExporter.MARQUEE_FADE_FRAC
            val fadePx = (maxWidthPx * fadeFrac).coerceAtLeast(1f)
            val leftFade = ((scrollPx / fadePx).coerceIn(0f, 1f)) *
                    (((cyclePx - scrollPx) / fadePx).coerceIn(0f, 1f))

            val heightDp = with(density) { textLayout.size.height.toDp() }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp)
                    .clipToBounds()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            ) {
                drawText(
                    textLayoutResult = textLayout,
                    topLeft = Offset(-scrollPx, 0f)
                )
                if (cyclePx - scrollPx < size.width) {
                    drawText(
                        textLayoutResult = textLayout,
                        topLeft = Offset(cyclePx - scrollPx, 0f)
                    )
                }
                drawRect(
                    brush = Brush.horizontalGradient(
                        0.0f to Color.Black.copy(alpha = 1f - leftFade),
                        fadeFrac to Color.Black,
                        1.0f - fadeFrac to Color.Black,
                        1.0f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
        }
    }
}
@Composable
private fun PreviewScrubberBar(
    isPlaying: Boolean,
    isDraggingContent: Boolean,
    currentRelMs: Long,
    totalDurationMs: Long,
    onTogglePlayPause: () -> Unit,
    onScrubStart: () -> Unit,
    onScrubChange: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeTotal = totalDurationMs.coerceAtLeast(1L)
    val progress = (currentRelMs.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)

    val latestTotal by rememberUpdatedState(safeTotal)
    val latestOnStart by rememberUpdatedState(onScrubStart)
    val latestOnChange by rememberUpdatedState(onScrubChange)
    val latestOnEnd by rememberUpdatedState(onScrubEnd)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.56f))
            .border(0.6.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .clickable(onClick = onTogglePlayPause),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }

        if (isDraggingContent) {
            Text(
                text = "Drag up / down",
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 10.5.sp,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                textAlign = TextAlign.Center
            )
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .padding(horizontal = 6.dp)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            var targetMs = ((down.position.x / w).coerceIn(0f, 1f) * latestTotal).toLong()
                            latestOnStart()
                            latestOnChange(targetMs)

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                change.consume()
                                targetMs = ((change.position.x / w).coerceIn(0f, 1f) * latestTotal).toLong()
                                latestOnChange(targetMs)
                            }
                            latestOnEnd(targetMs)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                ) {
                    val cy = size.height * 0.5f
                    val trackH = 2.8.dp.toPx()
                    val thumbR = 5.dp.toPx()
                    val startX = thumbR
                    val endX = (size.width - thumbR).coerceAtLeast(startX)
                    val activeX = startX + (endX - startX) * progress

                    drawLine(
                        color = Color.White.copy(alpha = 0.26f),
                        start = Offset(startX, cy),
                        end = Offset(endX, cy),
                        strokeWidth = trackH,
                        cap = StrokeCap.Round
                    )
                    if (activeX > startX) {
                        drawLine(
                            color = FvkColors.Accent,
                            start = Offset(startX, cy),
                            end = Offset(activeX, cy),
                            strokeWidth = trackH,
                            cap = StrokeCap.Round
                        )
                    }
                    drawCircle(
                        color = Color.White,
                        radius = thumbR,
                        center = Offset(activeX, cy)
                    )
                }
            }

            Text(
                text = "${TimeUtils.formatDuration(currentRelMs)}/${TimeUtils.formatDuration(safeTotal)}",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
