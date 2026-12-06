package com.example.fvkli.ui.library.playlist

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.fvkli.data.PlaylistStorage
import com.example.fvkli.models.Playlist
import com.example.fvkli.models.Track
import com.example.fvkli.ui.components.common.CoverPicker
import com.example.fvkli.ui.components.common.DarkDialog
import com.example.fvkli.ui.theme.FvkColors
import com.example.fvkli.ui.theme.fvkOutlinedTextFieldColors
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.fvkli.ui.components.common.FloatingMenuCard
import com.example.fvkli.ui.components.common.FloatingMenuDivider


@Composable
fun PlaylistPickerDialog(
    visible: Boolean,
    title: String,
    playlists: List<Playlist>,
    tracksByPlaylist: Map<String, List<Track>>,
    excludePlaylistId: String? = null,
    onDismiss: () -> Unit,
    onSelectPlaylist: (Playlist) -> Unit,
    onCreateNewClick: () -> Unit
) {
    if (!visible) return

    val available = remember(playlists, excludePlaylistId) {
        playlists.filter { it.id != excludePlaylistId }
    }

    DarkDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmText = "Cancel",
        confirmColor = FvkColors.TextSecondary,
        dismissText = null,
        onConfirm = onDismiss
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(FvkColors.Accent.copy(alpha = 0.14f))
                    .clickable(onClick = onCreateNewClick)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(FvkColors.Accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = "New playlist",
                    color = FvkColors.Accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (available.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(available, key = { it.id }) { playlist ->
                        val pTracks = tracksByPlaylist[playlist.id].orEmpty()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectPlaylist(playlist) }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PlaylistCover(
                                playlist = playlist,
                                playlistTracks = pTracks,
                                cornerRadiusDp = 8,
                                showCountBadge = false,
                                modifier = Modifier.size(42.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    color = FvkColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${pTracks.size} ${if (pTracks.size == 1) "track" else "tracks"}",
                                    color = FvkColors.TextMuted,
                                    fontSize = 12.sp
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
fun CreateOrEditPlaylistDialog(
    visible: Boolean,
    existingPlaylists: List<Playlist>,
    initialPlaylist: Playlist? = null,
    initialTracks: List<Track> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (name: String, coverUri: Uri?, removeCover: Boolean, restoreAutoCover: Boolean) -> Unit
) {
    if (!visible) return

    var name by remember(initialPlaylist?.id) { mutableStateOf(initialPlaylist?.name.orEmpty()) }
    val hasTrackCovers = remember(initialTracks) {
        initialTracks.any { it.coverFile?.exists() == true }
    }
    val hasExistingCustomCover = remember(initialPlaylist?.coverFile) {
        initialPlaylist?.coverFile?.exists() == true
    }
    var pickedCoverUri by remember(initialPlaylist?.id) { mutableStateOf<Uri?>(null) }
    var coverRemoved by remember(initialPlaylist?.id) {
        mutableStateOf(initialPlaylist?.hideAutoCover == true)
    }
    var clearedExistingCustom by remember(initialPlaylist?.id) { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            pickedCoverUri = uri
            coverRemoved = false
            clearedExistingCustom = false
        }
    }

    val trimmed = name.trim()
    val nameTaken = PlaylistStorage.isNameTaken(
        playlists = existingPlaylists,
        name = trimmed,
        excludeId = initialPlaylist?.id
    )
    val canConfirm = trimmed.isNotEmpty() && !nameTaken

    val showingCustom = pickedCoverUri != null ||
            (!coverRemoved && !clearedExistingCustom && hasExistingCustomCover)
    val showingAuto = !showingCustom && !coverRemoved && hasTrackCovers
    val hasVisibleCover = showingCustom || showingAuto

    DarkDialog(
        onDismissRequest = onDismiss,
        title = if (initialPlaylist == null) "New playlist" else "Edit playlist",
        confirmText = if (initialPlaylist == null) "Create" else "Save",
        confirmEnabled = canConfirm,
        onConfirm = {
            onConfirm(trimmed, pickedCoverUri, coverRemoved, !coverRemoved && clearedExistingCustom)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoverPicker(
                onPickClick = { imagePicker.launch("image/*") },
                actionText = when {
                    hasVisibleCover -> "Remove cover"
                    hasTrackCovers -> "Use auto cover"
                    else -> null
                },
                onActionClick = {
                    pickedCoverUri = null
                    coverRemoved = hasVisibleCover
                    clearedExistingCustom = true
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
                    showingCustom && initialPlaylist?.coverFile != null -> {
                        AsyncImage(
                            model = initialPlaylist.coverFile,
                            contentDescription = "Playlist cover",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    showingAuto -> {
                        PlaylistCover(
                            playlist = (initialPlaylist ?: Playlist("", "")).copy(
                                coverFile = null,
                                hideAutoCover = false
                            ),
                            playlistTracks = initialTracks,
                            showCountBadge = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = "Pick cover",
                            tint = FvkColors.TextMuted,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist name") },
                singleLine = true,
                isError = nameTaken,
                colors = fvkOutlinedTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            if (nameTaken) {
                Text(
                    text = "A playlist with this name already exists",
                    color = FvkColors.Danger,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun DisbandPlaylistDialog(
    playlist: Playlist?,
    trackCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (Playlist) -> Unit
) {
    playlist?.let { target ->
        val trackWord = if (trackCount == 1) "track" else "tracks"
        DarkDialog(
            onDismissRequest = onDismiss,
            title = "Disband playlist?",
            confirmText = "Disband",
            onConfirm = { onConfirm(target) }
        ) {
            Text(
                "Remove playlist \"${target.name}\" and return $trackCount $trackWord back to the main list? Audio files will not be deleted."
            )
        }
    }
}

@Composable
fun DeletePlaylistsDialog(
    playlists: List<Playlist>,
    totalTrackCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    if (playlists.isEmpty()) return
    val trackWord = if (totalTrackCount == 1) "audio file" else "audio files"
    val message = if (playlists.size == 1) {
        "Delete playlist \"${playlists.first().name}\" and permanently delete $totalTrackCount $trackWord from your device?"
    } else {
        "Delete ${playlists.size} selected playlists and permanently delete $totalTrackCount $trackWord from your device?"
    }

    DarkDialog(
        onDismissRequest = onDismiss,
        title = if (playlists.size == 1) "Delete playlist?" else "Delete playlists?",
        confirmText = "Delete all",
        confirmColor = FvkColors.Danger,
        onConfirm = onConfirm
    ) {
        Text(message)
    }
}

@Composable
fun PlaylistDestinationSelector(
    playlists: List<Playlist>,
    selectedPlaylistId: String?,
    enabled: Boolean = true,
    allowCreateNew: Boolean = false,
    isCreatingNew: Boolean = false,
    newPlaylistName: String = "",
    label: String = "Save to",
    noPlaylistLabel: String = "No playlist",
    onSelect: (String?) -> Unit,
    onSelectCreateNew: () -> Unit = {},
    onNewPlaylistNameChange: (String) -> Unit = {}
) {
    if (!allowCreateNew && playlists.isEmpty()) return

    val density = LocalDensity.current
    var expanded by remember { mutableStateOf(false) }
    var anchorWidthPx by remember { mutableIntStateOf(0) }

    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "destinationArrowRotation"
    )
    val positionProvider = remember(density) {
        DropdownAnchorPositionProvider(
            gapPx = with(density) { 6.dp.roundToPx() },
            marginPx = with(density) { 12.dp.roundToPx() }
        )
    }

    val selectedName = when {
        allowCreateNew && isCreatingNew -> newPlaylistName.trim().ifEmpty { "New playlist" }
        selectedPlaylistId != null -> playlists.find { it.id == selectedPlaylistId }?.name ?: noPlaylistLabel
        else -> noPlaylistLabel
    }
    val hasDestination = selectedPlaylistId != null || (allowCreateNew && isCreatingNew)
    val matchesExisting = allowCreateNew && isCreatingNew &&
            newPlaylistName.isNotBlank() &&
            PlaylistStorage.isNameTaken(playlists, newPlaylistName.trim())

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { anchorWidthPx = it.width }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(FvkColors.SurfaceContainer)
                    .border(
                        width = 1.dp,
                        color = if (expanded) FvkColors.Accent.copy(alpha = 0.55f) else FvkColors.Divider,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .then(if (enabled) Modifier.clickable { expanded = !expanded } else Modifier)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (allowCreateNew && isCreatingNew) {
                            Icons.Rounded.Add
                        } else {
                            Icons.Rounded.FolderOpen
                        },
                        contentDescription = null,
                        tint = if (hasDestination) FvkColors.Accent else FvkColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(label, color = FvkColors.TextMuted, fontSize = 11.sp)
                        Text(
                            text = selectedName,
                            color = FvkColors.TextPrimary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = FvkColors.TextMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(arrowRotation)
                )
            }

            if (expanded) {
                val menuWidthDp = with(density) { anchorWidthPx.toDp() }.coerceAtLeast(180.dp)
                Popup(
                    popupPositionProvider = positionProvider,
                    onDismissRequest = { expanded = false },
                    properties = PopupProperties(focusable = true)
                ) {
                    FloatingMenuCard(modifier = Modifier.width(menuWidthDp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            DestinationMenuRow(
                                text = noPlaylistLabel,
                                icon = Icons.Rounded.MusicNote,
                                selected = !hasDestination,
                                onClick = {
                                    expanded = false
                                    onSelect(null)
                                }
                            )

                            if (allowCreateNew) {
                                FloatingMenuDivider()
                                DestinationMenuRow(
                                    text = "New playlist",
                                    icon = Icons.Rounded.Add,
                                    selected = isCreatingNew,
                                    isAction = true,
                                    onClick = {
                                        expanded = false
                                        onSelectCreateNew()
                                    }
                                )
                            }

                            playlists.forEach { playlist ->
                                FloatingMenuDivider()
                                DestinationMenuRow(
                                    text = playlist.name,
                                    icon = Icons.Rounded.QueueMusic,
                                    selected = !isCreatingNew && selectedPlaylistId == playlist.id,
                                    onClick = {
                                        expanded = false
                                        onSelect(playlist.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (allowCreateNew && isCreatingNew) {
            OutlinedTextField(
                value = newPlaylistName,
                onValueChange = onNewPlaylistNameChange,
                placeholder = {
                    Text(
                        text = "New playlist name",
                        color = FvkColors.TextHint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingIcon = if (newPlaylistName.isNotEmpty()) {
                    {
                        IconButton(onClick = { onNewPlaylistNameChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear",
                                tint = FvkColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = fvkOutlinedTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            if (matchesExisting) {
                Text(
                    text = "Matches an existing playlist — tracks will be added to it",
                    color = FvkColors.TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun DestinationMenuRow(
    text: String,
    icon: ImageVector,
    selected: Boolean,
    isAction: Boolean = false,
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
        if (isAction) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (selected) FvkColors.Accent.copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.12f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) FvkColors.Accent else FvkColors.TextPrimary,
                    modifier = Modifier.size(15.dp)
                )
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) FvkColors.Accent else FvkColors.TextPrimary.copy(alpha = 0.85f),
                modifier = Modifier.size(19.dp)
            )
        }

        Text(
            text = text,
            color = if (selected) FvkColors.Accent else FvkColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = if (selected || isAction) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = FvkColors.Accent,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

private class DropdownAnchorPositionProvider(
    private val gapPx: Int,
    private val marginPx: Int
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val x = anchorBounds.left.coerceIn(
            marginPx,
            (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        )
        val spaceBelow = windowSize.height - anchorBounds.bottom - gapPx - marginPx
        val spaceAbove = anchorBounds.top - gapPx - marginPx
        val y = if (popupContentSize.height <= spaceBelow || spaceBelow >= spaceAbove) {
            (anchorBounds.bottom + gapPx).coerceAtMost(
                (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
            )
        } else {
            (anchorBounds.top - gapPx - popupContentSize.height).coerceAtLeast(marginPx)
        }
        return IntOffset(x, y)
    }
}