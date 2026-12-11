package io.github.maxkunev.fvkli.data

import android.content.Context
import io.github.maxkunev.fvkli.core.util.FileUtils
import android.util.Log
import io.github.maxkunev.fvkli.core.util.UrlUtils
import io.github.maxkunev.fvkli.models.DownloadTask
import io.github.maxkunev.fvkli.models.DownloadTaskKind
import io.github.maxkunev.fvkli.models.ImportTrackRequest
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.util.Locale
import java.util.UUID
import com.yausername.ffmpeg.FFmpeg

sealed interface TaskExecutionResult {
    data class Completed(
        val resolvedTitle: String,
        val summary: String,
        val downloadedCount: Int,
        val totalCount: Int
    ) : TaskExecutionResult

    data class Failed(
        val resolvedTitle: String,
        val statusText: String,
        val errorCode: String,
        val errorDetails: String,
        val failedItems: List<ImportTrackRequest> = emptyList(),
        val downloadedCount: Int = 0,
        val totalCount: Int = 0
    ) : TaskExecutionResult

    data object Cancelled : TaskExecutionResult
}

object YtDlpDownloader {

    private const val AUTO_UPDATE_INTERVAL_MS = 48L * 60L * 60L * 1000L
    private val cancelLock = Any()
    private val initLock = Any()
    @Volatile private var isInitialized = false
    @Volatile private var isUpdated = false

    @Volatile private var activeTaskId: String? = null
    @Volatile private var currentProcessId: String? = null
    @Volatile private var cancelledTaskId: String? = null

    private data class PlaylistEntry(
        val url: String,
        val title: String
    )

    private data class ExtractedSource(
        val playlistTitle: String?,
        val entries: List<PlaylistEntry>
    )

    private data class SavedTrackResult(
        val trackId: String,
        val file: File,
        val displayTitle: String
    )

    fun cancelTask(taskId: String) {
        val pidToDestroy = synchronized(cancelLock) {
            if (activeTaskId == taskId) {
                cancelledTaskId = taskId
                currentProcessId
            } else {
                null
            }
        }
        pidToDestroy?.let { pid ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
        }
    }

    private fun isCancelledFor(taskId: String): Boolean = cancelledTaskId == taskId

    private fun ensureInitialized(
        context: Context,
        onStatus: (String) -> Unit
    ) {
        synchronized(initLock) {
            val appContext = context.applicationContext
            if (!isInitialized) {
                onStatus("Unpacking core...")
                YoutubeDL.getInstance().init(appContext)
                FFmpeg.getInstance().init(appContext)
                isInitialized = true
            }
            val prefs = UserPreferences(appContext)
            val now = System.currentTimeMillis()
            val needsAutoUpdate = !isUpdated &&
                    (now - prefs.lastYtDlpUpdateMs >= AUTO_UPDATE_INTERVAL_MS)
            if (needsAutoUpdate) {
                onStatus("Updating yt-dlp...")
                runCatching {
                    val status = YoutubeDL.getInstance().updateYoutubeDL(appContext)
                    Log.d("YtDlpDownloader", "Update status: $status")
                    prefs.lastYtDlpUpdateMs = System.currentTimeMillis()
                }.onFailure { err ->
                    Log.w("YtDlpDownloader", "yt-dlp update skipped: ${err.message}")
                }
                isUpdated = true
            }
        }
    }

