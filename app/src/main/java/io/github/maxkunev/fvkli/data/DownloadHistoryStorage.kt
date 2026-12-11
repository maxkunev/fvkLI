package io.github.maxkunev.fvkli.data

import android.content.Context
import io.github.maxkunev.fvkli.core.util.FileUtils
import io.github.maxkunev.fvkli.models.DownloadTask
import io.github.maxkunev.fvkli.models.DownloadTaskKind
import io.github.maxkunev.fvkli.models.DownloadTaskStatus
import io.github.maxkunev.fvkli.models.ImportTrackRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object DownloadHistoryStorage {

    private const val HISTORY_FILE = "download_history.json"
    const val MAX_ITEMS = 100

    private fun historyFile(context: Context): File =
        File(context.filesDir, HISTORY_FILE)

    fun loadSync(context: Context): Pair<List<DownloadTask>, Boolean> {
        val file = historyFile(context)
        if (!file.exists()) return emptyList<DownloadTask>() to false

        var modified = false
        val loaded = runCatching {
            val text = file.readText()
            if (text.isBlank()) return emptyList<DownloadTask>() to false

            val array = JSONArray(text)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val kind = runCatching {
                        DownloadTaskKind.valueOf(obj.optString("kind", DownloadTaskKind.URL.name))
                    }.getOrDefault(DownloadTaskKind.URL)

                    val rawStatus = runCatching {
                        DownloadTaskStatus.valueOf(obj.optString("status", DownloadTaskStatus.COMPLETED.name))
                    }.getOrDefault(DownloadTaskStatus.COMPLETED)

                    val sourceUrl = obj.optString("sourceUrl")
                    val title = obj.optString("title").ifBlank { sourceUrl.ifBlank { "Download" } }
                    val targetPlaylistId = obj.optNullableString("targetPlaylistId")
                    val targetPlaylistName = obj.optNullableString("targetPlaylistName")
                    val pendingItems = parsePendingItems(obj.optJSONArray("pendingItems"))
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    val updatedAt = obj.optLong("updatedAt", createdAt)
                    val totalCount = obj.optInt("totalCount", pendingItems.size)
                    val downloadedCount = obj.optInt("downloadedCount", 0)

                    val task = if (rawStatus == DownloadTaskStatus.QUEUED || rawStatus == DownloadTaskStatus.RUNNING) {
                        modified = true
                        DownloadTask(
                            id = id,
                            kind = kind,
                            sourceUrl = sourceUrl,
                            title = title,
                            targetPlaylistId = targetPlaylistId,
                            targetPlaylistName = targetPlaylistName,
                            status = DownloadTaskStatus.FAILED,
                            statusText = "Interrupted",
                            progress = null,
                            currentIndex = 0,
                            totalCount = totalCount,
                            downloadedCount = downloadedCount,
                            errorCode = "ERR_INTERRUPTED",
                            errorDetails = buildString {
                                append("Download was interrupted before completion (app closed or stopped by system).")
                                if (sourceUrl.isNotBlank()) append("\nURL: $sourceUrl")
                            },
                            pendingItems = pendingItems,
                            createdAt = createdAt,
                            updatedAt = System.currentTimeMillis()
                        )
                    } else {
                        DownloadTask(
                            id = id,
                            kind = kind,
                            sourceUrl = sourceUrl,
                            title = title,
                            targetPlaylistId = targetPlaylistId,
                            targetPlaylistName = targetPlaylistName,
                            status = rawStatus,
                            statusText = obj.optString("statusText"),
                            progress = null,
                            currentIndex = 0,
                            totalCount = totalCount,
                            downloadedCount = downloadedCount,
                            errorCode = obj.optNullableString("errorCode"),
                            errorDetails = obj.optNullableString("errorDetails"),
                            pendingItems = pendingItems,
                            createdAt = createdAt,
                            updatedAt = updatedAt
                        )
                    }
                    add(task)
                }
            }
        }.getOrDefault(emptyList())

        val capped = if (loaded.size > MAX_ITEMS) {
            modified = true
            loaded.takeLast(MAX_ITEMS)
        } else {
            loaded
        }
        return capped to modified
    }

    fun saveSync(context: Context, tasks: List<DownloadTask>) {
        val array = JSONArray()
        tasks.forEach { task ->
            val obj = JSONObject().apply {
                put("id", task.id)
                put("kind", task.kind.name)
                put("sourceUrl", task.sourceUrl)
                put("title", task.title)
                task.targetPlaylistId?.let { put("targetPlaylistId", it) }
                task.targetPlaylistName?.let { put("targetPlaylistName", it) }
                put("status", task.status.name)
                put("statusText", task.statusText)
                put("totalCount", task.totalCount)
                put("downloadedCount", task.downloadedCount)
                task.errorCode?.let { put("errorCode", it) }
                task.errorDetails?.let { put("errorDetails", it) }
                put("createdAt", task.createdAt)
                put("updatedAt", task.updatedAt)
                if (task.pendingItems.isNotEmpty()) {
                    val pendingArr = JSONArray()
                    task.pendingItems.forEach { item ->
                        pendingArr.put(
                            JSONObject().apply {
                                put("url", item.url)
                                put("artist", item.artist)
                                put("title", item.title)
                                item.playlistName?.let { put("playlistName", it) }
                            }
                        )
                    }
                    put("pendingItems", pendingArr)
                }
            }
            array.put(obj)
        }

        runCatching {
            FileUtils.atomicWriteText(historyFile(context), array.toString())
        }
    }

    private fun parsePendingItems(array: JSONArray?): List<ImportTrackRequest> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (url.isBlank()) continue
                add(
                    ImportTrackRequest(
                        url = url,
                        artist = obj.optString("artist"),
                        title = obj.optString("title"),
                        playlistName = obj.optNullableString("playlistName")
                    )
                )
            }
        }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }
}