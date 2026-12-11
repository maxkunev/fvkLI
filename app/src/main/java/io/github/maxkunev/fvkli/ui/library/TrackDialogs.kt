package io.github.maxkunev.fvkli.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.ui.components.common.CoverPicker
import io.github.maxkunev.fvkli.ui.components.common.DarkDialog
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import io.github.maxkunev.fvkli.ui.theme.fvkOutlinedTextFieldColors
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableLongStateOf
import io.github.maxkunev.fvkli.ui.components.TrackTrimSection

@Composable
fun EditTrackDialog(
    track: Track?,
    onDismiss: () -> Unit,
    onSave: (track: Track, artist: String, title: String, coverUri: Uri?, removeCover: Boolean, trimStartMs: Long, trimEndMs: Long?) -> Unit
) {
    track?.let { selectedTrack ->
        var newArtist by remember(selectedTrack.id) { mutableStateOf(selectedTrack.artist) }
        var newTitle by remember(selectedTrack.id) { mutableStateOf(selectedTrack.title) }
        var pickedCoverUri by remember(selectedTrack.id) { mutableStateOf<Uri?>(null) }
        var removeCover by remember(selectedTrack.id) { mutableStateOf(false) }

        var trimStartMs by remember(selectedTrack.id) { mutableLongStateOf(selectedTrack.trimStartMs) }
        var trimEndMs by remember(selectedTrack.id) { mutableStateOf(selectedTrack.trimEndMs) }

        val existingCoverExists = remember(selectedTrack.coverFile) {
            selectedTrack.coverFile?.exists() == true
        }

        val imagePicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            if (uri != null) {
                pickedCoverUri = uri
                removeCover = false
            }
        }

        val hasCover = pickedCoverUri != null || (!removeCover && existingCoverExists)
        val fieldColors = fvkOutlinedTextFieldColors()

        DarkDialog(
            onDismissRequest = onDismiss,
            title = "Edit track",
            confirmText = "Save",
            onConfirm = { onSave(selectedTrack, newArtist, newTitle, pickedCoverUri, removeCover, trimStartMs, trimEndMs) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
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
                        !removeCover && existingCoverExists -> {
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
                Spacer(modifier = Modifier.height(12.dp))

                TrackTrimSection(
                    track = selectedTrack,
                    trimStartMs = trimStartMs,
                    trimEndMs = trimEndMs,
                    onTrimChange = { start, end ->
                        trimStartMs = start
                        trimEndMs = end
                    }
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