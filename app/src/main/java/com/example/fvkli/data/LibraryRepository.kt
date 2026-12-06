package com.example.fvkli.data

import android.content.Context
import android.net.Uri
import com.example.fvkli.core.util.FileUtils
import com.example.fvkli.models.Playlist
import com.example.fvkli.models.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.fvkli.models.TrackAudioEffects

data class LibrarySnapshot(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList()
)

object LibraryRepository {

    suspend fun loadLibrary(context: Context): LibrarySnapshot = withContext(Dispatchers.IO) {
        loadLibrarySync(context)
    }

    private fun loadLibrarySync(context: Context): LibrarySnapshot {
        val freshTracks = TrackStorage.loadTracksSync(context)
        val nonEmptyIds = freshTracks.mapNotNull { it.playlistId }.toSet()
        val freshPlaylists = PlaylistStorage.pruneEmptyPlaylistsSync(
            context = context,
            playlists = PlaylistStorage.loadPlaylistsSync(context),
            nonEmptyPlaylistIds = nonEmptyIds
        )
        val validPlaylistIds = freshPlaylists.map { it.id }.toSet()
        val orphanIds = freshTracks
            .filter { it.playlistId != null && it.playlistId !in validPlaylistIds }
            .map { it.id }

        val healedTracks = if (orphanIds.isNotEmpty()) {
            TrackStorage.assignTracksToPlaylistSync(context, orphanIds, null)
            val orphanSet = orphanIds.toSet()
            freshTracks.map { if (it.id in orphanSet) it.copy(playlistId = null) else it }
        } else {
            freshTracks
        }

        DownloadQueueManager.detachMissingPlaylistsSync(context, validPlaylistIds)
        return LibrarySnapshot(tracks = healedTracks, playlists = freshPlaylists)
    }

    suspend fun updateTrackMeta(
        context: Context,
        id: String,
        newArtist: String,
        newTitle: String,
        newCoverUri: Uri? = null,
        removeCover: Boolean = false,
        trimStartMs: Long = 0L,
        trimEndMs: Long? = null
    ): LibrarySnapshot = withContext(Dispatchers.IO) {
        TrackStorage.updateTrackMeta(
            context = context,
            id = id,
            newArtist = newArtist,
            newTitle = newTitle,
            newCoverUri = newCoverUri,
            removeCover = removeCover,
            trimStartMs = trimStartMs,
            trimEndMs = trimEndMs
        )
        loadLibrarySync(context)
    }

    suspend fun updateTrackAudioEffects(
        context: Context,
        id: String,
        effects: TrackAudioEffects
    ) = withContext(Dispatchers.IO) {
        TrackStorage.updateTrackAudioEffectsSync(context, id, effects)
    }
    suspend fun assignTracksToPlaylist(
        context: Context,
        trackIds: Collection<String>,
        playlistId: String?
    ): LibrarySnapshot = withContext(Dispatchers.IO) {
        TrackStorage.assignTracksToPlaylistSync(context, trackIds, playlistId)
        loadLibrarySync(context)
    }

    suspend fun createPlaylistAndAssignTracks(
        context: Context,
        existingPlaylists: List<Playlist>,
        name: String,
        coverUri: Uri? = null,
        hideAutoCover: Boolean = false,
        trackIds: Collection<String>
    ): Pair<Playlist, LibrarySnapshot> = withContext(Dispatchers.IO) {
        val (created, _) = PlaylistStorage.createPlaylistSync(
            context = context,
            existing = existingPlaylists,
            name = name,
            coverUri = coverUri,
            hideAutoCover = hideAutoCover
        )
        TrackStorage.assignTracksToPlaylistSync(context, trackIds, created.id)
        created to loadLibrarySync(context)
    }

    suspend fun updatePlaylist(
        context: Context,
        existingPlaylists: List<Playlist>,
        playlistId: String,
        newName: String,
        newCoverUri: Uri? = null,
        removeCover: Boolean = false,
        restoreAutoCover: Boolean = false
    ): List<Playlist> = PlaylistStorage.updatePlaylist(
        context = context,
        existing = existingPlaylists,
        playlistId = playlistId,
        newName = newName,
        newCoverUri = newCoverUri,
        removeCover = removeCover,
        restoreAutoCover = restoreAutoCover
    )

    suspend fun reorderPlaylists(context: Context, reordered: List<Playlist>) {
        PlaylistStorage.savePlaylists(context, reordered)
    }

    suspend fun disbandPlaylist(
        context: Context,
        existingPlaylists: List<Playlist>,
        playlistId: String
    ): LibrarySnapshot = withContext(Dispatchers.IO) {
        TrackStorage.disbandPlaylistTracks(context, playlistId)
        PlaylistStorage.removePlaylistEntriesSync(context, existingPlaylists, setOf(playlistId))
        loadLibrarySync(context)
    }

    suspend fun deleteTracks(
        context: Context,
        tracksToDelete: List<Track>
    ): LibrarySnapshot = withContext(Dispatchers.IO) {
        tracksToDelete.forEach { TrackStorage.deleteTrack(context, it) }
        loadLibrarySync(context)
    }

    suspend fun deletePlaylistsWithTracks(
        context: Context,
        existingPlaylists: List<Playlist>,
        playlistIds: Set<String>,
        tracksInPlaylists: List<Track>
    ): LibrarySnapshot = withContext(Dispatchers.IO) {
        tracksInPlaylists.forEach { TrackStorage.deleteTrack(context, it) }
        PlaylistStorage.removePlaylistEntriesSync(context, existingPlaylists, playlistIds)
        loadLibrarySync(context)
    }

    suspend fun calculateLibraryBytes(tracks: List<Track>): Long = withContext(Dispatchers.IO) {
        tracks.sumOf { track ->
            val audioSize = if (track.file.exists()) track.file.length() else 0L
            val coverSize = if (track.coverFile?.exists() == true) track.coverFile.length() else 0L
            audioSize + coverSize
        }
    }

    suspend fun calculateCacheBytes(context: Context): Long = withContext(Dispatchers.IO) {
        FileUtils.calculateDirSize(context.cacheDir)
    }

    suspend fun clearCache(context: Context): Long = withContext(Dispatchers.IO) {
        FileUtils.clearDir(context.cacheDir)
        FileUtils.calculateDirSize(context.cacheDir)
    }
}