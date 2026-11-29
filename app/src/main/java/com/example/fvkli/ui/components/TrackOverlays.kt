package com.example.fvkli.ui.components

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Shortcut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.fvkli.models.Track
import com.example.fvkli.ui.components.common.CoverPicker
import com.example.fvkli.ui.components.common.DarkDialog
import com.example.fvkli.ui.components.common.FloatingMenuCard
import com.example.fvkli.ui.components.common.FloatingMenuDivider
import com.example.fvkli.ui.components.common.FloatingMenuRow
import com.example.fvkli.ui.theme.FvkColors
import com.example.fvkli.ui.theme.fvkOutlinedTextFieldColors
import kotlin.math.roundToInt

@Composable
fun TrackContextMenuOverlay(
    track: Track?,
    anchor: TrackAnchor,
    isGrid: Boolean,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Track) -> Unit = {},
    onAddOrMoveToPlaylist: (Track) -> Unit = {},
    onRemoveFromPlaylist: (Track) -> Unit = {},
    onShare: (Track) -> Unit = {},
    onEdit: (Track) -> Unit,
    onDelete: (Track) -> Unit
) {
    AnimatedVisibility(
        visible = track != null,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        track?.let { selectedTrack ->
            BackHandler(onBack = onDismiss)

            val density = LocalDensity.current
            val config = LocalConfiguration.current
            val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
            val screenHeightPx = with(density) { config.screenHeightDp.dp.toPx() }

            val inPlaylist = selectedTrack.playlistId != null
            val minTopPx = with(density) { 48.dp.toPx() }
            val bottomReservePx = with(density) {
                if (isGrid) 380.dp.toPx() else if (inPlaylist) 340.dp.toPx() else 290.dp.toPx()
            }
            val maxTopPx = (screenHeightPx - bottomReservePx).coerceAtLeast(minTopPx)
            val clampedY = anchor.y.coerceIn(minTopPx, maxTopPx).roundToInt()

            val cardWidthDp = if (anchor.widthPx > 0) {
                with(density) { anchor.widthPx.toDp() }
            } else {
                config.screenWidthDp.dp - 16.dp
            }
            val menuWidthDp = if (inPlaylist) 210.dp else 178.dp
            val menuWidthPx = with(density) { menuWidthDp.toPx() }
            val isLeftColumn = isGrid && (anchor.x + anchor.widthPx / 2f) < (screenWidthPx / 2f)
            val rawMenuOffsetX = if (isLeftColumn) {
                0
            } else {
                (anchor.widthPx - menuWidthPx).roundToInt()
            }
            val edgePadPx = with(density) { 12.dp.toPx() }
            val minOffsetX = (-anchor.x + edgePadPx).roundToInt()
            val maxOffsetX = (screenWidthPx - anchor.x - menuWidthPx - edgePadPx).roundToInt()
            val menuOffsetX = rawMenuOffsetX.coerceIn(minOffsetX, maxOffsetX.coerceAtLeast(minOffsetX))

            val liftScale by animateFloatAsState(
                targetValue = if (track != null) 1.03f else 1f,
                label = "cardLift"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(FvkColors.Scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            ) {
                Column(
                    modifier = Modifier
                        .offset { IntOffset(anchor.x.roundToInt(), clampedY) }
                        .width(cardWidthDp)
                ) {
                    Box(
                        modifier = Modifier.graphicsLayer {
                            scaleX = liftScale
                            scaleY = liftScale
                        }
                    ) {
                        TrackItem(
                            track = selectedTrack,
                            isCurrent = isCurrent,
                            isPlaying = isPlaying,
                            isGrid = isGrid,
                            isElevated = true,
                            onClick = onDismiss
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    FloatingMenuCard(
                        modifier = Modifier
                            .offset { IntOffset(menuOffsetX, 0) }
                            .width(menuWidthDp)
                    ) {
                        FloatingMenuRow("Select", Icons.Rounded.CheckCircleOutline) {
                            onDismiss()
                            onSelect(selectedTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow(
                            text = if (inPlaylist) "Move to playlist" else "Add to playlist",
                            icon = if (inPlaylist) Icons.Rounded.DriveFileMove else Icons.AutoMirrored.Rounded.PlaylistAdd
                        ) {
                            onDismiss()
                            onAddOrMoveToPlaylist(selectedTrack)
                        }
                        if (inPlaylist) {
                            FloatingMenuDivider()
                            FloatingMenuRow("Remove from playlist", Icons.Rounded.PlaylistRemove) {
                                onDismiss()
                                onRemoveFromPlaylist(selectedTrack)
                            }
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Share", Icons.AutoMirrored.Rounded.Shortcut) {
                            onDismiss()
                            onShare(selectedTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Edit", Icons.Filled.Edit) {
                            onDismiss()
                            onEdit(selectedTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Delete", Icons.Filled.Delete, FvkColors.Danger) {
                            onDismiss()
                            onDelete(selectedTrack)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteSelectedTracksDialog(
    count: Int,
    warningNote: String? = null,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    if (count > 0) {
        val label = if (count == 1) "1 selected track" else "$count selected tracks"
        DarkDialog(
            onDismissRequest = onDismiss,
            title = "Delete tracks?",
            confirmText = "Delete",
            confirmColor = FvkColors.Danger,
            onConfirm = onConfirmDelete
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Delete $label from your device?")
                if (!warningNote.isNullOrBlank()) {
                    Text(warningNote, color = FvkColors.DangerSoft, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun EditTrackDialog(
    track: Track?,
    onDismiss: () -> Unit,
    onSave: (track: Track, newArtist: String, newTitle: String, newCoverUri: Uri?, removeCover: Boolean) -> Unit
) {
    track?.let { selectedTrack ->
        var newArtist by remember(selectedTrack.id) { mutableStateOf(selectedTrack.artist) }
        var newTitle by remember(selectedTrack.id) { mutableStateOf(selectedTrack.title) }
        var pickedCoverUri by remember(selectedTrack.id) { mutableStateOf<Uri?>(null) }
        var removeCover by remember(selectedTrack.id) { mutableStateOf(false) }

        val imagePicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            if (uri != null) {
                pickedCoverUri = uri
                removeCover = false
            }
        }

        val hasCover = pickedCoverUri != null || (!removeCover && selectedTrack.coverFile?.exists() == true)
        val fieldColors = fvkOutlinedTextFieldColors()

        DarkDialog(
            onDismissRequest = onDismiss,
            title = "Edit track",
            confirmText = "Save",
            onConfirm = { onSave(selectedTrack, newArtist, newTitle, pickedCoverUri, removeCover) }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CoverPicker(
                    onPickClick = { imagePicker.launch("image/*") },
                    actionText = if (hasCover) "Remove cover" else null,
                    onActionClick = {
                        pickedCoverUri = null
                        removeCover = true
                    }
                ) {
                    when {
                        pickedCoverUri != null -> {
                            AsyncImage(
                                model = pickedCoverUri,
                                contentDescription = "Selected cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        !removeCover && selectedTrack.coverFile?.exists() == true -> {
                            AsyncImage(
                                model = selectedTrack.coverFile,
                                contentDescription = "Track cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = "Pick cover",
                                tint = FvkColors.TextMuted,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = newArtist,
                    onValueChange = { newArtist = it },
                    label = { Text("Author") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Name") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun DeleteTrackDialog(
    track: Track?,
    warningNote: String? = null,
    onDismiss: () -> Unit,
    onConfirmDelete: (Track) -> Unit
) {
    track?.let { selectedTrack ->
        DarkDialog(
            onDismissRequest = onDismiss,
            title = "Delete track?",
            confirmText = "Delete",
            confirmColor = FvkColors.Danger,
            onConfirm = { onConfirmDelete(selectedTrack) }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Delete \"${selectedTrack.title}\" from your device?")
                if (!warningNote.isNullOrBlank()) {
                    Text(warningNote, color = FvkColors.DangerSoft, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun AddSourceMenuOverlay(
    visible: Boolean,
    fabOffset: Offset,
    hasMiniPlayer: Boolean = false,
    onDismiss: () -> Unit,
    onFromLinkClick: () -> Unit,
    onFromDeviceClick: () -> Unit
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
        val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
        val gapPx = with(density) { 12.dp.toPx() }
        val menuBottomPadding = if (fabOffset.y > 0f) {
            with(density) { (screenHeightPx - fabOffset.y + gapPx).coerceAtLeast(0f).toDp() }
        } else {
            if (hasMiniPlayer) 180.dp else 104.dp
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(FvkColors.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            FloatingMenuCard(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = menuBottomPadding)
                    .width(108.dp)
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

enum class SortOption {
    DATE,
    NAME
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
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    val menuWidthDp = 135.dp
    val menuWidthPx = with(density) { menuWidthDp.roundToPx() }
    val edgePadPx = with(density) { 12.dp.roundToPx() }
    val circlePaddingPx = with(density) { 8.dp.roundToPx() }
    val menuTopPx = buttonOffset.y.roundToInt() + with(density) { 38.dp.roundToPx() }
    val menuX = (buttonOffset.x.roundToInt() - circlePaddingPx)
        .coerceIn(edgePadPx, (screenWidthPx - menuWidthPx - edgePadPx).coerceAtLeast(edgePadPx))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f * overlayAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(buttonOffset.x.roundToInt(), buttonOffset.y.roundToInt())
                }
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
                .width(menuWidthDp)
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
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = text,
            color = FvkColors.TextPrimary,
            fontSize = 15.sp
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