package io.github.maxkunev.fvkli.models

enum class DownloadTaskKind {
    URL,
    JSON_IMPORT
}

enum class DownloadTaskStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED
}

data class DownloadTask(
    val id: String,
    val kind: DownloadTaskKind,
    val sourceUrl: String = "",
    val title: String,
    val targetPlaylistId: String? = null,
    val targetPlaylistName: String? = null,
    val status: DownloadTaskStatus = DownloadTaskStatus.QUEUED,
    val statusText: String = "Queued",
    val progress: Float? = null,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val downloadedCount: Int = 0,
    val errorCode: String? = null,
    val errorDetails: String? = null,
    val pendingItems: List<ImportTrackRequest> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class DownloadQueueState(
    val tasks: List<DownloadTask> = emptyList(),
    val libraryUpdateTick: Int = 0
) {
    val activeTask: DownloadTask?
        get() = tasks.firstOrNull { it.status == DownloadTaskStatus.RUNNING }

    val activeAndQueuedCount: Int
        get() = tasks.count {
            it.status == DownloadTaskStatus.RUNNING || it.status == DownloadTaskStatus.QUEUED
        }

    val failedCount: Int
        get() = tasks.count { it.status == DownloadTaskStatus.FAILED }

    val completedCount: Int
        get() = tasks.count { it.status == DownloadTaskStatus.COMPLETED }

    val isDownloading: Boolean
        get() = activeAndQueuedCount > 0
}

sealed interface EnqueueResult {
    data class Enqueued(val task: DownloadTask) : EnqueueResult
    data object AlreadyInLibrary : EnqueueResult
    data object AlreadyInQueue : EnqueueResult
    data object QueueFull : EnqueueResult
    data object Empty : EnqueueResult
}