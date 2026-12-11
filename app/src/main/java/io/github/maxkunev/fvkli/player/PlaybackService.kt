package io.github.maxkunev.fvkli.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import io.github.maxkunev.fvkli.MainActivity
import io.github.maxkunev.fvkli.R
import io.github.maxkunev.fvkli.data.UserPreferences

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    private var dualDeckPlayer: DualDeckPlayer? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_stat_fvkli)
            }
        setMediaNotificationProvider(notificationProvider)

        val prefs = UserPreferences(this)
        FvkAudioEngine.setSmartNormalizationEnabled(this, prefs.smartNormalization)

        val player = DualDeckPlayer.create(
            context = applicationContext,
            userPrefs = prefs
        )
        dualDeckPlayer = player

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    @OptIn(UnstableApi::class)
    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        dualDeckPlayer?.release()
        dualDeckPlayer = null
        super.onDestroy()
    }
}