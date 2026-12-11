package io.github.maxkunev.fvkli.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.maxkunev.fvkli.MainActivity
import io.github.maxkunev.fvkli.data.DownloadQueueManager
import io.github.maxkunev.fvkli.data.TaskExecutionResult
import io.github.maxkunev.fvkli.data.YtDlpDownloader
import io.github.maxkunev.fvkli.models.DownloadQueueState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.maxkunev.fvkli.R

class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var workerJob: Job? = null
    private var observerJob: Job? = null

    @Volatile
    private var currentRunningTaskId: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_ALL -> {
                serviceScope.launch {
                    DownloadQueueManager.cancelAllActive(applicationContext)
                }
                return START_NOT_STICKY
            }

            ACTION_ENSURE_RUNNING, null -> {
                startForegroundWithNotification(DownloadQueueManager.state.value)
                startWorkerIfNeeded()
            }
        }
        return START_NOT_STICKY
    }

    private fun startWorkerIfNeeded() {
        if (workerJob?.isActive == true) return

        observeQueueState()

        workerJob = serviceScope.launch {
            var completedInSession = 0
            var failedInSession = 0

            try {
                DownloadQueueManager.initialize(applicationContext)

                while (true) {
                    val nextTask = withContext(Dispatchers.IO) {
                        DownloadQueueManager.claimNextQueuedTask(applicationContext)
                    } ?: break

                    currentRunningTaskId = nextTask.id
                    val result = try {
                        YtDlpDownloader.executeTask(
                            context = applicationContext,
                            task = nextTask,
                            onProgress = { title, statusText, progress, currentIdx, totalCount, downloadedCount ->
                                DownloadQueueManager.updateRunningProgress(
                                    taskId = nextTask.id,
                                    title = title,
                                    statusText = statusText,
                                    progress = progress,
                                    currentIndex = currentIdx,
                                    totalCount = totalCount,
                                    downloadedCount = downloadedCount
                                )
                            },
                            onTrackSaved = {
                                DownloadQueueManager.notifyLibraryUpdated()
                            }
                        )
                    } finally {
                        if (currentRunningTaskId == nextTask.id) {
                            currentRunningTaskId = null
                        }
                    }

                    withContext(Dispatchers.IO) {
                        DownloadQueueManager.finishTask(applicationContext, nextTask.id, result)
                    }

                    when (result) {
                        is TaskExecutionResult.Completed -> completedInSession++
                        is TaskExecutionResult.Failed -> failedInSession++
                        TaskExecutionResult.Cancelled -> Unit
                    }
                }

                if (completedInSession > 0 || failedInSession > 0) {
                    showCompletionNotification(completedInSession, failedInSession)
                }
            } finally {
                observerJob?.cancel()
                observerJob = null
                workerJob = null
                ServiceCompat.stopForeground(
                    this@DownloadService,
                    ServiceCompat.STOP_FOREGROUND_REMOVE
                )
                stopSelf()
            }
        }
    }

    private fun observeQueueState() {
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            var lastNotifyTime = 0L
            var lastTaskId: String? = null
            var lastStatus = ""
            var lastActiveCount = -1

            DownloadQueueManager.state.collect { state ->
                if (!state.isDownloading) return@collect
                val active = state.activeTask
                val now = SystemClock.elapsedRealtime()
                val importantChange = active?.id != lastTaskId ||
                        active?.statusText != lastStatus ||
                        state.activeAndQueuedCount != lastActiveCount

                if (importantChange || now - lastNotifyTime >= 400L) {
                    lastNotifyTime = now
                    lastTaskId = active?.id
                    lastStatus = active?.statusText.orEmpty()
                    lastActiveCount = state.activeAndQueuedCount
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, buildProgressNotification(state))
                }
            }
        }
    }

    private fun startForegroundWithNotification(state: DownloadQueueState) {
        val notification = buildProgressNotification(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun openDownloadsPendingIntent(requestCode: Int): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DOWNLOADS, true)
        }
        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun buildProgressNotification(state: DownloadQueueState): Notification {
        val active = state.activeTask
        val queuedCount = state.activeAndQueuedCount

        val cancelIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL_ALL
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = when {
            active == null -> "Preparing downloads..."
            queuedCount > 1 -> "Downloading (${queuedCount} in queue)"
            active.totalCount > 1 -> "Downloading (${active.currentIndex}/${active.totalCount})"
            else -> "Downloading audio"
        }

        val subtitle = active?.let {
            if (it.statusText.isNotBlank()) it.statusText else it.title
        } ?: "Starting..."

        val cancelLabel = if (queuedCount > 1) "Cancel all" else "Cancel"

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fvkli)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openDownloadsPendingIntent(0))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, cancelLabel, cancelPendingIntent)

        val p = active?.progress
        if (p == null) {
            builder.setProgress(100, 0, true)
        } else {
            builder.setProgress(100, (p * 100).toInt().coerceIn(0, 100), false)
        }

        return builder.build()
    }

    private fun showCompletionNotification(completed: Int, failed: Int) {
        val title = if (failed > 0) "Downloads finished with errors" else "Downloads complete"
        val summary = buildList {
            if (completed > 0) add("$completed completed")
            if (failed > 0) add("$failed failed")
        }.joinToString(" • ")

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(
                if (failed > 0) android.R.drawable.stat_notify_error
                else R.drawable.ic_stat_fvkli
            )
            .setContentTitle(title)
            .setContentText(summary)
            .setContentIntent(openDownloadsPendingIntent(2))
            .setAutoCancel(true)
            .build()

        getSystemService(NotificationManager::class.java)
            .notify(COMPLETION_NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background audio and playlist downloads"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        val activeId = currentRunningTaskId ?: DownloadQueueManager.state.value.activeTask?.id
        activeId?.let { YtDlpDownloader.cancelTask(it) }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "fvkli_downloads"
        private const val NOTIFICATION_ID = 2001
        private const val COMPLETION_NOTIFICATION_ID = 2002

        const val ACTION_ENSURE_RUNNING = "io.github.maxkunev.fvkli.action.ENSURE_DOWNLOADS"
        const val ACTION_CANCEL_ALL = "io.github.maxkunev.fvkli.action.CANCEL_ALL_DOWNLOADS"
        const val EXTRA_OPEN_DOWNLOADS = "extra_open_downloads"

        fun ensureRunning(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_ENSURE_RUNNING
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}