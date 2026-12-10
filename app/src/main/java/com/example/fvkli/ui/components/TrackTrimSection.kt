package com.example.fvkli.ui.components

import android.media.MediaMetadataRetriever
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fvkli.models.Track
import com.example.fvkli.ui.theme.FvkColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import com.example.fvkli.ui.components.common.FvkSliderThumb
import com.example.fvkli.ui.components.common.FvkSliderTrack
import androidx.compose.material3.ExperimentalMaterial3Api

private const val MIN_CLIP_MS = 500L
private const val END_SNAP_MS = 100L

private val trackDurationCache = ConcurrentHashMap<String, Long>()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackTrimSection(
    track: Track,
    trimStartMs: Long,
    trimEndMs: Long?,
    onTrimChange: (startMs: Long, endMs: Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val cacheKey = "${track.file.absolutePath}:${track.file.lastModified()}"
    val cachedDuration = remember(cacheKey) { trackDurationCache[cacheKey] }

    var totalDurationMs by remember(cacheKey) { mutableLongStateOf(cachedDuration ?: 0L) }
    var isLoading by remember(cacheKey) { mutableStateOf(cachedDuration == null) }

    var startText by remember(cacheKey) { mutableStateOf(formatTrimTime(trimStartMs)) }
    var endText by remember(cacheKey) {
        mutableStateOf(
            when {
                trimEndMs != null -> formatTrimTime(trimEndMs)
                cachedDuration != null -> formatTrimTime(cachedDuration)
                else -> "--:--.---"
            }
        )
    }

    LaunchedEffect(cacheKey) {
        val loaded = cachedDuration ?: run {
            isLoading = true
            withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(track.file.absolutePath)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                        ?.coerceAtLeast(0L) ?: 0L
                } catch (_: Exception) {
                    0L
                } finally {
                    runCatching { retriever.release() }
                }
            }.also { dur ->
                if (dur >= MIN_CLIP_MS) {
                    trackDurationCache[cacheKey] = dur
                }
            }
        }

        totalDurationMs = loaded
        isLoading = false

        if (loaded >= MIN_CLIP_MS) {
            val safeStart = trimStartMs.coerceIn(0L, (loaded - MIN_CLIP_MS).coerceAtLeast(0L))
            val safeEnd = trimEndMs
                ?.coerceIn(safeStart + MIN_CLIP_MS, loaded)
                ?.takeIf { loaded - it > END_SNAP_MS }

            startText = formatTrimTime(safeStart)
            endText = formatTrimTime(safeEnd ?: loaded)

            if (safeStart != trimStartMs || safeEnd != trimEndMs) {
                onTrimChange(safeStart, safeEnd)
            }
        }
    }

    if (!isLoading && totalDurationMs < MIN_CLIP_MS) return

    val isReady = !isLoading && totalDurationMs >= MIN_CLIP_MS
    val safeStart = if (isReady) {
        trimStartMs.coerceIn(0L, (totalDurationMs - MIN_CLIP_MS).coerceAtLeast(0L))
    } else {
        0L
    }
    val effectiveEnd = if (isReady) {
        (trimEndMs ?: totalDurationMs).coerceIn(safeStart + MIN_CLIP_MS, totalDurationMs)
    } else {
        1L
    }
    val clippedDuration = if (isReady) (effectiveEnd - safeStart).coerceAtLeast(0L) else 0L
    val isTrimmed = isReady && (safeStart > 0L || trimEndMs != null)
    val resetColor by animateColorAsState(
        targetValue = if (isTrimmed) FvkColors.TextSecondary else FvkColors.TextMuted.copy(alpha = 0.35f),
        animationSpec = tween(150),
        label = "trimResetColor"
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isReady) 1f else 0.55f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (isReady) "Trim · ${formatTrimTime(clippedDuration)}" else "Trim · --:--.---",
                color = if (isTrimmed) FvkColors.Accent else FvkColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )


            Text(
                    text = "Reset",
                    color = FvkColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            startText = formatTrimTime(0L)
                            endText = formatTrimTime(totalDurationMs)
                            onTrimChange(0L, null)
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
            )

        }

        RangeSlider(
            value = if (isReady) safeStart.toFloat()..effectiveEnd.toFloat() else 0f..1f,
            enabled = isReady,
            onValueChange = { range ->
                if (!isReady) return@RangeSlider
                var newStart = range.start.roundToLong().coerceIn(0L, totalDurationMs - MIN_CLIP_MS)
                var newEnd = range.endInclusive.roundToLong().coerceIn(MIN_CLIP_MS, totalDurationMs)

                if (newEnd - newStart < MIN_CLIP_MS) {
                    if (newStart != safeStart) {
                        newStart = (newEnd - MIN_CLIP_MS).coerceAtLeast(0L)
                    } else {
                        newEnd = (newStart + MIN_CLIP_MS).coerceAtMost(totalDurationMs)
                    }
                }

                val normalizedEnd = if (totalDurationMs - newEnd <= END_SNAP_MS) null else newEnd
                startText = formatTrimTime(newStart)
                endText = formatTrimTime(normalizedEnd ?: totalDurationMs)
                onTrimChange(newStart, normalizedEnd)
            },
            valueRange = if (isReady) 0f..totalDurationMs.toFloat() else 0f..1f,
            modifier = Modifier.fillMaxWidth(),
            startThumb = { FvkSliderThumb(height = 24.dp) },
            endThumb = { FvkSliderThumb(height = 24.dp) },
            track = { state ->
                val span = (state.valueRange.endInclusive - state.valueRange.start).coerceAtLeast(1e-6f)
                FvkSliderTrack(
                    startFraction = (state.activeRangeStart - state.valueRange.start) / span,
                    endFraction = (state.activeRangeEnd - state.valueRange.start) / span,
                    showStartThumb = true,
                    inactiveColor = Color.White.copy(alpha = 0.16f),
                    trackHeight = 10.dp,
                    thumbHeight = 24.dp
                )
            }
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TrimTimeField(
                label = "Start",
                value = startText,
                enabled = isReady,
                onValueChange = { input ->
                    startText = input
                    val parsed = parseTrimTimeToMs(input) ?: return@TrimTimeField
                    val clampedStart = parsed.coerceIn(0L, (effectiveEnd - MIN_CLIP_MS).coerceAtLeast(0L))
                    onTrimChange(clampedStart, trimEndMs)
                },
                modifier = Modifier.weight(1f)
            )

            TrimTimeField(
                label = "End",
                value = endText,
                enabled = isReady,
                onValueChange = { input ->
                    endText = input
                    val parsed = parseTrimTimeToMs(input) ?: return@TrimTimeField
                    val clampedEnd = parsed.coerceIn(safeStart + MIN_CLIP_MS, totalDurationMs)
                    val normalizedEnd = if (totalDurationMs - clampedEnd <= END_SNAP_MS) null else clampedEnd
                    onTrimChange(safeStart, normalizedEnd)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TrimTimeField(
    label: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = remember { RoundedCornerShape(10.dp) }
    Column(modifier = modifier) {
        Text(
            text = label,
            color = FvkColors.TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(shape)
                .background(FvkColors.SurfaceElevated)
                .border(1.dp, FvkColors.Divider, shape)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicTextField(
                value = value,
                enabled = enabled,
                onValueChange = { raw ->
                    if (raw.length <= 12 && raw.all { it.isDigit() || it == ':' || it == '.' || it == ',' }) {
                        onValueChange(raw)
                    }
                },
                singleLine = true,
                textStyle = TextStyle(
                    color = FvkColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(FvkColors.Accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun formatTrimTime(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSec = safe / 1000L
    val millis = safe % 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    val msPart = millis.toString().padStart(3, '0')
    return if (hours > 0L) {
        "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}.$msPart"
    } else {
        "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}.$msPart"
    }
}

private fun parseTrimTimeToMs(raw: String): Long? {
    val clean = raw.trim().replace(',', '.')
    if (clean.isEmpty()) return null
    val parts = clean.split(':')
    return when (parts.size) {
        1 -> parseSecondsAndMillis(parts[0])
        2 -> {
            val minutes = parts[0].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            val secMs = parseSecondsAndMillis(parts[1]) ?: return null
            minutes * 60_000L + secMs
        }
        3 -> {
            val hours = parts[0].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            val minutes = parts[1].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            val secMs = parseSecondsAndMillis(parts[2]) ?: return null
            hours * 3_600_000L + minutes * 60_000L + secMs
        }
        else -> null
    }
}

private fun parseSecondsAndMillis(token: String): Long? {
    if (token.isEmpty()) return null
    val dotParts = token.split('.')
    if (dotParts.size > 2) return null
    val sec = dotParts[0].ifEmpty { "0" }.toLongOrNull()?.takeIf { it >= 0L } ?: return null
    val millis = if (dotParts.size == 2) {
        val frac = dotParts[1]
        if (frac.isEmpty()) 0L
        else if (!frac.all { it.isDigit() }) return null
        else frac.take(3).padEnd(3, '0').toLong()
    } else {
        0L
    }
    return sec * 1000L + millis
}