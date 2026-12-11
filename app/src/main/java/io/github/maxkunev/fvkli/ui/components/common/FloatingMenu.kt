package io.github.maxkunev.fvkli.ui.components.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

@Composable
fun FloatingMenuCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = FvkColors.SurfaceElevated,
        shadowElevation = 12.dp,
        modifier = modifier
    ) {
        Column(content = content)
    }
}

@Composable
fun FloatingMenuDivider() {
    HorizontalDivider(color = FvkColors.Divider)
}

@Composable
fun FloatingMenuRow(
    text: String,
    icon: ImageVector,
    color: Color = FvkColors.TextPrimary,
    iconFirst: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (iconFirst) Arrangement.spacedBy(12.dp) else Arrangement.SpaceBetween
    ) {
        if (iconFirst) {
            Icon(icon, contentDescription = text, tint = color, modifier = Modifier.size(19.dp))
            Text(text, color = color, fontSize = 15.sp, maxLines = 1)
        } else {
            Text(text, color = color, fontSize = 15.sp, maxLines = 1)
            Icon(icon, contentDescription = text, tint = color, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
fun FloatingMenuToggleRow(
    text: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) FvkColors.Accent else FvkColors.Surface,
        animationSpec = tween(160),
        label = "menuToggleTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) Color.Black else FvkColors.TextSecondary,
        animationSpec = tween(160),
        label = "menuToggleThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 14.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 520f),
        label = "menuToggleOffset"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggle()
            }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = text,
            color = FvkColors.TextPrimary,
            fontSize = 15.sp,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(14.dp))
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(20.dp)
                .clip(CircleShape)
                .background(trackColor)
                .border(
                    width = 1.dp,
                    color = if (checked) FvkColors.Accent else Color.White.copy(alpha = 0.16f),
                    shape = CircleShape
                )
                .padding(2.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}