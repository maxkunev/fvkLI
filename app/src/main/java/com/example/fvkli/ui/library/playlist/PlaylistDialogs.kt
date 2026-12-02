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
    onSelect: (String?) -> Unit
) {
    if (playlists.isEmpty()) return

    var expanded by remember { mutableStateOf(false) }
    val selectedName = playlists.find { it.id == selectedPlaylistId }?.name ?: "No playlist"

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(FvkColors.SurfaceContainer)
                .border(1.dp, FvkColors.Divider, RoundedCornerShape(10.dp))
                .then(if (enabled) Modifier.clickable { expanded = true } else Modifier)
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
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = if (selectedPlaylistId != null) FvkColors.Accent else FvkColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text("Save to", color = FvkColors.TextMuted, fontSize = 11.sp)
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
                modifier = Modifier.size(20.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = FvkColors.SurfaceElevated
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        "No playlist",
                        color = if (selectedPlaylistId == null) FvkColors.Accent else FvkColors.TextPrimary
                    )
                },
                onClick = {
                    expanded = false
                    onSelect(null)
                }
            )
            playlists.forEach { playlist ->
                DropdownMenuItem(
                    text = {
                        Text(
                            playlist.name,
                            color = if (selectedPlaylistId == playlist.id) FvkColors.Accent else FvkColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(playlist.id)
                    }
                )
            }
        }
    }
}