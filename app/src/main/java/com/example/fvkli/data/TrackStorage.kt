package com.example.fvkli.data

import android.content.Context
import android.net.Uri
import com.example.fvkli.core.util.FileUtils
import com.example.fvkli.models.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

object TrackStorage {
    val audioExtensions = setOf("m4a", "mp3", "opus", "webm", "ogg", "aac", "wav", "flac", "mp4", "mkv")
    val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "image")

    fun getTracksDir(context: Context): File =
        File(context.filesDir, "audio").apply { mkdirs() }

    fun generateTrackId(): String =
        "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"

    fun parseArtistAndTitle(rawTitle: String, fallbackArtist: String): Pair<String, String> {
        val clean = rawTitle.trim()
        val separators = listOf(" - ", " — ", " – ", " | ", ": ")
        for (sep in separators) {
            if (clean.contains(sep)) {
                val parts = clean.split(sep, limit = 2)
                return parts[0].trim() to parts[1].trim()
            }
        }

        val words = clean.split(" ", limit = 2)
        return if (words.size == 2) {
            words[0].trim() to words[1].trim()
        } else {
            fallbackArtist.ifBlank { "Unknown" } to clean.ifBlank { "Untitled" }
        }
    }

    private fun readMetaJson(dir: File, id: String): JSONObject {
        val metaFile = File(dir, "$id.json")
        if (!metaFile.exists()) return JSONObject()
        return runCatching { JSONObject(metaFile.readText()) }.getOrElse { JSONObject() }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }

    fun saveTrackMetaSync(
        dir: File,
        id: String,
        artist: String,
        title: String,
        createdAt: Long = System.currentTimeMillis(),
        playlistId: String? = null,
        sourceUrl: String? = null,
        coverFileName: String? = null
    ) {
        val meta = JSONObject().apply {
            put("artist", artist)
            put("title", title)
            put("createdAt", createdAt)
            playlistId?.takeIf { it.isNotBlank() }?.let { put("playlistId", it) }
            sourceUrl?.takeIf { it.isNotBlank() }?.let { put("sourceUrl", it) }
            coverFileName?.takeIf { it.isNotBlank() }?.let { put("coverFileName", it) }
        }
        FileUtils.atomicWriteText(File(dir, "$id.json"), meta.toString())
    }

    private fun deleteTrackCovers(dir: File, id: String, excludeFileName: String? = null) {
        dir.listFiles()?.forEach { file ->
            if (file.name == excludeFileName) return@forEach
            val isTrackImage = file.extension.lowercase() in imageExtensions &&
                    (file.nameWithoutExtension == id || file.name.startsWith("$id."))
            if (isTrackImage) {
                file.delete()
            }
        }
    }

    suspend fun loadTracks(context: Context): List<Track> = withContext(Dispatchers.IO) {
        loadTracksSync(context)
    }

    fun loadTracksSync(context: Context): List<Track> {
        val dir = getTracksDir(context)
        val allFiles = dir.listFiles() ?: return emptyList()

        return allFiles
            .filter { it.extension.lowercase() in audioExtensions }
            .map { file ->
                val id = file.nameWithoutExtension
                val metaFile = File(dir, "$id.json")
                var title = id
                var artist = "Unknown"
                var playlistId: String? = null
                var sourceUrl: String? = null
                var coverFileName: String? = null
                var createdAt = 0L

                if (metaFile.exists()) {
                    runCatching {
                        val json = JSONObject(metaFile.readText())
                        title = json.optString("title", id).ifBlank { id }
                        artist = json.optString("artist", "Unknown").ifBlank { "Unknown" }
                        playlistId = json.optNullableString("playlistId")
                        sourceUrl = json.optNullableString("sourceUrl")
                        coverFileName = json.optNullableString("coverFileName")
                        createdAt = json.optLong("createdAt", 0L)
                    }
                }

                if (createdAt <= 0L) {
                    createdAt = id.substringBefore('_').toLongOrNull() ?: file.lastModified()
                }

                val coverFile = coverFileName?.let { File(dir, it) }?.takeIf { it.exists() }
                    ?: allFiles.firstOrNull {
                        it.nameWithoutExtension == id && it.extension.lowercase() in imageExtensions
                    }

                Track(
                    id = id,
                    title = title,
                    artist = artist,
                    file = file,
                    coverFile = coverFile,
                    playlistId = playlistId,
                    sourceUrl = sourceUrl,
                    createdAt = createdAt
                )
            }
            .sortedByDescending { it.createdAt }
    }

    suspend fun updateTrackMeta(
        context: Context,
        id: String,
        newArtist: String,
        newTitle: String,
        newCoverUri: Uri? = null,
        removeCover: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val dir = getTracksDir(context)
        val existing = readMetaJson(dir, id)
        val finalCoverFileName = when {
            removeCover -> {
                deleteTrackCovers(dir, id)
                null
            }
            newCoverUri != null -> {
                val saved = FileUtils.saveCoverFromUri(
                    context = context,
                    targetDir = dir,
                    fileName = "$id.${System.currentTimeMillis()}.jpg",
                    uri = newCoverUri
                )
                if (saved != null) {
                    deleteTrackCovers(dir, id, excludeFileName = saved.name)
                    saved.name
                } else {
                    existing.optNullableString("coverFileName")
                }
            }
            else -> existing.optNullableString("coverFileName")
        }

        val existingCreatedAt = existing.optLong("createdAt", 0L).takeIf { it > 0L }
            ?: id.substringBefore('_').toLongOrNull()
            ?: System.currentTimeMillis()

        saveTrackMetaSync(
            dir = dir,
            id = id,
            artist = newArtist.trim(),
            title = newTitle.trim(),
            createdAt = existingCreatedAt,
            playlistId = existing.optNullableString("playlistId"),
            sourceUrl = existing.optNullableString("sourceUrl"),
            coverFileName = finalCoverFileName
        )
    }

    suspend fun assignTracksToPlaylist(
        context: Context,
        trackIds: Collection<String>,
        playlistId: String?
    ) = withContext(Dispatchers.IO) {
        assignTracksToPlaylistSync(context, trackIds, playlistId)
    }

    fun assignTracksToPlaylistSync(
        context: Context,
        trackIds: Collection<String>,
        playlistId: String?
    ) {
        if (trackIds.isEmpty()) return
        val dir = getTracksDir(context)
        val cleanPlaylistId = playlistId?.takeIf { it.isNotBlank() }

        trackIds.forEach { id ->
            val json = readMetaJson(dir, id)
            if (!json.has("title")) json.put("title", id)
            if (!json.has("artist")) json.put("artist", "Unknown")

            if (cleanPlaylistId != null) {
                json.put("playlistId", cleanPlaylistId)
            } else {
                json.remove("playlistId")
            }
            FileUtils.atomicWriteText(File(dir, "$id.json"), json.toString())
        }
    }

    suspend fun disbandPlaylistTracks(context: Context, playlistId: String) = withContext(Dispatchers.IO) {
        val dir = getTracksDir(context)
        dir.listFiles()?.forEach { file ->
            if (file.extension.equals("json", ignoreCase = true)) {
                runCatching {
                    val json = JSONObject(file.readText())
                    if (json.optNullableString("playlistId") == playlistId) {
                        json.remove("playlistId")
                        FileUtils.atomicWriteText(file, json.toString())
                    }
                }
            }
        }
    }

    suspend fun deleteTrack(context: Context, track: Track) = withContext(Dispatchers.IO) {
        getTracksDir(context).listFiles()?.forEach { file ->
            if (file.name == track.file.name || file.name.startsWith("${track.id}.")) {
                file.delete()
            }
        }
    }

    suspend fun deleteTracksByIds(context: Context, trackIds: Collection<String>) = withContext(Dispatchers.IO) {
        deleteTracksByIdsSync(context, trackIds)
    }

    fun deleteTracksByIdsSync(context: Context, trackIds: Collection<String>) {
        if (trackIds.isEmpty()) return
        val dir = getTracksDir(context)
        val idSet = trackIds.toSet()
        dir.listFiles()?.forEach { file ->
            val baseId = file.name.substringBefore('.')
            if (baseId in idSet || file.nameWithoutExtension in idSet) {
                file.delete()
            }
        }
    }
}