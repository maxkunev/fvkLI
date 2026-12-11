package io.github.maxkunev.fvkli.data

import android.content.Context
import android.net.Uri
import io.github.maxkunev.fvkli.core.util.FileUtils
import io.github.maxkunev.fvkli.core.util.TrackMetadataParser
import io.github.maxkunev.fvkli.models.Track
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
        val parsed = TrackMetadataParser.parseDownloaded(rawTitle, fallbackArtist)
        return parsed.artist to parsed.title
    }

    fun saveTrackCoverFromUri(context: Context, id: String, uri: Uri): String? {
        val dir = getTracksDir(context)
        val saved = FileUtils.saveCoverFromUri(
            context = context,
            targetDir = dir,
            fileName = "$id.${System.currentTimeMillis()}.jpg",
            uri = uri
        ) ?: return null
        deleteTrackCovers(dir, id, excludeFileName = saved.name)
        return saved.name
    }

    fun deleteTrackCovers(dir: File, id: String, excludeFileName: String? = null) {
        dir.listFiles()?.forEach { file ->
            if (file.name == excludeFileName) return@forEach
            val isTrackImage = file.extension.lowercase() in imageExtensions &&
                    (file.nameWithoutExtension == id || file.name.startsWith("$id."))
            if (isTrackImage) {
                file.delete()
            }
        }
    }

    fun deleteTrackFiles(context: Context, track: Track) {
        val dir = getTracksDir(context)
        dir.listFiles()?.forEach { file ->
            if (file.name == track.file.name || file.name.startsWith("${track.id}.")) {
                file.delete()
            }
        }
    }
}