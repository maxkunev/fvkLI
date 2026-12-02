package com.example.fvkli.service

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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.fvkli.MainActivity
import com.example.fvkli.data.DownloadState
import com.example.fvkli.data.YtDlpDownloader
import com.example.fvkli.models.ImportTrackRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var downloadJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                YtDlpDownloader.cancelDownload()
                downloadJob?.cancel()
                return START_NOT_STICKY
            }

            ACTION_START_IMPORT -> {
                val queuePath = intent.getStringExtra(EXTRA_IMPORT_FILE_PATH)?.trim().orEmpty()
                if (queuePath.isBlank()) {
                    if (!YtDlpDownloader.downloadState.value.isLoading) stopSelf()
                    return START_NOT_STICKY
                }
                if (downloadJob?.isActive == true) {
                    runCatching { File(queuePath).delete() }
                    return START_NOT_STICKY
                }

                startForegroundWithNotification(
                    YtDlpDownloader.downloadState.value.copy(
                        isLoading = true,
                        statusText = "Preparing import..."
                    )
                )
                observeDownloadState()

                downloadJob = serviceScope.launch {
                    try {
                        val items = withContext(Dispatchers.IO) {
                            readAndDeleteImportQueue(queuePath)
                        }
                        if (items.isEmpty()) return@launch

                        val result = YtDlpDownloader.downloadImportBatch(this@DownloadService, items)
                        result.onSuccess { summary ->
                            showCompletionNotification(summary)
                        }
                    } finally {
                        observerJob?.cancel()
                        ServiceCompat.stopForeground(
                            this@DownloadService,
                            ServiceCompat.STOP_FOREGROUND_REMOVE
                        )
                        stopSelf()
                    }
                }
            }

            ACTION_START -> {
                val url = intent.getStringExtra(EXTRA_URL)?.trim().orEmpty()
                val targetPlaylistId = intent.getStringExtra(EXTRA_PLAYLIST_ID)?.takeIf { it.isNotBlank() }
                if (url.isBlank()) {
                    if (!YtDlpDownloader.downloadState.value.isLoading) stopSelf()
                    return START_NOT_STICKY
                }
                if (downloadJob?.isActive == true) {
                    return START_NOT_STICKY
                }

                startForegroundWithNotification(
                    YtDlpDownloader.downloadState.value.copy(
                        isLoading = true,
                        statusText = "Fetching info..."
                    )
                )
                observeDownloadState()

                downloadJob = serviceScope.launch {
                    try {
                        val result = YtDlpDownloader.downloadAudio(
                            context = this@DownloadService,
                            url = url,
                            targetPlaylistId = targetPlaylistId
                        )
                        result.onSuccess { summary ->
                            showCompletionNotification(summary)
                        }
                    } finally {
                        observerJob?.cancel()
                        ServiceCompat.stopForeground(
                            this@DownloadService,
                            ServiceCompat.STOP_FOREGROUND_REMOVE
                        )
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun readAndDeleteImportQueue(path: String): List<ImportTrackRequest> {
        val file = File(path)
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText())
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val url = obj.optString("url").trim()
                    if (url.isBlank()) continue
                    add(
                        ImportTrackRequest(
                            url = url,
                            artist = obj.optString("artist"),
                            title = obj.optString("title"),
                            playlistName = obj.optString("playlistName").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e("DownloadService", "Failed to read import queue file", e)
            emptyList()
        } finally {
            runCatching { file.delete() }
        }
    }

    private fun observeDownloadState() {
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            var lastNotifyTime = 0L
            var lastStatus = ""
            var lastCount = -1

            YtDlpDownloader.downloadState.collect { state ->
                if (!state.isLoading) return@collect
                val now = SystemClock.elapsedRealtime()
                val importantChange = state.statusText != lastStatus || state.downloadedCount != lastCount

                if (importantChange || now - lastNotifyTime >= 400L) {
                    lastNotifyTime = now
                    lastStatus = state.statusText
                    lastCount = state.downloadedCount
                    val manager = getSystemService(NotificationManager::class.java)
                    manager.notify(NOTIFICATION_ID, buildProgressNotification(state))
                }
            }
        }
    }

    private fun startForegroundWithNotification(state: DownloadState) {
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

    private fun buildProgressNotification(state: DownloadState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cancelIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = if (state.totalCount > 1) {
            "Downloading (${state.currentIndex}/${state.totalCount})"
        } else {
            "Downloading audio"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(state.statusText.ifBlank { "Preparing..." })
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Cancel", cancelPendingIntent)

        val p = state.progress
        if (p == null) {
            builder.setProgress(100, 0, true)
        } else {
            builder.setProgress(100, (p * 100).toInt().coerceIn(0, 100), false)
        }

        return builder.build()
    }

    private fun showCompletionNotification(summary: String) {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            2,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Download complete")
            .setContentText(summary)
            .setContentIntent(contentPendingIntent)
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
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "fvkli_downloads"
        private const val NOTIFICATION_ID = 2001
        private const val COMPLETION_NOTIFICATION_ID = 2002

        const val ACTION_START = "io.github.maxkunev.fvkli.action.START_DOWNLOAD"
        const val ACTION_CANCEL = "io.github.maxkunev.fvkli.action.CANCEL_DOWNLOAD"
        const val ACTION_START_IMPORT = "io.github.maxkunev.fvkli.action.START_IMPORT"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_PLAYLIST_ID = "extra_playlist_id"
        const val EXTRA_IMPORT_FILE_PATH = "extra_import_file_path"

        suspend fun startImport(context: Context, items: List<ImportTrackRequest>): Boolean {
            if (items.isEmpty()) return false
            val queueFile = withContext(Dispatchers.IO) {
                runCatching {
                    val array = JSONArray()
                    items.forEach { item ->
                        array.put(
                            JSONObject().apply {
                                put("url", item.url)
                                put("artist", item.artist)
                                put("title", item.title)
                                item.playlistName?.let { put("playlistName", it) }
                            }
                        )
                    }
                    File(context.cacheDir, "import_queue_${System.currentTimeMillis()}.json").apply {
                        writeText(array.toString())
                    }
                }.onFailure {
                    Log.e("DownloadService", "Failed to write import queue file", it)
                }.getOrNull()
            } ?: return false

            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_IMPORT
                putExtra(EXTRA_IMPORT_FILE_PATH, queueFile.absolutePath)
            }
            ContextCompat.startForegroundService(context, intent)
            return true
        }

        fun start(context: Context, url: String, targetPlaylistId: String? = null) {
            val cleanUrl = url.trim()
            if (cleanUrl.isBlank()) return
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_URL, cleanUrl)
                targetPlaylistId?.takeIf { it.isNotBlank() }?.let {
                    putExtra(EXTRA_PLAYLIST_ID, it)
                }
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            YtDlpDownloader.cancelDownload()
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL
            }
            runCatching { context.startService(intent) }
        }
    }
}