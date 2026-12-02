package com.example.fvkli.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.fvkli.models.Playlist
import com.example.fvkli.ui.components.common.CurvedTab
import com.example.fvkli.ui.theme.FvkColors
import com.example.fvkli.ui.theme.fvkOutlinedTextFieldColors
import kotlin.math.roundToInt
import com.example.fvkli.ui.library.playlist.PlaylistDestinationSelector
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll


@Composable
fun AddLinkDialog(
    url: String,
    onUrlChange: (String) -> Unit,
    statusText: String,
    isLoading: Boolean,
    progress: Float? = null,
    onDismiss: () -> Unit,
    onMinimize: () -> Unit = {},
    onCancelClick: () -> Unit,
    onDownloadClick: () -> Unit,
    playlists: List<Playlist> = emptyList(),
    selectedPlaylistId: String? = null,
    onSelectPlaylistId: (String?) -> Unit = {},
) {
    val clipboardManager = LocalClipboardManager.current
    val dialogBgColor = FvkColors.Surface

    val displayStatus = statusText.ifBlank { "Waiting" }
    val statusColor = when {
        statusText.isBlank() -> FvkColors.TextHint
        statusText.startsWith("Error", ignoreCase = true) -> FvkColors.Danger
        statusText.startsWith("Ready", ignoreCase = true) ||
                statusText.startsWith("Added", ignoreCase = true) -> FvkColors.Accent
        else -> FvkColors.TextSecondary
    }

    Dialog(
        onDismissRequest = { if (isLoading) onMinimize() else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.End
        ) {
            AnimatedVisibility(
                visible = isLoading,
                enter = fadeIn(tween(200)) + expandVertically(
                    expandFrom = Alignment.Bottom,
                    animationSpec = tween(220)
                ),
                exit = fadeOut(tween(150)) + shrinkVertically(
                    shrinkTowards = Alignment.Bottom,
                    animationSpec = tween(180)
                )
            ) {
                CurvedTab(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Minimize",
                    backgroundColor = dialogBgColor,
                    onClick = onMinimize,
                    width = 56.dp,
                    height = 26.dp,
                    iconSize = 22.dp,
                    modifier = Modifier
                        .padding(end = 22.dp)
                        .offset(y = 1.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = dialogBgColor,
                shadowElevation = 16.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                ) {
                    Text(
                        text = "Add from link",
                        color = FvkColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedTextField(
                        value = url,
                        onValueChange = onUrlChange,
                        enabled = !isLoading,
                        placeholder = {
                            Text(
                                text = "YouTube or TikTok link",
                                color = FvkColors.TextHint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = {
                            if (!isLoading) {
                                if (url.isNotEmpty()) {
                                    IconButton(onClick = { onUrlChange("") }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear",
                                            tint = FvkColors.TextMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            clipboardManager.getText()?.text?.trim()?.let { pasted ->
                                                if (pasted.isNotEmpty()) onUrlChange(pasted)
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = "Paste",
                                            tint = FvkColors.TextMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = fvkOutlinedTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (playlists.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        PlaylistDestinationSelector(
                            playlists = playlists,
                            selectedPlaylistId = selectedPlaylistId,
                            enabled = !isLoading,
                            onSelect = onSelectPlaylistId
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = displayStatus,
                            color = statusColor,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isLoading && progress != null) {
                            Text(
                                text = "${(progress * 100).toInt()}%",
                                color = FvkColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    BlockProgressBar(
                        isActive = isLoading,
                        progress = progress
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { if (isLoading) onCancelClick() else onDismiss() }
                        ) {
                            Text(
                                text = "Cancel",
                                color = if (isLoading) FvkColors.Danger else FvkColors.TextSecondary
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        val downloadEnabled = !isLoading && url.isNotBlank()
                        TextButton(
                            onClick = onDownloadClick,
                            enabled = downloadEnabled
                        ) {
                            Text(
                                text = "Download",
                                color = if (downloadEnabled) FvkColors.Accent else Color.Gray,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockProgressBar(
    isActive: Boolean,
    progress: Float?,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current

    val activeAlpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = tween(durationMillis = 250),
        label = "barActiveAlpha"
    )

    val animatedProgress by animateFloatAsState(
        targetValue = if (isActive && progress != null) progress.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "barProgress"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "preparingPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val blockAlpha = if (isActive && progress == null) {
        activeAlpha * pulseAlpha
    } else {
        activeAlpha
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(20.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }
        val trackHeight = 10.dp
        val trackShape = RoundedCornerShape(5.dp)
        val blockWidthDp = 10.dp
        val blockWidthPx = with(density) { blockWidthDp.toPx() }
        val travelPx = (totalWidthPx - blockWidthPx).coerceAtLeast(0f)
        val blockOffsetPx = travelPx * animatedProgress
        val fillWidthDp = with(density) { (blockOffsetPx + blockWidthPx / 2f).toDp() }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(trackShape)
                .background(Color.White.copy(alpha = 0.10f))
        )

        if (activeAlpha > 0f) {
            Box(
                modifier = Modifier
                    .width(fillWidthDp)
                    .height(trackHeight)
                    .clip(trackShape)
                    .background(FvkColors.Accent.copy(alpha = activeAlpha))
            )

            Box(
                modifier = Modifier
                    .offset { IntOffset(blockOffsetPx.roundToInt(), 0) }
                    .width(blockWidthDp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(FvkColors.TextPrimary.copy(alpha = blockAlpha))
            )
        }
    }
}