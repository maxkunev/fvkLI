package com.example.fvkli.ui.library

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.fvkli.data.DownloadState
import com.example.fvkli.service.DownloadService
import com.example.fvkli.ui.components.AddLinkDialog
import com.example.fvkli.ui.library.playlist.CreateOrEditPlaylistDialog
import com.example.fvkli.ui.library.playlist.DeletePlaylistsDialog
import com.example.fvkli.ui.components.DeleteSelectedTracksDialog
import com.example.fvkli.ui.components.DeleteTrackDialog
import com.example.fvkli.ui.library.playlist.DisbandPlaylistDialog
import com.example.fvkli.ui.components.EditTrackDialog
import com.example.fvkli.ui.library.playlist.PlaylistPickerDialog
import com.example.fvkli.ui.components.common.DarkDialog

@Composable
fun LibraryDialogsHost(
    uiState: LibraryUiState,
    downloadState: DownloadState,
    viewModel: LibraryViewModel
) {
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    when (val dialog = uiState.activeDialog) {
        null -> Unit

        LibraryDialog.AddLink -> {
            AddLinkDialog(
                url = if (downloadState.isLoading && uiState.addLinkUrl.isBlank()) {
                    downloadState.activeUrl
                } else {
                    uiState.addLinkUrl
                },
                onUrlChange = viewModel::onAddLinkUrlChange,
                statusText = downloadState.statusText,
                playlists = uiState.playlists,
                selectedPlaylistId = uiState.downloadTargetPlaylistId,
                onSelectPlaylistId = viewModel::onDownloadTargetPlaylistChange,
                isLoading = downloadState.isLoading,
                progress = downloadState.progress,
                onDismiss = viewModel::dismissDialog,
                onMinimize = viewModel::minimizeAddLinkDialog,
                onCancelClick = { DownloadService.cancel(context) },
                onDownloadClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    DownloadService.start(
                        context = context,
                        url = uiState.addLinkUrl,
                        targetPlaylistId = uiState.downloadTargetPlaylistId
                    )
                }
            )
        }

        is LibraryDialog.PlaylistPicker -> {
            val sourcePlaylistId = remember(dialog.trackIds, uiState.tracks) {
                val ids = uiState.tracks
                    .filter { it.id in dialog.trackIds }
                    .map { it.playlistId }
                    .distinct()
                if (ids.size == 1) ids.first() else null
            }

            PlaylistPickerDialog(
                visible = true,
                title = if (sourcePlaylistId != null) "Move to playlist" else "Add to playlist",
                playlists = uiState.playlists,
                tracksByPlaylist = uiState.tracksByPlaylist,
                excludePlaylistId = sourcePlaylistId,
                onDismiss = viewModel::dismissDialog,
                onSelectPlaylist = { target ->
                    viewModel.assignTracksToExistingPlaylist(dialog.trackIds, target)
                },
                onCreateNewClick = {
                    viewModel.openCreatePlaylistDialog(dialog.trackIds)
                }
            )
        }

        is LibraryDialog.CreatePlaylist -> {
            CreateOrEditPlaylistDialog(
                visible = true,
                existingPlaylists = uiState.playlists,
                initialTracks = uiState.tracks.filter { it.id in dialog.trackIds },
                onDismiss = viewModel::dismissDialog,
                onConfirm = { name, coverUri, removeCover, _ ->
                    viewModel.createPlaylistWithTracks(
                        trackIds = dialog.trackIds,
                        name = name,
                        coverUri = coverUri,
                        removeCover = removeCover
                    )
                }
            )
        }

        is LibraryDialog.ConfirmEmptyMove -> {
            val destName = dialog.targetPlaylist?.name ?: dialog.newPlaylistName.orEmpty()
            val trackLabel = if (dialog.trackIds.size == 1) "the last track" else "all tracks"

            DarkDialog(
                onDismissRequest = viewModel::dismissDialog,
                title = "Remove empty playlist?",
                confirmText = "Move",
                onConfirm = { viewModel.confirmEmptyMove(dialog) }
            ) {
                Text(
                    "Moving $trackLabel to \"$destName\" will leave \"${dialog.sourcePlaylistName}\" empty and remove it. Continue?"
                )
            }
        }

        is LibraryDialog.EditPlaylist -> {
            CreateOrEditPlaylistDialog(
                visible = true,
                existingPlaylists = uiState.playlists,
                initialPlaylist = dialog.playlist,
                initialTracks = uiState.tracksByPlaylist[dialog.playlist.id].orEmpty(),
                onDismiss = viewModel::dismissDialog,
                onConfirm = { newName, newCoverUri, removeCover, restoreAutoCover ->
                    viewModel.savePlaylistEdits(
                        target = dialog.playlist,
                        newName = newName,
                        newCoverUri = newCoverUri,
                        removeCover = removeCover,
                        restoreAutoCover = restoreAutoCover
                    )
                }
            )
        }

        is LibraryDialog.DisbandPlaylist -> {
            DisbandPlaylistDialog(
                playlist = dialog.playlist,
                trackCount = uiState.tracksByPlaylist[dialog.playlist.id]?.size ?: 0,
                onDismiss = viewModel::dismissDialog,
                onConfirm = viewModel::confirmDisbandPlaylist
            )
        }

        is LibraryDialog.DeletePlaylists -> {
            DeletePlaylistsDialog(
                playlists = dialog.playlists,
                totalTrackCount = dialog.playlists.sumOf { uiState.tracksByPlaylist[it.id]?.size ?: 0 },
                onDismiss = viewModel::dismissDialog,
                onConfirm = { viewModel.confirmDeletePlaylists(dialog.playlists) }
            )
        }

        is LibraryDialog.RemoveLastTrackFromPlaylist -> {
            val plName = uiState.playlists.find { it.id == dialog.track.playlistId }?.name
                ?: "this playlist"

            DarkDialog(
                onDismissRequest = viewModel::dismissDialog,
                title = "Remove last track?",
                confirmText = "Remove",
                onConfirm = { viewModel.confirmRemoveLastTrackFromPlaylist(dialog.track) }
            ) {
                Text(
                    "This is the last track in \"$plName\". Removing it will return the track to the main list and remove the empty playlist."
                )
            }
        }

        is LibraryDialog.EditTrack -> {
            EditTrackDialog(
                track = dialog.track,
                onDismiss = viewModel::dismissDialog,
                onSave = viewModel::saveTrackEdits
            )
        }

        is LibraryDialog.DeleteTrack -> {
            val warningNote = dialog.track.playlistId?.let { pId ->
                if (uiState.tracks.count { it.playlistId == pId && it.id != dialog.track.id } == 0) {
                    val plName = uiState.playlists.find { it.id == pId }?.name ?: "this playlist"
                    "This is the last track in \"$plName\". The playlist will also be removed."
                } else null
            }

            DeleteTrackDialog(
                track = dialog.track,
                warningNote = warningNote,
                onDismiss = viewModel::dismissDialog,
                onConfirmDelete = viewModel::confirmDeleteTrack
            )
        }

        LibraryDialog.DeleteSelectedTracks -> {
            val activePlaylist = uiState.activePlaylist
            val batchWarning = if (
                activePlaylist != null &&
                uiState.sortedTracks.isNotEmpty() &&
                uiState.sortedTracks.none { it.id !in uiState.selectedTrackIds }
            ) {
                "All tracks in \"${activePlaylist.name}\" will be deleted, so the playlist will also be removed."
            } else null

            DeleteSelectedTracksDialog(
                count = uiState.selectedTrackIds.size,
                warningNote = batchWarning,
                onDismiss = viewModel::dismissDialog,
                onConfirmDelete = viewModel::confirmDeleteSelectedTracks
            )
        }
    }
}