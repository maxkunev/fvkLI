package io.github.maxkunev.fvkli.ui.components.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.maxkunev.fvkli.ui.theme.FvkColors

/**
 * Невидимая заглушка под слот thumb в Material 3 Slider/RangeSlider.
 * Визуально палочка рисуется внутри FvkSliderTrack в том же Canvas без рывков и искажений.
 */
@Composable
fun FvkSliderThumb(
    width: Dp = 3.dp,
    height: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    Spacer(modifier = modifier.size(width = width + 2.dp, height = height + 3.dp))
}

@Composable
fun FvkSliderTrack(
    endFraction: Float,
    startFraction: Float = 0f,
    showStartThumb: Boolean = false,
    inactiveColor: Color = Color.White.copy(alpha = 0.2f),
    activeColor: Color = FvkColors.Accent,
    thumbColor: Color = FvkColors.TextPrimary,
    trackHeight: Dp = 12.dp,
    thumbWidth: Dp = 3.dp,
    thumbHeight: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(thumbHeight + 3.dp)
    ) {
        val trackH = trackHeight.toPx()
        val trackTop = (size.height - trackH) * 0.5f
        val trackRadius = trackH * 0.5f

        val thumbW = thumbWidth.toPx()
        val thumbH = thumbHeight.toPx().coerceAtMost(size.height - 2.dp.toPx())
        val padX = (thumbWidth + 2.dp).toPx() * 0.5f
        val travelW = (size.width - padX * 2f).coerceAtLeast(0f)

        fun xFor(fraction: Float): Float = padX + travelW * fraction.coerceIn(0f, 1f)

        val pillPath = Path().apply {
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = trackTop,
                    right = size.width,
                    bottom = trackTop + trackH,
                    cornerRadius = CornerRadius(trackRadius, trackRadius)
                )
            )
        }

        // Неактивный фон трека
        drawPath(path = pillPath, color = inactiveColor)

        val start = startFraction.coerceIn(0f, 1f)
        val end = endFraction.coerceIn(start, 1f)
        val startX = xFor(start)
        val endX = xFor(end)

        // Активная зелёная полоска, строго привязанная к центру ползунка
        clipPath(pillPath) {
            val activeLeft = if (showStartThumb) startX else 0f
            val activeRight = when {
                !showStartThumb && end <= 0.001f -> 0f
                !showStartThumb && end >= 0.999f -> size.width
                else -> endX
            }
            val activeW = (activeRight - activeLeft).coerceAtLeast(0f)
            if (activeW > 0f) {
                drawRect(
                    color = activeColor,
                    topLeft = Offset(activeLeft, trackTop),
                    size = Size(activeW, trackH)
                )
            }
        }

        // Плавная сглаженная палочка-ползунок с мягкой подложкой вместо Modifier.shadow
        fun drawThumbAt(cx: Float) {
            val r = thumbW * 0.5f
            val shadowPad = 1.dp.toPx()
            val shadowR = r + shadowPad
            val top = (size.height - thumbH) * 0.5f

            drawRoundRect(
                color = Color.Black.copy(alpha = 0.28f),
                topLeft = Offset(cx - shadowR, top - shadowPad),
                size = Size(thumbW + shadowPad * 2f, thumbH + shadowPad * 2f),
                cornerRadius = CornerRadius(shadowR, shadowR)
            )
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(cx - r, top),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(r, r)
            )
        }

        if (showStartThumb) {
            drawThumbAt(startX)
        }
        drawThumbAt(endX)
    }
}