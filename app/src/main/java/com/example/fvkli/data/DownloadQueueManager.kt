package com.example.fvkli.data

import android.content.Context
import com.example.fvkli.core.util.UrlUtils
import com.example.fvkli.models.DownloadQueueState
import com.example.fvkli.models.DownloadTask
import com.example.fvkli.models.DownloadTaskKind
import com.example.fvkli.models.DownloadTaskStatus
import com.example.fvkli.models.EnqueueResult
import com.example.fvkli.models.ImportTrackRequest
import com.example.fvkli.service.DownloadService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.UUID

object DownloadQueueManager {

    private val lock = Any()
    private val persistLock = Any()

    @Volatile
    private var loaded = false

    private val _state = MutableStateFlow(DownloadQueueState())
    val state: StateFlow<DownloadQueueState> = _state.asStateFlow()

    suspend fun initialize(context: Context) {
        if (loaded) return
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            val (tasks, needsSave) = synchronized(lock) {
                if (loaded) return@synchronized null to false
                val res = DownloadHistoryStorage.loadSync(appContext)
                _state.update { it.copy(tasks = res.first) }
                loaded = true
                res
            }
            if (tasks != null && needsSave) {
                persistSync(appContext, tasks)
            }
        }
    }

    fun activeQueuedUrlKeys(): Set<String> {
        return _state.value.tasks
            .filter {
                it.status == DownloadTaskStatus.QUEUED || it.status == DownloadTaskStatus.RUNNING
            }
            .flatMap { task ->
                buildList {
                    UrlUtils.normalizeSourceUrl(task.sourceUrl)?.let { add(it) }
                    task.pendingItems.forEach { item ->
                        UrlUtils.normalizeSourceUrl(item.url)?.let { add(it) }
                    }
                }
            }
            .toSet()
    }

    suspend fun enqueueUrl(
        context: Context,
        rawUrl: String,
        targetPlaylistId: String? = null,
        targetPlaylistName: String? = null
    ): EnqueueResult {
        val appContext = context.applicationContext
        initialize(appContext)

        val cleanUrl = UrlUtils.extractUrlFromText(rawUrl).trim()
        if (!UrlUtils.isValidHttpUrl(cleanUrl)) return EnqueueResult.Empty

        val isPlaylist = UrlUtils.isLikelyPlaylistUrl(cleanUrl)
        val dedupeKey = UrlUtils.queueDedupeKey(cleanUrl)

        if (!isPlaylist) {
            val normKey = UrlUtils.normalizeSourceUrl(cleanUrl)
            val existsInLibrary = withContext(Dispatchers.IO) {
                normKey != null && TrackStorage.loadTracksSync(appContext).any {
                    UrlUtils.normalizeSourceUrl(it.sourceUrl) == normKey
                }
            }
            if (existsInLibrary) return EnqueueResult.AlreadyInLibrary
        }

        val (result, snapshotToSave) = synchronized(lock) {
            val current = _state.value.tasks
            if (dedupeKey != null) {
                val alreadyQueued = current.any { task ->
                    (task.status == DownloadTaskStatus.QUEUED || task.status == DownloadTaskStatus.RUNNING) &&
                            task.kind == DownloadTaskKind.URL &&
                            UrlUtils.queueDedupeKey(task.sourceUrl) == dedupeKey
                }
                if (alreadyQueued) return@synchronized EnqueueResult.AlreadyInQueue to null
            }

            val trimmedList = makeRoomForOne(current)
                ?: return@synchronized EnqueueResult.QueueFull to null

            val now = System.currentTimeMillis()
            val task = DownloadTask(
                id = UUID.randomUUID().toString(),
                kind = DownloadTaskKind.URL,
                sourceUrl = cleanUrl,
                title = cleanUrl,
                targetPlaylistId = targetPlaylistId?.takeIf { it.isNotBlank() },
                targetPlaylistName = targetPlaylistName?.takeIf { it.isNotBlank() },
                status = DownloadTaskStatus.QUEUED,
                statusText = "Queued",
                createdAt = now,
                updatedAt = now
            )
            val updated = trimmedList + task
            _state.update { it.copy(tasks = updated) }
            EnqueueResult.Enqueued(task) to updated
        }

        if (snapshotToSave != null) {
            withContext(Dispatchers.IO) { persistSync(appContext, snapshotToSave) }
            DownloadService.ensureRunning(appContext)
        }
        return result
    }

    suspend fun enqueueImportBatch(
        context: Context,
        items: List<ImportTrackRequest>
    ): EnqueueResult {
        val appContext = context.applicationContext
        initialize(appContext)
        if (items.isEmpty()) return EnqueueResult.Empty

        val (result, snapshotToSave) = synchronized(lock) {
            val trimmedList = makeRoomForOne(_state.value.tasks)
                ?: return@synchronized EnqueueResult.QueueFull to null

            val now = System.currentTimeMillis()
            val trackWord = if (items.size == 1) "track" else "tracks"
            val task = DownloadTask(
                id = UUID.randomUUID().toString(),
                kind = DownloadTaskKind.JSON_IMPORT,
                title = "JSON Backup (${items.size} $trackWord)",
                status = DownloadTaskStatus.QUEUED,
                statusText = "Queued",
                totalCount = items.size,
                pendingItems = items,
                createdAt = now,
                updatedAt = now
            )
            val updated = trimmedList + task
            _state.update { it.copy(tasks = updated) }
            EnqueueResult.Enqueued(task) to updated
        }

        if (snapshotToSave != null) {
            withContext(Dispatchers.IO) { persistSync(appContext, snapshotToSave) }
            DownloadService.ensureRunning(appContext)
        }
        return result
    }

    suspend fun retryTask(context: Context, taskId: String) {
        val appContext = context.applicationContext
        initialize(appContext)

        val snapshotToSave = synchronized(lock) {
            var changed = false
            val now = System.currentTimeMillis()
            val updated = _state.value.tasks.map { task ->
                if (task.id == taskId && task.status == DownloadTaskStatus.FAILED) {
                    changed = true
                    task.copy(
                        status = DownloadTaskStatus.QUEUED,
                        statusText = "Queued",
                        progress = null,
                        currentIndex = 0,
                        errorCode = null,
                        errorDetails = null,
                        createdAt = now,
                        updatedAt = now
                    )
                } else {
                    task
                }
            }
            if (!changed) return@synchronized null
            _state.update { it.copy(tasks = updated) }
            updated
        }

        if (snapshotToSave != null) {
            withContext(Dispatchers.IO) { persistSync(appContext, snapshotToSave) }
            DownloadService.ensureRunning(appContext)
        }
    }

    suspend fun cancelOrRemoveTask(context: Context, taskId: String) {
        val appContext = context.applicationContext
        initialize(appContext)

        var wasRunning = false
        val snapshotToSave = synchronized(lock) {
            val target = _state.value.tasks.find { it.id == taskId } ?: return@synchronized null
            wasRunning = target.status == DownloadTaskStatus.RUNNING
            val updated = _state.value.tasks.filterNot { it.id == taskId }
            _state.update { it.copy(tasks = updated) }
            updated
        }

        if (wasRunning) {
            YtDlpDownloader.cancelTask(taskId)
        }
        if (snapshotToSave != null) {
            withContext(Dispatchers.IO) { persistSync(appContext, snapshotToSave) }
        }
    }

    suspend fun cancelAllActive(context: Context) {
        val appContext = context.applicationContext
        initialize(appContext)

        var runningId: String? = null
        val snapshotToSave = synchronized(lock) {
            val current = _state.value.tasks
            runningId = current.firstOrNull { it.status == DownloadTaskStatus.RUNNING }?.id
            val updated = current.filterNot {
                it.status == DownloadTaskStatus.RUNNING || it.status == DownloadTaskStatus.QUEUED
            }
            if (updated.size == current.size) return@synchronized null
            _state.update { it.copy(tasks = updated) }
            updated
        }

        runningId?.let { YtDlpDownloader.cancelTask(it) }
        if (snapshotToSave != null) {
            withContext(Dispatchers.IO) { persistSync(appContext, snapshotToSave) }
        }
    }

    suspend fun clearCompleted(context: Context) {
        val appContext = context.applicationContext
        initialize(appContext)

        val snapshotToSave = synchronized(lock) {
            val current = _state.value.tasks
            val updated = current.filterNot { it.status == DownloadTaskStatus.COMPLETED }
            if (updated.size == current.size) return@synchronized null
            _state.update { it.copy(tasks = updated) }
            updated
        }

        if (snapshotToSave != null) {
            withContext(Dispatchers.IO) { persistSync(appContext, snapshotToSave) }
        }
    }

    // --- Методы для DownloadService ---

    internal fun claimNextQueuedTask(context: Context): DownloadTask? {
        val (claimed, snapshot) = synchronized(lock) {
            val current = _state.value.tasks
            if (current.any { it.status == DownloadTaskStatus.RUNNING }) {
                return@synchronized null to null
            }
            val next = current
                .filter { it.status == DownloadTaskStatus.QUEUED }
                .minByOrNull { it.createdAt }
                ?: return@synchronized null to null

            val running = next.copy(
                status = DownloadTaskStatus.RUNNING,
                statusText = "Starting...",
                progress = null,
                updatedAt = System.currentTimeMillis()
            )
            val updated = current.map { if (it.id == next.id) running else it }
            _state.update { it.copy(tasks = updated) }
            running to updated
        }

        if (snapshot != null) {
            persistSync(context.applicationContext, snapshot)
        }
        return claimed
    }

    internal fun updateRunningProgress(
        taskId: String,
        title: String?,
        statusText: String,
        progress: Float?,
        currentIndex: Int,
        totalCount: Int,
        downloadedCount: Int
    ) {
        synchronized(lock) {
            val current = _state.value.tasks
            val updated = current.map { task ->
                if (task.id == taskId && task.status == DownloadTaskStatus.RUNNING) {
                    task.copy(
                        title = title ?: task.title,
                        statusText = statusText,
                        progress = progress,
                        currentIndex = currentIndex,
                        totalCount = totalCount,
                        downloadedCount = downloadedCount
                    )
                } else {
                    task
                }
            }
            _state.update { it.copy(tasks = updated) }
        }
    }

    internal fun notifyLibraryUpdated() {
        _state.update { it.copy(libraryUpdateTick = it.libraryUpdateTick + 1) }
    }

    internal fun detachMissingPlaylistsSync(context: Context, validPlaylistIds: Set<String>) {
        if (!loaded) return
        val snapshot = synchronized(lock) {
            var changed = false
            val updated = _state.value.tasks.map { task ->
                val isPending = task.status == DownloadTaskStatus.QUEUED ||
                        task.status == DownloadTaskStatus.RUNNING
                if (isPending && task.targetPlaylistId != null && task.targetPlaylistId !in validPlaylistIds) {
                    changed = true
                    task.copy(targetPlaylistId = null, targetPlaylistName = null)
                } else {
                    task
                }
            }
            if (!changed) return@synchronized null
            _state.update { it.copy(tasks = updated) }
            updated
        }
        if (snapshot != null) {
            persistSync(context.applicationContext, snapshot)
        }
    }
    internal fun finishTask(context: Context, taskId: String, result: TaskExecutionResult) {
        val snapshot = synchronized(lock) {
            val current = _state.value.tasks
            val exists = current.any { it.id == taskId }
            if (!exists) return@synchronized null

            val now = System.currentTimeMillis()
            val updated = when (result) {
                TaskExecutionResult.Cancelled -> current.filterNot { it.id == taskId }

                is TaskExecutionResult.Completed -> current.map { task ->
                    if (task.id != taskId) task
                    else task.copy(
                        title = result.resolvedTitle,
                        status = DownloadTaskStatus.COMPLETED,
                        statusText = result.summary,
                        progress = null,
                        currentIndex = 0,
                        totalCount = result.totalCount,
                        downloadedCount = result.downloadedCount,
                        errorCode = null,
                        errorDetails = null,
                        pendingItems = emptyList(),
                        updatedAt = now
                    )
                }

                is TaskExecutionResult.Failed -> current.map { task ->
                    if (task.id != taskId) task
                    else task.copy(
                        title = result.resolvedTitle,
                        status = DownloadTaskStatus.FAILED,
                        statusText = result.statusText,
                        progress = null,
                        currentIndex = 0,
                        totalCount = result.totalCount.takeIf { it > 0 } ?: task.totalCount,
                        downloadedCount = result.downloadedCount,
                        errorCode = result.errorCode,
                        errorDetails = result.errorDetails,
                        pendingItems = result.failedItems,
                        updatedAt = now
                    )
                }
            }

            _state.update {
                it.copy(
                    tasks = updated,
                    libraryUpdateTick = it.libraryUpdateTick + 1
                )
            }
            updated
        }

        if (snapshot != null) {
            persistSync(context.applicationContext, snapshot)
        }
    }

    private fun makeRoomForOne(tasks: List<DownloadTask>): List<DownloadTask>? {
        if (tasks.size < DownloadHistoryStorage.MAX_ITEMS) return tasks
        val oldestCompleted = tasks
            .filter { it.status == DownloadTaskStatus.COMPLETED }
            .minByOrNull { it.updatedAt }
            ?: return null
        return tasks.filterNot { it.id == oldestCompleted.id }
    }

    private fun persistSync(context: Context, tasks: List<DownloadTask>) {
        synchronized(persistLock) {
            DownloadHistoryStorage.saveSync(context, tasks)
        }
    }
}