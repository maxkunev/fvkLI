package io.github.maxkunev.fvkli.data

import android.content.Context
import android.net.Uri
import android.util.Log
import io.github.maxkunev.fvkli.core.util.ShareHelper
import io.github.maxkunev.fvkli.core.util.UrlUtils
import io.github.maxkunev.fvkli.models.BackupTrackItem
import io.github.maxkunev.fvkli.models.ExportPreview
import io.github.maxkunev.fvkli.models.ExportPreviewPlaylist
import io.github.maxkunev.fvkli.models.ImportPreview
import io.github.maxkunev.fvkli.models.ImportPreviewPlaylist
import io.github.maxkunev.fvkli.models.ImportTrackRequest
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface ImportStructureMode {
    data object KeepOriginal : ImportStructureMode
    data object FlattenToLibrary : ImportStructureMode
    data class FlattenToPlaylist(val playlistName: String) : ImportStructureMode
}

object LibraryBackupManager {
    private const val FORMAT_VERSION = 1
    private const val MAX_IMPORT_BYTES = 5 * 1024 * 1024 // 5 MB

    fun buildExportPreview(playlists: List<Playlist>, tracks: List<Track>): ExportPreview {
        val validPlaylistIds = playlists.map { it.id }.toSet()
        val tracksByPlaylist = tracks
            .filter { it.playlistId != null && it.playlistId in validPlaylistIds }
            .groupBy { it.playlistId!! }

        val previewPlaylists = playlists.map { playlist ->
            val plTracks = tracksByPlaylist[playlist.id].orEmpty()
            val exportable = plTracks.filter { UrlUtils.isValidHttpUrl(it.sourceUrl) }
            ExportPreviewPlaylist(
                playlist = playlist,
                exportableTracks = exportable,
                localSkippedCount = plTracks.size - exportable.size
            )
        }

        val standaloneAll =
            tracks.filter { it.playlistId == null || it.playlistId !in validPlaylistIds }
        val standaloneExportable = standaloneAll.filter { UrlUtils.isValidHttpUrl(it.sourceUrl) }

        return ExportPreview(
            playlists = previewPlaylists,
            standaloneExportable = standaloneExportable,
            standaloneLocalSkipped = standaloneAll.size - standaloneExportable.size
        )
    }

    fun buildBackupJson(
        selectedPlaylists: List<ExportPreviewPlaylist>,
        includeStandalone: Boolean,
        standaloneTracks: List<Track>
    ): String {
        val root = JSONObject().apply {
            put("app", "fvkLI")
            put("version", FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())

            val playlistsArray = JSONArray()
            selectedPlaylists.forEach { item ->
                if (item.exportableTracks.isEmpty()) return@forEach
                val tracksArray = JSONArray()
                item.exportableTracks.forEach { track ->
                    val url = track.sourceUrl?.trim() ?: return@forEach
                    tracksArray.put(
                        JSONObject().apply {
                            put("url", url)
                            put("artist", track.artist)
                            put("title", track.title)
                        }
                    )
                }
                playlistsArray.put(
                    JSONObject().apply {
                        put("name", item.playlist.name)
                        put("tracks", tracksArray)
                    }
                )
            }
            put("playlists", playlistsArray)

            val standaloneArray = JSONArray()
            if (includeStandalone) {
                standaloneTracks.forEach { track ->
                    val url = track.sourceUrl?.trim() ?: return@forEach
                    standaloneArray.put(
                        JSONObject().apply {
                            put("url", url)
                            put("artist", track.artist)
                            put("title", track.title)
                        }
                    )
                }
            }
            put("standaloneTracks", standaloneArray)
        }
        return root.toString(2)
    }

