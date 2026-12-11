package io.github.maxkunev.fvkli

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.maxkunev.fvkli.core.util.UrlUtils
import io.github.maxkunev.fvkli.player.AudioPlayer
import io.github.maxkunev.fvkli.service.DownloadService
import io.github.maxkunev.fvkli.ui.AppRoot
import io.github.maxkunev.fvkli.ui.theme.FvkLITheme
import io.github.maxkunev.fvkli.player.ProximityEarController
import android.media.AudioManager
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.lifecycleScope
import io.github.maxkunev.fvkli.core.video.TrackVideoExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
class MainActivity : ComponentActivity() {
    private var sharedUrlEvent by mutableStateOf<Pair<String, Long>?>(null)
    private var openDownloadsEvent by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AudioPlayer.connect(applicationContext)
        ProximityEarController.init(applicationContext)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        if (savedInstanceState == null) {
            lifecycleScope.launch(Dispatchers.IO) {
                TrackVideoExporter.clearAllExports(applicationContext)
            }
            handleIncomingIntent(intent)
        }

        setContent {
            val earRoutingActive by ProximityEarController.earpieceRoutingActive.collectAsState()
            LaunchedEffect(earRoutingActive) {
                volumeControlStream = if (earRoutingActive) {
                    AudioManager.STREAM_VOICE_CALL
                } else {
                    AudioManager.USE_DEFAULT_STREAM_TYPE
                }
            }
            FvkLITheme {
                AppRoot(
                    sharedUrlEvent = sharedUrlEvent,
                    openDownloadsEvent = openDownloadsEvent
                )
            }
        }
    }
    override fun onStart() {
        super.onStart()
        AudioPlayer.connect(applicationContext)
        ProximityEarController.onAppForegrounded()
    }

    override fun onStop() {
        ProximityEarController.onAppBackgrounded()
        super.onStop()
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