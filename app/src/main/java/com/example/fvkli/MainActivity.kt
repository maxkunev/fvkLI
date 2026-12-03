package com.example.fvkli

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.fvkli.core.util.UrlUtils
import com.example.fvkli.player.AudioPlayer
import com.example.fvkli.service.DownloadService
import com.example.fvkli.ui.AppRoot
import com.example.fvkli.ui.theme.FvkLITheme

class MainActivity : ComponentActivity() {
    private var sharedUrlEvent by mutableStateOf<Pair<String, Long>?>(null)
    private var openDownloadsEvent by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AudioPlayer.connect(applicationContext)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        setContent {
            FvkLITheme {
                AppRoot(
                    sharedUrlEvent = sharedUrlEvent,
                    openDownloadsEvent = openDownloadsEvent
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        if (intent.getBooleanExtra(DownloadService.EXTRA_OPEN_DOWNLOADS, false)) {
            intent.removeExtra(DownloadService.EXTRA_OPEN_DOWNLOADS)
            openDownloadsEvent = System.currentTimeMillis()
            return
        }

        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val rawText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (rawText.isNotBlank()) {
                val cleanUrl = UrlUtils.extractUrlFromText(rawText)
                sharedUrlEvent = cleanUrl to System.currentTimeMillis()
            }
        }
    }
}