    fun defaultBackupFileName(): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
        return "fvkLI_backup_$stamp.json"
    }

    suspend fun writeBackupToUri(context: Context, uri: Uri, jsonContent: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(jsonContent.toByteArray(Charsets.UTF_8))
                    output.flush()
                } ?: error("Cannot open output stream")
                true
            }.onFailure {
                Log.e("LibraryBackup", "Failed to save backup", it)
            }.getOrDefault(false)
        }

    suspend fun shareBackupJson(context: Context, jsonContent: String): Boolean {
        return ShareHelper.shareBackupJson(
            context = context,
            fileName = defaultBackupFileName(),
            jsonContent = jsonContent
        )
    }

    suspend fun parseImportJson(
        context: Context,
        uri: Uri,
        existingPlaylists: List<Playlist>,
        existingTracks: List<Track>
    ): Result<ImportPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBytes()
                if (bytes.size > MAX_IMPORT_BYTES) {
                    error("File is too large (max 5 MB)")
                }
                bytes
            } ?: error("Cannot read selected file")

            val text = rawBytes.toString(Charsets.UTF_8).trim()
            if (text.isBlank()) error("File is empty")

            val root = JSONObject(text)
            if (!root.has("playlists") && !root.has("standaloneTracks")) {
                error("Not a valid fvkLI backup file")
            }

            val existingUrlKeys = existingTracks
                .mapNotNull { UrlUtils.normalizeSourceUrl(it.sourceUrl) }
                .toMutableSet()
                .apply { addAll(DownloadQueueManager.activeQueuedUrlKeys()) }
            val existingPlaylistNamesLower = existingPlaylists
                .map { it.name.trim().lowercase(Locale.ROOT) }
                .toSet()

            var invalidEntries = 0
            val seenInFileKeys = mutableSetOf<String>()

            fun parseTrackArray(array: JSONArray?): Triple<Int, Int, List<BackupTrackItem>> {
                if (array == null) return Triple(0, 0, emptyList())
                var totalValid = 0
                var duplicates = 0
                val newItems = mutableListOf<BackupTrackItem>()

                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i)
                    if (obj == null) {
                        invalidEntries++
                        continue
                    }
                    val url = obj.optString("url").trim()
                    if (!UrlUtils.isValidHttpUrl(url)) {
                        invalidEntries++
                        continue
                    }
                    val normKey = UrlUtils.normalizeSourceUrl(url)
                    if (normKey == null) {
                        invalidEntries++
                        continue
                    }

                    totalValid++
                    if (normKey in existingUrlKeys || !seenInFileKeys.add(normKey)) {
                        duplicates++
                    } else {
                        newItems.add(
                            BackupTrackItem(
                                url = url,
                                artist = obj.optString("artist").trim(),
                                title = obj.optString("title").trim()
                            )
                        )
                    }
                }
                return Triple(totalValid, duplicates, newItems)
            }

            val playlistMap = LinkedHashMap<String, ImportPreviewPlaylist>()
            val playlistsArray = root.optJSONArray("playlists")
            if (playlistsArray != null) {
                for (i in 0 until playlistsArray.length()) {
                    val plObj = playlistsArray.optJSONObject(i)
                    if (plObj == null) {
                        invalidEntries++
                        continue
                    }
                    val name = plObj.optString("name").trim()
                    if (name.isBlank()) {
                        invalidEntries++
                        continue
                    }
                    val (total, dups, newTracks) = parseTrackArray(plObj.optJSONArray("tracks"))
                    if (total == 0) continue

                    val key = name.lowercase(Locale.ROOT)
                    val prev = playlistMap[key]
                    if (prev == null) {
                        playlistMap[key] = ImportPreviewPlaylist(
                            name = name,
                            totalCount = total,
                            duplicateCount = dups,
                            newTracks = newTracks,
                            mergesIntoExisting = key in existingPlaylistNamesLower
                        )
                    } else {
                        playlistMap[key] = prev.copy(
                            totalCount = prev.totalCount + total,
                            duplicateCount = prev.duplicateCount + dups,
                            newTracks = prev.newTracks + newTracks
                        )
                    }
                }
            }

            val (standaloneTotal, standaloneDups, standaloneNew) =
                parseTrackArray(root.optJSONArray("standaloneTracks"))

            if (playlistMap.isEmpty() && standaloneTotal == 0) {
                error("Backup contains no valid track links")
            }

            ImportPreview(
                playlists = playlistMap.values.toList(),
                standaloneTotal = standaloneTotal,
                standaloneDuplicates = standaloneDups,
                standaloneNewTracks = standaloneNew,
                invalidEntriesSkipped = invalidEntries
            )
        }
    }

    fun buildImportQueue(
        preview: ImportPreview,
        selectedPlaylistNames: Set<String>,
        includeStandalone: Boolean,
        structureMode: ImportStructureMode = ImportStructureMode.KeepOriginal
    ): List<ImportTrackRequest> {
        val queue = mutableListOf<ImportTrackRequest>()

        fun resolvePlaylistName(originalName: String?): String? = when (structureMode) {
            ImportStructureMode.KeepOriginal -> originalName
            ImportStructureMode.FlattenToLibrary -> null
            is ImportStructureMode.FlattenToPlaylist ->
                structureMode.playlistName.trim().ifEmpty { null }
        }

        preview.playlists.forEach { pl ->
            if (pl.name in selectedPlaylistNames) {
                pl.newTracks.forEach { track ->
                    queue.add(
                        ImportTrackRequest(
                            url = track.url,
                            artist = track.artist,
                            title = track.title,
                            playlistName = resolvePlaylistName(pl.name)
                        )
                    )
                }
            }
        }

        if (includeStandalone) {
            preview.standaloneNewTracks.forEach { track ->
                queue.add(
                    ImportTrackRequest(
                        url = track.url,
                        artist = track.artist,
                        title = track.title,
                        playlistName = resolvePlaylistName(null)
                    )
                )
            }
        }

        return queue
    }
}