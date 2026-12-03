package com.example.fvkli.data

import android.content.Context
import android.net.Uri
import com.example.fvkli.core.util.FileUtils
import com.example.fvkli.models.Playlist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

object PlaylistStorage {

    private const val PLAYLISTS_FILE = "playlists.json"
    private const val COVERS_DIR = "playlist_covers"

    private fun playlistsFile(context: Context): File =
        File(context.filesDir, PLAYLISTS_FILE)

    private fun coversDir(context: Context): File =
        File(context.filesDir, COVERS_DIR).apply {
            if (!exists()) mkdirs()
        }

    suspend fun loadPlaylists(context: Context): List<Playlist> = withContext(Dispatchers.IO) {
        loadPlaylistsSync(context)
    }

    fun loadPlaylistsSync(context: Context): List<Playlist> {
        val file = playlistsFile(context)
        if (!file.exists()) return emptyList()

        return runCatching {
            val content = file.readText()
            if (content.isBlank()) return emptyList()

            val array = JSONArray(content)
            val dir = coversDir(context)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val hideAutoCover = obj.optBoolean("hideAutoCover", false)
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val coverName = obj.optString("coverFileName").takeIf { it.isNotBlank() }
                    val coverFile = coverName?.let { File(dir, it) }?.takeIf { it.exists() }
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())

                    add(
                        Playlist(
                            id = id,
                            name = name,
                            coverFile = coverFile,
                            createdAt = createdAt,
                            hideAutoCover = hideAutoCover
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun savePlaylists(context: Context, playlists: List<Playlist>) = withContext(Dispatchers.IO) {
        savePlaylistsSync(context, playlists)
    }

    fun savePlaylistsSync(context: Context, playlists: List<Playlist>) {
        val array = JSONArray()
        playlists.forEach { playlist ->
            val obj = JSONObject().apply {
                if (playlist.hideAutoCover) put("hideAutoCover", true)
                put("id", playlist.id)
                put("name", playlist.name)
                put("createdAt", playlist.createdAt)
                playlist.coverFile?.takeIf { it.exists() }?.let {
                    put("coverFileName", it.name)
                }
            }
            array.put(obj)
        }

        runCatching {
            FileUtils.atomicWriteText(playlistsFile(context), array.toString(2))
        }
    }

    fun isNameTaken(
        playlists: List<Playlist>,
        name: String,
        excludeId: String? = null
    ): Boolean {
        val normalized = name.trim()
        if (normalized.isEmpty()) return false
        return playlists.any {
            it.id != excludeId && it.name.trim().equals(normalized, ignoreCase = true)
        }
    }

    suspend fun createPlaylist(
        context: Context,
        existing: List<Playlist>,
        name: String,
        coverUri: Uri? = null,
        hideAutoCover: Boolean = false
    ): Pair<Playlist, List<Playlist>> = withContext(Dispatchers.IO) {
        createPlaylistSync(context, existing, name, coverUri, hideAutoCover)
    }

    fun createPlaylistSync(
        context: Context,
        existing: List<Playlist>,
        name: String,
        coverUri: Uri? = null,
        hideAutoCover: Boolean = false
    ): Pair<Playlist, List<Playlist>> {
        val id = UUID.randomUUID().toString()
        val coverFile = coverUri?.let { saveCover(context, id, it) }
        val playlist = Playlist(
            id = id,
            name = name.trim(),
            coverFile = coverFile,
            createdAt = System.currentTimeMillis(),
            hideAutoCover = hideAutoCover && coverFile == null
        )
        val updated = existing + playlist
        savePlaylistsSync(context, updated)
        return playlist to updated
    }

    suspend fun updatePlaylist(
        context: Context,
        existing: List<Playlist>,
        playlistId: String,
        newName: String,
        newCoverUri: Uri? = null,
        removeCover: Boolean = false,
        restoreAutoCover: Boolean = false
    ): List<Playlist> = withContext(Dispatchers.IO) {
        val updated = existing.map { playlist ->
            if (playlist.id != playlistId) {
                playlist
            } else {
                val (updatedCover, updatedHideAuto) = when {
                    removeCover -> {
                        playlist.coverFile?.delete()
                        null to true
                    }
                    restoreAutoCover -> {
                        playlist.coverFile?.delete()
                        null to false
                    }
                    newCoverUri != null -> {
                        val saved = saveCover(context, playlist.id, newCoverUri)
                        if (saved != null) {
                            playlist.coverFile?.delete()
                            saved to false
                        } else {
                            playlist.coverFile to playlist.hideAutoCover
                        }
                    }
                    else -> playlist.coverFile to playlist.hideAutoCover
                }
                playlist.copy(
                    name = newName.trim(),
                    coverFile = updatedCover,
                    hideAutoCover = updatedHideAuto
                )
            }
        }
        savePlaylistsSync(context, updated)
        updated
    }

    suspend fun removePlaylistEntries(
        context: Context,
        existing: List<Playlist>,
        playlistIds: Set<String>
    ): List<Playlist> = withContext(Dispatchers.IO) {
        removePlaylistEntriesSync(context, existing, playlistIds)
    }

    fun removePlaylistEntriesSync(
        context: Context,
        existing: List<Playlist>,
        playlistIds: Set<String>
    ): List<Playlist> {
        if (playlistIds.isEmpty()) return existing
        existing
            .filter { it.id in playlistIds }
            .forEach { it.coverFile?.delete() }

        val updated = existing.filterNot { it.id in playlistIds }
        savePlaylistsSync(context, updated)
        return updated
    }

    fun pruneEmptyPlaylistsSync(
        context: Context,
        playlists: List<Playlist>,
        nonEmptyPlaylistIds: Set<String>
    ): List<Playlist> {
        val emptyIds = playlists
            .filter { it.id !in nonEmptyPlaylistIds }
            .map { it.id }
            .toSet()

        if (emptyIds.isEmpty()) return playlists
        return removePlaylistEntriesSync(context, playlists, emptyIds)
    }

    private fun saveCover(context: Context, playlistId: String, uri: Uri): File? {
        return FileUtils.saveCoverFromUri(
            context = context,
            targetDir = coversDir(context),
            fileName = "${playlistId}_${System.currentTimeMillis()}.jpg",
            uri = uri
        )
    }
}