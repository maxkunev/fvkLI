package com.example.fvkli.core.util

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.fvkli.models.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ShareHelper {

    suspend fun shareTracks(context: Context, tracks: List<Track>) {
        if (tracks.isEmpty()) return

        val uris = withContext(Dispatchers.IO) {
            val shareDir = File(context.cacheDir, "shared_tracks").apply {
                FileUtils.clearDir(this)
                mkdirs()
            }

            val usedNames = mutableSetOf<String>()
            val result = ArrayList<Uri>()

            for (track in tracks) {
                if (!track.file.exists()) continue

                val ext = track.file.extension.lowercase().ifBlank { "m4a" }
                val rawName = if (track.artist.isNotBlank() && track.artist != "Unknown") {
                    "${track.artist} - ${track.title}"
                } else {
                    track.title
                }
                val baseName = FileUtils.sanitizeFileName(rawName, track.id)

                var candidate = baseName
                var counter = 2
                while (!usedNames.add(candidate.lowercase())) {
                    candidate = "$baseName ($counter)"
                    counter++
                }

                val tempFile = File(shareDir, "$candidate.$ext")
                runCatching {
                    track.file.copyTo(tempFile, overwrite = true)
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        tempFile
                    )
                }.onSuccess { result.add(it) }
                    .onFailure { Log.e("ShareHelper", "Failed to prepare track ${track.id}", it) }
            }
            result
        }

        if (uris.isEmpty()) return

        withContext(Dispatchers.Main) {
            val clipData = ClipData.newUri(context.contentResolver, "Audio", uris.first()).apply {
                for (i in 1 until uris.size) {
                    addItem(ClipData.Item(uris[i]))
                }
            }

            val sendIntent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "audio/*"
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "audio/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }.apply {
                this.clipData = clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooserTitle = if (uris.size == 1) "Share track" else "Share ${uris.size} tracks"
            val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(chooser)
        }
    }

    suspend fun shareBackupJson(
        context: Context,
        fileName: String,
        jsonContent: String
    ): Boolean {
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                val shareDir = File(context.cacheDir, "shared_backups").apply {
                    FileUtils.clearDir(this)
                    mkdirs()
                }
                val outFile = File(shareDir, fileName)
                outFile.writeText(jsonContent)
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )
            }.onFailure {
                Log.e("ShareHelper", "Failed to prepare backup file", it)
            }.getOrNull()
        } ?: return false

        return withContext(Dispatchers.Main) {
            runCatching {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "fvkLI library backup")
                    clipData = ClipData.newUri(context.contentResolver, "Library Backup", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(sendIntent, "Export library JSON").apply {
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(chooser)
                true
            }.onFailure {
                Log.e("ShareHelper", "Failed to launch share chooser", it)
            }.getOrDefault(false)
        }
    }
}