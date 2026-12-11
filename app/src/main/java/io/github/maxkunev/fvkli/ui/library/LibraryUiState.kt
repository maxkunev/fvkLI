package io.github.maxkunev.fvkli.ui.library

import android.net.Uri
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.SortOption
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.ui.components.TrackAnchor
import io.github.maxkunev.fvkli.ui.library.playlist.PlaylistAnchor
import io.github.maxkunev.fvkli.ui.library.playlist.PlaylistShelfAnchor
import io.github.maxkunev.fvkli.models.TrackSwipeAction

sealed interface LibraryDialog {
    data object AddLink : LibraryDialog
    data class EditTrack(val track: Track) : LibraryDialog
    data class DeleteTrack(val track: Track) : LibraryDialog
    data object DeleteSelectedTracks : LibraryDialog
    data class PlaylistPicker(val trackIds: List<String>) : LibraryDialog
    data class CreatePlaylist(val trackIds: List<String>) : LibraryDialog
    data class EditPlaylist(val playlist: Playlist) : LibraryDialog
    data class DisbandPlaylist(val playlist: Playlist) : LibraryDialog
    data class DeletePlaylists(val playlists: List<Playlist>) : LibraryDialog
    data class RemoveLastTrackFromPlaylist(val track: Track) : LibraryDialog
    data class ConfirmEmptyMove(
        val trackIds: List<String>,
        val sourcePlaylistName: String,
        val targetPlaylist: Playlist? = null,
        val newPlaylistName: String? = null,
        val newPlaylistCoverUri: Uri? = null,
        val newPlaylistHideAutoCover: Boolean = false
    ) : LibraryDialog
}

sealed interface LibraryEvent {
    data class ShowToast(val message: String) : LibraryEvent
    data class ShareTracks(val tracks: List<Track>) : LibraryEvent
}

sealed interface PlaybackScope {
    data object LooseTracks : PlaybackScope
    data object AllTracks : PlaybackScope
    data class Playlist(val playlistId: String) : PlaybackScope
}
data class LibraryUiState(
    val tracks: List<Track> = emptyList(),
    val tracksById: Map<String, Track> = emptyMap(),

    val playlists: List<Playlist> = emptyList(),
    val tracksByPlaylist: Map<String, List<Track>> = emptyMap(),
    val sortedTracks: List<Track> = emptyList(),

    val activePlaylistId: String? = null,
    val showAllTracks: Boolean = false,
    val playbackScope: PlaybackScope = PlaybackScope.LooseTracks,
    val selectedTrackIds: Set<String> = emptySet(),
    val selectedPlaylistIds: Set<String> = emptySet(),

    val isGridView: Boolean = false,
    val sortOption: SortOption = SortOption.DATE,
    val sortAscending: Boolean = false,
    val trackSwipeAction: TrackSwipeAction = TrackSwipeAction.NONE,
    val verticalCoverSwipe: Boolean = false,
    val isRightHandedLayout: Boolean = true,
    val smartNormalization: Boolean = false,

    val beatGlowEnabled: Boolean = true,
    val coverVisualizerEnabled: Boolean = true,

    val showSettingsScreen: Boolean = false,
    val showDownloadsScreen: Boolean = false,
    val showQueueScreen: Boolean = false,
    val showSearchScreen: Boolean = false,
    val showPlayerScreen: Boolean = false,
    val showExpandedPlaylists: Boolean = false,
    val expandedPlaylistsAnchor: PlaylistShelfAnchor = PlaylistShelfAnchor(),

    val showAddMenu: Boolean = false,
    val showSortMenu: Boolean = false,

    val contextMenuTrack: Track? = null,
    val contextMenuAnchor: TrackAnchor = TrackAnchor(),
    val contextMenuPlaylist: Playlist? = null,
    val playlistMenuAnchor: PlaylistAnchor = PlaylistAnchor(),

    val activeDialog: LibraryDialog? = null,
    val addLinkUrl: String = "",
    val downloadTargetPlaylistId: String? = null,
    val isCreatingDownloadPlaylist: Boolean = false,
    val newDownloadPlaylistName: String = "",

    val highlightedTrackId: String? = null,
    val scrollToTrackRequest: Pair<String, Long>? = null,
) {
    val activePlaylist: Playlist?
        get() = playlists.find { it.id == activePlaylistId }

    fun resolvePlayingPlaylistId(currentTrack: Track?): String? {
        if (currentTrack == null) return null
        return (playbackScope as? PlaybackScope.Playlist)
            ?.playlistId
            ?.takeIf { it == currentTrack.playlistId }
    }
    val isTrackSelectionMode: Boolean
        get() = selectedTrackIds.isNotEmpty()

    val currentViewScope: PlaybackScope
        get() = when {
            activePlaylistId != null -> PlaybackScope.Playlist(activePlaylistId)
            showAllTracks -> PlaybackScope.AllTracks
            else -> PlaybackScope.LooseTracks
        }

    fun isTrackCurrentInCurrentView(trackId: String?, playingTrackId: String?): Boolean {
        return trackId != null &&
                playingTrackId == trackId &&
                currentViewScope == playbackScope
    }

    val isPlaylistSelectionMode: Boolean
        get() = selectedPlaylistIds.isNotEmpty()

    val isSelectionMode: Boolean
        get() = isTrackSelectionMode || isPlaylistSelectionMode

    val isOverlayOpen: Boolean
        get() = contextMenuTrack != null ||
                contextMenuPlaylist != null ||
                showExpandedPlaylists ||
                activeDialog != null
}