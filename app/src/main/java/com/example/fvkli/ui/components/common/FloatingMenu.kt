package com.example.fvkli.ui.components.common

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
import com.example.fvkli.ui.theme.FvkColors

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