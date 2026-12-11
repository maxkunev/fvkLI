package io.github.maxkunev.fvkli.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.maxkunev.fvkli.models.SortOption
import io.github.maxkunev.fvkli.ui.components.common.FloatingMenuCard
import io.github.maxkunev.fvkli.ui.components.common.FloatingMenuDivider
import io.github.maxkunev.fvkli.ui.components.common.FloatingMenuRow
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import kotlin.math.roundToInt
import androidx.compose.material.icons.rounded.Download

@Composable
fun AddSourceMenuOverlay(
    visible: Boolean,
    fabOffset: Offset,
    hasMiniPlayer: Boolean = false,
    onDismiss: () -> Unit,
    onFromLinkClick: () -> Unit,
    onFromDeviceClick: () -> Unit,
    onDownloadsClick: () -> Unit
) {
    val iconRotation by animateFloatAsState(
        targetValue = if (visible) 45f else 0f,
        label = "fabRotation"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        BackHandler(onBack = onDismiss)

        val density = LocalDensity.current

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(FvkColors.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            val containerHeightPx = constraints.maxHeight.toFloat()
            val gapPx = with(density) { 12.dp.toPx() }
            val menuBottomPadding = if (fabOffset.y > 0f) {
                with(density) { (containerHeightPx - fabOffset.y + gapPx).coerceAtLeast(0f).toDp() }
            } else {
                if (hasMiniPlayer) 180.dp else 104.dp
            }

            FloatingMenuCard(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = menuBottomPadding)
                    .width(IntrinsicSize.Max)
                    .widthIn(min = 148.dp)
            ) {
                FloatingMenuRow("Link", Icons.Rounded.Link, iconFirst = true) {
                    onDismiss()
                    onFromLinkClick()
                }
                FloatingMenuDivider()
                FloatingMenuRow("Local", Icons.Rounded.Smartphone, iconFirst = true) {
                    onDismiss()
                    onFromDeviceClick()
                }
                FloatingMenuDivider()
                FloatingMenuRow("Downloads", Icons.Rounded.Download, iconFirst = true) {
                    onDismiss()
                    onDownloadsClick()
                }
            }

            FloatingActionButton(
                onClick = onDismiss,
                shape = CircleShape,
                containerColor = FvkColors.Accent,
                contentColor = Color.Black,
                modifier = Modifier.offset {
                    IntOffset(fabOffset.x.roundToInt(), fabOffset.y.roundToInt())
                }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Close menu",
                    modifier = Modifier.rotate(iconRotation)
                )
            }
        }
    }
}

@Composable
fun SortMenuOverlay(
    visible: Boolean,
    buttonOffset: Offset,
    selectedOption: SortOption,
    isAscending: Boolean,
    onDismiss: () -> Unit,
    onSelectOption: (SortOption) -> Unit
) {
    val overlayAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        label = "sortMenuAlpha"
    )

    if (!visible && overlayAlpha == 0f) return

    BackHandler(enabled = visible, onBack = onDismiss)

    val density = LocalDensity.current
    var measuredMenuWidthPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f * overlayAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        val screenWidthPx = constraints.maxWidth
        val minMenuWidthDp = 144.dp
        val effectiveMenuWidthPx = if (measuredMenuWidthPx > 0) {
            measuredMenuWidthPx
        } else {
            with(density) { minMenuWidthDp.roundToPx() }
        }
        val edgePadPx = with(density) { 12.dp.roundToPx() }
        val circlePaddingPx = with(density) { 8.dp.roundToPx() }
        val menuTopPx = buttonOffset.y.roundToInt() + with(density) { 38.dp.roundToPx() }
        val menuX = (buttonOffset.x.roundToInt() - circlePaddingPx)
            .coerceIn(edgePadPx, (screenWidthPx - effectiveMenuWidthPx - edgePadPx).coerceAtLeast(edgePadPx))

        Box(
            modifier = Modifier
                .offset { IntOffset(buttonOffset.x.roundToInt(), buttonOffset.y.roundToInt()) }
                .size(24.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .requiredSize(40.dp)
                    .background(Color.White.copy(alpha = 0.12f * overlayAlpha), CircleShape)
            )
            Icon(
                imageVector = Icons.Rounded.SwapVert,
                contentDescription = "Sort tracks",
                tint = FvkColors.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }

        FloatingMenuCard(
            modifier = Modifier
                .offset { IntOffset(menuX, menuTopPx) }
                .graphicsLayer { alpha = overlayAlpha }
                .width(IntrinsicSize.Max)
                .widthIn(min = minMenuWidthDp)
                .onSizeChanged { measuredMenuWidthPx = it.width }
        ) {
            SortMenuRow(
                text = "By date",
                selected = selectedOption == SortOption.DATE,
                isAscending = isAscending,
                onClick = { onSelectOption(SortOption.DATE) }
            )
            FloatingMenuDivider()
            SortMenuRow(
                text = "By name",
                selected = selectedOption == SortOption.NAME,
                isAscending = isAscending,
                onClick = { onSelectOption(SortOption.NAME) }
            )
        }
    }
}

@Composable
private fun SortMenuRow(
    text: String,
    selected: Boolean,
    isAscending: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = text,
            color = FvkColors.TextPrimary,
            fontSize = 15.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = FvkColors.TextMuted,
                    modifier = Modifier.size(17.dp)
                )
                Icon(
                    imageVector = if (isAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                    contentDescription = if (isAscending) "Ascending" else "Descending",
                    tint = FvkColors.TextMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}