    suspend fun forceUpdate(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            synchronized(initLock) {
                if (!isInitialized) {
                    YoutubeDL.getInstance().init(appContext)
                    FFmpeg.getInstance().init(appContext)
                    isInitialized = true
                }
                val status = YoutubeDL.getInstance().updateYoutubeDL(appContext)
                UserPreferences(appContext).lastYtDlpUpdateMs = System.currentTimeMillis()
                isUpdated = true
                when (status) {
                    YoutubeDL.UpdateStatus.DONE -> "yt-dlp updated"
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp is already up to date"
                    null -> "yt-dlp is up to date"
                }
            }
        }
    }

    suspend fun executeTask(
        context: Context,
        task: DownloadTask,
        onProgress: (
            title: String?,
            statusText: String,
            progress: Float?,
            currentIndex: Int,
            totalCount: Int,
            downloadedCount: Int
        ) -> Unit,
        onTrackSaved: () -> Unit
    ): TaskExecutionResult = withContext(Dispatchers.IO) {
        synchronized(cancelLock) {
            activeTaskId = task.id
            if (cancelledTaskId != task.id) {
                cancelledTaskId = null
            }
        }
        try {
            when (task.kind) {
                DownloadTaskKind.URL -> executeUrlTask(context, task, onProgress, onTrackSaved)
                DownloadTaskKind.JSON_IMPORT -> executeImportTask(context, task, onProgress, onTrackSaved)
            }
        } finally {
            synchronized(cancelLock) {
                currentProcessId = null
                if (activeTaskId == task.id) activeTaskId = null
                if (cancelledTaskId == task.id) cancelledTaskId = null
            }
        }
    }

    private suspend fun executeUrlTask(
        context: Context,
        task: DownloadTask,
        onProgress: (String?, String, Float?, Int, Int, Int) -> Unit,
        onTrackSaved: () -> Unit
    ): TaskExecutionResult {
        var resolvedTitle = task.title

        return try {
            ensureInitialized(context) { msg ->
                onProgress(null, msg, null, 0, task.totalCount, 0)
            }
            if (isCancelledFor(task.id)) return TaskExecutionResult.Cancelled
            currentCoroutineContext().ensureActive()

            val entries: List<PlaylistEntry>
            if (task.pendingItems.isNotEmpty()) {
                entries = task.pendingItems.map {
                    PlaylistEntry(it.url, it.title.ifBlank { "Track" })
                }
            } else {
                onProgress(null, "Fetching info...", null, 0, 0, 0)
                val extracted = extractPlaylistEntries(task.id, task.sourceUrl)
                if (isCancelledFor(task.id)) return TaskExecutionResult.Cancelled
                currentCoroutineContext().ensureActive()

                entries = extracted.entries
                if (!extracted.playlistTitle.isNullOrBlank()) {
                    resolvedTitle = extracted.playlistTitle
                }
            }

            if (entries.isEmpty()) {
                return TaskExecutionResult.Failed(
                    resolvedTitle = resolvedTitle,
                    statusText = "No tracks found",
                    errorCode = "ERR_NOT_FOUND",
                    errorDetails = "URL: ${task.sourceUrl}\nDetails: No downloadable audio tracks were found."
                )
            }

            val existingUrlKeys = LibraryRepository.getAllNormalizedUrlsSync(context).toMutableSet()

            val isPlaylist = entries.size > 1 || task.pendingItems.isNotEmpty()
            val shouldResolveByName = task.targetPlaylistId == null && !task.targetPlaylistName.isNullOrBlank()
            var resolvedTargetPlaylistId = task.targetPlaylistId
            var downloadedCount = 0
            var duplicateCount = 0
            var lastSaved: SavedTrackResult? = null
            val failedItems = mutableListOf<ImportTrackRequest>()
            val failureLogs = mutableListOf<String>()
            var firstErrorCode: String? = null

            onProgress(resolvedTitle, "Starting...", 0f, 0, entries.size, 0)

            for ((index, entry) in entries.withIndex()) {
                if (isCancelledFor(task.id)) return TaskExecutionResult.Cancelled
                currentCoroutineContext().ensureActive()

                val normKey = UrlUtils.normalizeSourceUrl(entry.url)
                if (normKey != null && normKey in existingUrlKeys) {
                    duplicateCount++
                    continue
                }

                if (shouldResolveByName && resolvedTargetPlaylistId == null) {
                    val targetName = task.targetPlaylistName!!.trim()
                    resolvedTargetPlaylistId = LibraryRepository.findPlaylistIdByNameSync(
                        context,
                        task.targetPlaylistName!!.trim()
                    )
                }

                val statusPrefix = if (isPlaylist) {
                    "${index + 1}/${entries.size} • ${entry.title}"
                } else {
                    "Downloading..."
                }
                onProgress(resolvedTitle, statusPrefix, 0f, index + 1, entries.size, downloadedCount)

                if (shouldResolveByName && resolvedTargetPlaylistId == null) {
                    resolvedTargetPlaylistId = LibraryRepository.findPlaylistIdByNameSync(
                        context,
                        task.targetPlaylistName!!.trim()
                    )
                }

                val itemResult = downloadSingleItem(
                    context = context,
                    taskId = task.id,
                    itemUrl = entry.url,
                    fallbackTitle = entry.title,
                    targetPlaylistId = resolvedTargetPlaylistId,
                    onProgress = { percent ->
                        if (!isCancelledFor(task.id)) {
                            onProgress(
                                null,
                                statusPrefix,
                                (percent / 100f).coerceIn(0f, 1f),
                                index + 1,
                                entries.size,
                                downloadedCount
                            )
                        }
                    }
                )

                if (isCancelledFor(task.id)) return TaskExecutionResult.Cancelled

                itemResult.onSuccess { saved ->
                    if (normKey != null) existingUrlKeys.add(normKey)

                    if (shouldResolveByName && resolvedTargetPlaylistId == null) {
                        val createdOrMatchedId = LibraryRepository.getOrCreatePlaylistByNameSync(
                            context = context,
                            name = task.targetPlaylistName!!.trim()
                        )
                        resolvedTargetPlaylistId = createdOrMatchedId
                        LibraryRepository.assignTracksToPlaylistSync(
                            context = context,
                            trackIds = listOf(saved.trackId),
                            playlistId = createdOrMatchedId
                        )
                    }

                    downloadedCount++
                    lastSaved = saved
                    if (!isPlaylist) {
                        resolvedTitle = saved.displayTitle
                    }
                    onTrackSaved()
                }.onFailure { err ->
                    if (isCancelledFor(task.id) || err is CancellationException) {
                        return TaskExecutionResult.Cancelled
                    }
                    val code = classifyError(err)
                    if (!isPlaylist) {
                        return TaskExecutionResult.Failed(
                            resolvedTitle = resolvedTitle,
                            statusText = shortErrorLabel(code),
                            errorCode = code,
                            errorDetails = buildErrorDetails(code, task.sourceUrl, err),
                            downloadedCount = 0,
                            totalCount = 1
                        )
                    }
                    if (firstErrorCode == null) firstErrorCode = code
                    failedItems.add(
                        ImportTrackRequest(
                            url = entry.url,
                            artist = "",
                            title = entry.title,
                            playlistName = null
                        )
                    )
                    failureLogs.add("- ${entry.title} (${entry.url}): [$code] ${err.message ?: err.javaClass.simpleName}")
                }
            }
            if (failedItems.isNotEmpty()) {
                val code = if (downloadedCount > 0) "ERR_PARTIAL" else (firstErrorCode ?: "ERR_UNKNOWN")
                val status = if (downloadedCount > 0) {
                    "Added $downloadedCount • ${failedItems.size} failed"
                } else {
                    "Failed (${failedItems.size} tracks)"
                }
                val details = buildString {
                    append("Code: $code\n")
                    append("Source: ${task.sourceUrl}\n")
                    append("Failed tracks (${failedItems.size}):\n")
                    append(failureLogs.joinToString("\n"))
                }
                return TaskExecutionResult.Failed(
                    resolvedTitle = resolvedTitle,
                    statusText = status,
                    errorCode = code,
                    errorDetails = details,
                    failedItems = failedItems,
                    downloadedCount = downloadedCount,
                    totalCount = entries.size
                )
            }

            val summary = when {
                downloadedCount == 0 && duplicateCount > 0 ->
                    if (isPlaylist) "All tracks already in library" else "Already in library"
                !isPlaylist && lastSaved != null -> {
                    val sizeMb = String.format(Locale.US, "%.2f", lastSaved!!.file.length() / (1024.0 * 1024.0))
                    "Saved ($sizeMb MB)"
                }
                duplicateCount > 0 -> "Added $downloadedCount tracks ($duplicateCount skipped)"
                else -> "Added $downloadedCount tracks"
            }

            TaskExecutionResult.Completed(
                resolvedTitle = resolvedTitle,
                summary = summary,
                downloadedCount = downloadedCount,
                totalCount = entries.size
            )
        } catch (t: Throwable) {
            if (isCancelledFor(task.id) || t is CancellationException) {
                TaskExecutionResult.Cancelled
            } else {
                val code = classifyError(t)
                TaskExecutionResult.Failed(
                    resolvedTitle = resolvedTitle,
                    statusText = shortErrorLabel(code),
                    errorCode = code,
                    errorDetails = buildErrorDetails(code, task.sourceUrl, t),
                    failedItems = task.pendingItems
                )
            }
        }
    }

    private suspend fun executeImportTask(
        context: Context,
        task: DownloadTask,
        onProgress: (String?, String, Float?, Int, Int, Int) -> Unit,
        onTrackSaved: () -> Unit
    ): TaskExecutionResult {
        val items = task.pendingItems
        if (items.isEmpty()) {
            return TaskExecutionResult.Completed(
                resolvedTitle = task.title,
                summary = "Nothing to import",
                downloadedCount = 0,
                totalCount = 0
            )
        }

        return try {
            ensureInitialized(context) { msg ->
                onProgress(null, msg, null, 0, items.size, 0)
            }
            if (isCancelledFor(task.id)) return TaskExecutionResult.Cancelled
            currentCoroutineContext().ensureActive()

            val existingUrlKeys = LibraryRepository.getAllNormalizedUrlsSync(context).toMutableSet()

            var downloadedCount = 0
            var duplicateCount = 0
            val failedItems = mutableListOf<ImportTrackRequest>()
            val failureLogs = mutableListOf<String>()
            var firstErrorCode: String? = null

            for ((index, item) in items.withIndex()) {
                if (isCancelledFor(task.id)) return TaskExecutionResult.Cancelled
                currentCoroutineContext().ensureActive()

                val normKey = UrlUtils.normalizeSourceUrl(item.url)
                if (normKey != null && normKey in existingUrlKeys) {
                    duplicateCount++
                    continue
                }

                val displayTitle = item.title.ifBlank { "Track ${index + 1}" }
                val statusPrefix = "${index + 1}/${items.size} • $displayTitle"
                onProgress(null, statusPrefix, 0f, index + 1, items.size, downloadedCount)

                val existingPlaylistId = item.playlistName?.let { LibraryRepository.findPlaylistIdByNameSync(context, it) }

                val itemResult = downloadSingleItem(
                    context = context,
                    taskId = task.id,
                    itemUrl = item.url,
                    fallbackTitle = displayTitle,
                    targetPlaylistId = existingPlaylistId,
                    overrideArtist = item.artist,
                    overrideTitle = item.title,
                    onProgress = { percent ->
                        if (!isCancelledFor(task.id)) {
                            onProgress(
                                null,
                                statusPrefix,
                                (percent / 100f).coerceIn(0f, 1f),
                                index + 1,
                                items.size,
                                downloadedCount
                            )
                        }
                    }
                )

                if (isCancelledFor(task.id)) return TaskExecutionResult.Cancelled

                itemResult.onSuccess { saved ->
                    val trackId = saved.file.nameWithoutExtension
                    if (normKey != null) existingUrlKeys.add(normKey)

                    val targetName = item.playlistName
                    if (targetName != null && existingPlaylistId == null) {
                        val resolvedId = LibraryRepository.getOrCreatePlaylistByNameSync(context, targetName)
                        LibraryRepository.assignTracksToPlaylistSync(context, listOf(saved.trackId), resolvedId)
                    }

                    downloadedCount++
                    onTrackSaved()
                }.onFailure { err ->
                    if (isCancelledFor(task.id) || err is CancellationException) {
                        return TaskExecutionResult.Cancelled
                    }
                    val code = classifyError(err)
                    if (firstErrorCode == null) firstErrorCode = code
                    failedItems.add(item)
                    failureLogs.add("- $displayTitle (${item.url}): [$code] ${err.message ?: err.javaClass.simpleName}")
                }
            }

            if (failedItems.isNotEmpty()) {
                val code = if (downloadedCount > 0) "ERR_PARTIAL" else (firstErrorCode ?: "ERR_UNKNOWN")
                val status = if (downloadedCount > 0) {
                    "Imported $downloadedCount • ${failedItems.size} failed"
                } else {
                    "Import failed (${failedItems.size} tracks)"
                }
                val details = buildString {
                    append("Code: $code\n")
                    append("Source: JSON Backup\n")
                    append("Failed tracks (${failedItems.size}):\n")
                    append(failureLogs.joinToString("\n"))
                }
                return TaskExecutionResult.Failed(
                    resolvedTitle = task.title,
                    statusText = status,
                    errorCode = code,
                    errorDetails = details,
                    failedItems = failedItems,
                    downloadedCount = downloadedCount,
                    totalCount = items.size
                )
            }

            val summary = when {
                downloadedCount == 0 && duplicateCount > 0 -> "All tracks already in library"
                duplicateCount > 0 -> "Imported $downloadedCount tracks ($duplicateCount skipped)"
                else -> "Imported $downloadedCount tracks"
            }

            TaskExecutionResult.Completed(
                resolvedTitle = task.title,
                summary = summary,
                downloadedCount = downloadedCount,
                totalCount = items.size
            )
        } catch (t: Throwable) {
            if (isCancelledFor(task.id) || t is CancellationException) {
                TaskExecutionResult.Cancelled
            } else {
                val code = classifyError(t)
                TaskExecutionResult.Failed(
                    resolvedTitle = task.title,
                    statusText = shortErrorLabel(code),
                    errorCode = code,
                    errorDetails = buildErrorDetails(code, "JSON Backup", t),
                    failedItems = items
                )
            }
        }
    }

    private fun extractPlaylistEntries(taskId: String, url: String): ExtractedSource {
        val processId = "extract_${UUID.randomUUID()}"
        currentProcessId = processId

        return try {
            val request = YoutubeDLRequest(url).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--no-warnings")
            }

            val response = YoutubeDL.getInstance().execute(request, processId)
            val rawOut = response.out.trim()
            val jsonStart = rawOut.indexOf('{')
            if (jsonStart < 0) {
                return if (isCancelledFor(taskId)) {
                    ExtractedSource(null, emptyList())
                } else {
                    ExtractedSource(null, listOf(PlaylistEntry(url, "Track")))
                }
            }

            val json = JSONObject(rawOut.substring(jsonStart))
            val entriesArray = json.optJSONArray("entries")

            if (entriesArray != null && entriesArray.length() > 0) {
                val plTitle = json.optString("title").takeIf { it.isNotBlank() }
                val result = mutableListOf<PlaylistEntry>()
                for (i in 0 until entriesArray.length()) {
                    val item = entriesArray.optJSONObject(i) ?: continue
                    val rawTitle = item.optString("title").trim()
                    if (rawTitle == "[Deleted video]" || rawTitle == "[Private video]") continue

                    val title = rawTitle.ifBlank { "Track ${i + 1}" }
                    var itemUrl = item.optString("webpage_url").ifEmpty { item.optString("url") }

                    if (!itemUrl.startsWith("http")) {
                        val id = item.optString("id").ifEmpty { itemUrl }
                        val ieKey = item.optString("ie_key")
                        if (id.isNotBlank() &&
                            (ieKey.equals("Youtube", ignoreCase = true) || url.contains("youtu", ignoreCase = true))
                        ) {
                            itemUrl = "https://www.youtube.com/watch?v=$id"
                        }
                    }

                    if (itemUrl.startsWith("http")) {
                        result.add(PlaylistEntry(itemUrl, title))
                    }
                }
                ExtractedSource(plTitle, result)
            } else {
                val singleTitle = json.optString("title").ifBlank { "Track" }
                val singleUrl = json.optString("webpage_url").ifEmpty { url }
                ExtractedSource(singleTitle, listOf(PlaylistEntry(singleUrl, singleTitle)))
            }
        } catch (_: Throwable) {
            if (isCancelledFor(taskId)) {
                ExtractedSource(null, emptyList())
            } else {
                ExtractedSource(null, listOf(PlaylistEntry(url, "Track")))
            }
        } finally {
            currentProcessId = null
        }
    }

    private fun downloadSingleItem(
        context: Context,
        taskId: String,
        itemUrl: String,
        fallbackTitle: String,
        targetPlaylistId: String? = null,
        overrideArtist: String? = null,
        overrideTitle: String? = null,
        onProgress: (Float) -> Unit
    ): Result<SavedTrackResult> {
        val trackId = TrackStorage.generateTrackId()
        val tempDir = File(context.cacheDir, "dl_tmp_$trackId").apply { mkdirs() }
        val processId = "dl_$trackId"
        currentProcessId = processId

        return try {
            val request = YoutubeDLRequest(itemUrl).apply {
                addOption(
                    "-f",
                    "bestaudio[protocol!=m3u8_native][protocol!=m3u8][ext=m4a]/bestaudio[protocol!=m3u8_native][protocol!=m3u8]/bestaudio[ext=m4a]/bestaudio/best"
                )
                addOption("-o", "${tempDir.absolutePath}/audio.%(ext)s")
                addOption("--no-playlist")
                addOption("--write-thumbnail")
                addOption("--write-info-json")
                addOption("--no-mtime")
                addOption("--no-warnings")
            }

            YoutubeDL.getInstance().execute(request, processId) { progress, _, _ ->
                if (!isCancelledFor(taskId) && progress >= 0f) {
                    onProgress(progress)
                }
            }

            if (isCancelledFor(taskId)) throw CancellationException("Cancelled")

            val files = tempDir.listFiles()?.toList().orEmpty()
            val audioFile = files.firstOrNull { file ->
                file.isFile &&
                        file.extension.lowercase() in TrackStorage.audioExtensions &&
                        !file.name.endsWith(".part")
            } ?: error("Audio file not found")

            var rawTitle = fallbackTitle
            var uploader = "Unknown"
            var thumbUrl = ""
            var resolvedSourceUrl = itemUrl
            val infoFile = files.firstOrNull { it.name.endsWith(".info.json") }
            if (infoFile != null) {
                runCatching {
                    val infoJson = JSONObject(infoFile.readText())
                    rawTitle = infoJson.optString("title").ifBlank { fallbackTitle }
                    uploader = infoJson.optString("artist")
                        .ifBlank { infoJson.optString("creator") }
                        .ifBlank { infoJson.optString("uploader") }
                        .ifBlank { infoJson.optString("channel") }
                        .ifBlank { "Unknown" }
                    thumbUrl = infoJson.optString("thumbnail")
                    resolvedSourceUrl = infoJson.optString("webpage_url").ifBlank { itemUrl }
                }
            }

            val audioDir = TrackStorage.getTracksDir(context)
            val finalExt = audioFile.extension.lowercase().ifBlank { "m4a" }
            val finalAudioFile = File(audioDir, "$trackId.$finalExt")
            audioFile.copyTo(finalAudioFile, overwrite = true)

            val targetCover = File(audioDir, "$trackId.jpg")
            val thumbFile = files.firstOrNull { it.isFile && it.extension.lowercase() in TrackStorage.imageExtensions }
                ?: if (thumbUrl.isNotBlank()) {
                    File(tempDir, "fallback_thumb").also { downloadFallbackThumbnail(thumbUrl, it) }
                } else null

            val savedCover = if (thumbFile != null && thumbFile.exists()) {
                FileUtils.saveResizedCoverFromFile(thumbFile, targetCover)
            } else {
                null
            }

            val (parsedArtist, parsedTitle) = TrackStorage.parseArtistAndTitle(rawTitle, uploader)
            val artist = overrideArtist?.trim()?.takeIf { it.isNotBlank() } ?: parsedArtist
            val title = overrideTitle?.trim()?.takeIf { it.isNotBlank() } ?: parsedTitle

            LibraryRepository.insertTrackSync(
                context = context,
                id = trackId,
                artist = artist,
                title = title,
                audioFileName = finalAudioFile.name,
                coverFileName = savedCover?.name,
                playlistId = targetPlaylistId,
                sourceUrl = resolvedSourceUrl
            )

            val displayTitle = if (artist.isNotBlank() && artist != "Unknown") {
                "$artist - $title"
            } else {
                title
            }
            Result.success(SavedTrackResult(trackId, finalAudioFile, displayTitle))
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            currentProcessId = null
            tempDir.deleteRecursively()
        }
    }

    private fun downloadFallbackThumbnail(thumbUrl: String, targetFile: File) {
        if (thumbUrl.isBlank()) return
        runCatching {
            val conn = URL(thumbUrl).openConnection().apply {
                setRequestProperty("User-Agent", "Mozilla/5.0")
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            conn.getInputStream().use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }.onFailure {
            Log.e("YtDlpDownloader", "Fallback thumbnail failed: ${it.message}")
            targetFile.delete()
        }
    }

    private fun classifyError(t: Throwable): String {
        val msg = (t.message ?: t.localizedMessage ?: "").lowercase(Locale.ROOT)
        return when {
            t is Error || msg.contains("init") || msg.contains("ffmpeg") || msg.contains("python") ->
                "ERR_CORE"
            msg.contains("unsupported url") || msg.contains("not a valid url") ->
                "ERR_UNSUPPORTED"
            msg.contains("private") || msg.contains("sign in") || msg.contains("age") ||
                    msg.contains("members-only") || msg.contains("403") || msg.contains("401") ||
                    msg.contains("bot") || msg.contains("copyright") || msg.contains("login") ->
                "ERR_PRIVATE"
            msg.contains("404") || msg.contains("unavailable") || msg.contains("not found") ||
                    msg.contains("removed") || msg.contains("deleted") ->
                "ERR_NOT_FOUND"
            msg.contains("timed out") || msg.contains("resolve") || msg.contains("connection") ||
                    msg.contains("network") || msg.contains("urlopen") || msg.contains("http error 5") ||
                    msg.contains("unreachable") || msg.contains("no address") ->
                "ERR_NET"
            else -> "ERR_UNKNOWN"
        }
    }

    private fun shortErrorLabel(code: String): String = when (code) {
        "ERR_NET" -> "Network error"
        "ERR_PRIVATE" -> "Unavailable or private"
        "ERR_NOT_FOUND" -> "Not found"
        "ERR_UNSUPPORTED" -> "Unsupported link"
        "ERR_CORE" -> "Downloader core error"
        else -> "Download failed"
    }

    private fun buildErrorDetails(code: String, source: String, t: Throwable): String {
        val raw = t.message?.trim().orEmpty().ifBlank { t.javaClass.simpleName }
        return "Code: $code\nSource: $source\nDetails: $raw"
    }
}