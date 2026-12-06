package com.example.fvkli.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.fvkli.MainActivity
import com.example.fvkli.R
import com.example.fvkli.data.UserPreferences

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    private var audioProcessor: FvkAudioProcessor? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .build()
            .apply {
                setSmallIcon(R.drawable.logo_li_no_bg)
            }
        setMediaNotificationProvider(notificationProvider)

        val prefs = UserPreferences(this)
        val repeatOne = prefs.repeatOneEnabled
        val shuffle = !repeatOne && prefs.shuffleEnabled

        val processor = FvkAudioProcessor()
        audioProcessor = processor
        FvkAudioEngine.attachProcessor(processor)
        FvkAudioEngine.setSmartNormalizationEnabled(this, prefs.smartNormalization)

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(false)
                    .setAudioProcessorChain(FvkAudioProcessorChain(processor))
                    .build()
            }
        }

        val player = ExoPlayer.Builder(this, renderersFactory).build().apply {
            repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
            shuffleModeEnabled = shuffle
            addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val id = mediaItem?.mediaId ?: return
                    val effects = FvkAudioEngine.getTrackEffects(id)
                    playbackParameters = PlaybackParameters(effects.speed, effects.effectivePitch)
                    val nextId = nextMediaItemIndex
                        .takeIf { it in 0 until mediaItemCount }
                        ?.let { getMediaItemAt(it).mediaId }
                    FvkAudioEngine.applyEffectsForTrack(
                        context = applicationContext,
                        trackId = id,
                        effects = effects,
                        nextTrackId = nextId
                    )
                }
            })
        }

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
        audioProcessor?.let { FvkAudioEngine.detachProcessor(it) }
        audioProcessor = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}