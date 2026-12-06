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
import com.example.fvkli.core.util.TrackMetadataParser
import com.example.fvkli.models.TrackAudioEffects


object TrackStorage {
    val audioExtensions = setOf("m4a", "mp3", "opus", "webm", "ogg", "aac", "wav", "flac", "mp4", "mkv")
    val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "image")

    fun getTracksDir(context: Context): File =
        File(context.filesDir, "audio").apply { mkdirs() }

    fun generateTrackId(): String =
        "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"

    fun parseArtistAndTitle(rawTitle: String, fallbackArtist: String): Pair<String, String> {
        val parsed = TrackMetadataParser.parseDownloaded(rawTitle, fallbackArtist)
        return parsed.artist to parsed.title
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
        coverFileName: String? = null,
        fileHash: String? = null,
        playbackSpeed: Float = 1f,
        isPitchLinked: Boolean = false,
        reverbEnabled: Boolean = false,
        bassEnabled: Boolean = false,
        trimStartMs: Long = 0L,
        trimEndMs: Long? = null,
        gainDb: Float? = null
    ) {
        val safeSpeed = playbackSpeed.coerceIn(0.5f, 4.0f)
        val hasCustomSpeed = kotlin.math.abs(safeSpeed - 1f) > 0.01f
        val safePitchLinked = isPitchLinked && hasCustomSpeed

        val meta = JSONObject().apply {
            put("artist", artist)
            put("title", title)
            put("createdAt", createdAt)
            playlistId?.takeIf { it.isNotBlank() }?.let { put("playlistId", it) }
            sourceUrl?.takeIf { it.isNotBlank() }?.let { put("sourceUrl", it) }
            coverFileName?.takeIf { it.isNotBlank() }?.let { put("coverFileName", it) }
            fileHash?.takeIf { it.isNotBlank() }?.let { put("fileHash", it) }
            if (hasCustomSpeed) put("playbackSpeed", safeSpeed.toDouble())
            if (safePitchLinked) put("isPitchLinked", true)
            if (reverbEnabled) put("reverbEnabled", true)
            if (bassEnabled) put("bassEnabled", true)
            val safeStart = trimStartMs.coerceAtLeast(0L)
            val safeEnd = trimEndMs?.takeIf { it > safeStart }
            if (safeStart > 0L) put("trimStartMs", safeStart)
            if (safeEnd != null) put("trimEndMs", safeEnd)
            gainDb?.takeIf { it.isFinite() }?.let {
                put("gainDb", it.coerceIn(-12f, 12f).toDouble())
            }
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
                var fileHash: String? = null
                var playbackSpeed = 1f
                var isPitchLinked = false
                var reverbEnabled = false
                var bassEnabled = false
                var trimStartMs = 0L
                var trimEndMs: Long? = null
                var gainDb: Float? = null



                if (metaFile.exists()) {
                    runCatching {
                        val json = JSONObject(metaFile.readText())
                        title = json.optString("title", id).ifBlank { id }
                        artist = json.optString("artist", "Unknown").ifBlank { "Unknown" }
                        playlistId = json.optNullableString("playlistId")
                        sourceUrl = json.optNullableString("sourceUrl")
                        coverFileName = json.optNullableString("coverFileName")
                        createdAt = json.optLong("createdAt", 0L)
                        fileHash = json.optNullableString("fileHash")
                        playbackSpeed = json.optDouble("playbackSpeed", 1.0)
                            .toFloat()
                            .coerceIn(0.5f, 4.0f)
                        isPitchLinked = json.optBoolean("isPitchLinked", false) &&
                                kotlin.math.abs(playbackSpeed - 1f) > 0.01f
                        reverbEnabled = json.optBoolean("reverbEnabled", false)
                        bassEnabled = json.optBoolean("bassEnabled", false)
                        trimStartMs = json.optLong("trimStartMs", 0L).coerceAtLeast(0L)
                        trimEndMs = if (json.has("trimEndMs") && !json.isNull("trimEndMs")) {
                            json.optLong("trimEndMs", 0L).takeIf { it > trimStartMs }
                        } else {
                            null
                        }
                        gainDb = if (json.has("gainDb") && !json.isNull("gainDb")) {
                            json.optDouble("gainDb").toFloat()
                                .takeIf { it.isFinite() }
                                ?.coerceIn(-12f, 12f)
                        } else {
                            null
                        }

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
                    fileHash = fileHash,
                    createdAt = createdAt,
                    playbackSpeed = playbackSpeed,
                    isPitchLinked = isPitchLinked,
                    reverbEnabled = reverbEnabled,
                    bassEnabled = bassEnabled,
                    trimStartMs = trimStartMs,
                    trimEndMs = trimEndMs,
                    gainDb = gainDb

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
        removeCover: Boolean = false,
        trimStartMs: Long = 0L,
        trimEndMs: Long? = null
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
            fileHash = existing.optNullableString("fileHash"),
            coverFileName = finalCoverFileName,
            playbackSpeed = existing.optDouble("playbackSpeed", 1.0)
                .toFloat()
                .coerceIn(0.5f, 4.0f),
            isPitchLinked = existing.optBoolean("isPitchLinked", false),
            reverbEnabled = existing.optBoolean("reverbEnabled", false),
            bassEnabled = existing.optBoolean("bassEnabled", false),
            trimStartMs = trimStartMs,
            trimEndMs = trimEndMs,
            gainDb = if (existing.has("gainDb") && !existing.isNull("gainDb")) {
                existing.optDouble("gainDb").toFloat()
                    .takeIf { it.isFinite() }
                    ?.coerceIn(-12f, 12f)
            } else {
                null
            }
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
    fun updateTrackGainDbSync(context: Context, id: String, gainDb: Float) {
        if (!gainDb.isFinite()) return
        val clamped = gainDb.coerceIn(-12f, 12f)
        val metaFile = File(getTracksDir(context), "$id.json")
        if (!metaFile.exists()) return
        runCatching {
            val json = JSONObject(metaFile.readText())
            json.put("gainDb", clamped.toDouble())
            FileUtils.atomicWriteText(metaFile, json.toString())
        }
    }
    fun updateTrackAudioEffectsSync(context: Context, id: String, effects: TrackAudioEffects) {
        val clampedSpeed = effects.speed.coerceIn(0.5f, 4.0f)
        val hasCustomSpeed = kotlin.math.abs(clampedSpeed - 1f) > 0.01f
        val safePitchLinked = effects.isPitchLinked && hasCustomSpeed

        val metaFile = File(getTracksDir(context), "$id.json")
        if (!metaFile.exists()) return
        runCatching {
            val json = JSONObject(metaFile.readText())
            if (hasCustomSpeed) {
                json.put("playbackSpeed", clampedSpeed.toDouble())
            } else {
                json.remove("playbackSpeed")
            }
            if (safePitchLinked) {
                json.put("isPitchLinked", true)
            } else {
                json.remove("isPitchLinked")
            }
            if (effects.reverbEnabled) {
                json.put("reverbEnabled", true)
            } else {
                json.remove("reverbEnabled")
            }
            if (effects.bassEnabled) {
                json.put("bassEnabled", true)
            } else {
                json.remove("bassEnabled")
            }
            FileUtils.atomicWriteText(metaFile, json.toString())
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