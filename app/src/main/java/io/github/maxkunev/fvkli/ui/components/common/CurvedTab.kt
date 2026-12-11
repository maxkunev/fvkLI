package io.github.maxkunev.fvkli.ui.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.maxkunev.fvkli.ui.theme.FvkColors

val CurvedTabShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val flare = w * 0.16f
    val topRadius = h * 0.44f

    moveTo(0f, h)
    cubicTo(
        x1 = flare * 0.6f, y1 = h,
        x2 = flare * 0.9f, y2 = h - flare * 0.4f,
        x3 = flare, y3 = topRadius
    )
    quadraticTo(
        x1 = flare, y1 = 0f,
        x2 = flare + topRadius, y2 = 0f
    )
    lineTo(w - flare - topRadius, 0f)
    quadraticTo(
        x1 = w - flare, y1 = 0f,
        x2 = w - flare, y2 = topRadius
    )
    cubicTo(
        x1 = w - flare * 0.9f, y1 = h - flare * 0.4f,
        x2 = w - flare * 0.6f, y2 = h,
        x3 = w, y3 = h
    )
    close()
}

@Composable
fun CurvedTab(
    icon: ImageVector,
    contentDescription: String,
    backgroundColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 64.dp,
    height: Dp = 26.dp,
    iconSize: Dp = 20.dp,
    iconTint: Color = FvkColors.TextSecondary
) {
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(CurvedTabShape)
            .background(backgroundColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(iconSize)
        )
    }
}