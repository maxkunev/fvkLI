package io.github.maxkunev.fvkli.core.util

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import io.github.maxkunev.fvkli.models.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ShareHelper {

    private val TIKTOK_PACKAGES = listOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill"
    )

    private fun fileProviderUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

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
                    fileProviderUri(context, tempFile)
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
                fileProviderUri(context, outFile)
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

    fun findInstalledTikTokPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in TIKTOK_PACKAGES) {
            val probe = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                setPackage(pkg)
            }
            if (pm.resolveActivity(probe, 0) != null) {
                return pkg
            }
        }
        return null
    }

    fun shareVideoToTikTok(context: Context, videoFile: File): Boolean {
        val uri = fileProviderUri(context, videoFile)
        val tiktokPkg = findInstalledTikTokPackage(context)
        if (tiktokPkg != null) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, "FVKLI Video", uri)
                setPackage(tiktokPkg)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            val started = runCatching { context.startActivity(intent) }
                .onFailure { Log.e("ShareHelper", "Failed to open TikTok share", it) }
                .isSuccess
            if (started) return true
        }
        shareVideo(context, videoFile)
        return false
    }

    fun shareVideo(context: Context, videoFile: File) {
        val uri = fileProviderUri(context, videoFile)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "FVKLI Video", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Share video").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
    }
}