package io.github.maxkunev.fvkli.data

import android.content.Context
import android.net.Uri
import io.github.maxkunev.fvkli.core.util.FileUtils
import io.github.maxkunev.fvkli.models.Playlist
import java.io.File

object PlaylistStorage {

    private const val COVERS_DIR = "playlist_covers"

    fun coversDir(context: Context): File =
        File(context.filesDir, COVERS_DIR).apply {
            if (!exists()) mkdirs()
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

    fun saveCover(context: Context, playlistId: String, uri: Uri): File? {
        return FileUtils.saveCoverFromUri(
            context = context,
            targetDir = coversDir(context),
            fileName = "${playlistId}_${System.currentTimeMillis()}.jpg",
            uri = uri
        )
    }

    fun deleteCoverFile(context: Context, coverFileName: String?) {
        if (coverFileName.isNullOrBlank()) return
        runCatching { File(coversDir(context), coverFileName).delete() }
    }
}