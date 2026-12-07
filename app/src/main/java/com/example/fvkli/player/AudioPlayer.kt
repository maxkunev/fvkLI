package com.example.fvkli.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.fvkli.data.UserPreferences
import com.example.fvkli.models.Track
import com.example.fvkli.models.TrackAudioEffects
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.roundToInt

data class PlaybackState(
    val isConnected: Boolean = false,
    val currentTrackId: String? = null,
    val isPlaying: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatOneEnabled: Boolean = false,
    val audioEffects: TrackAudioEffects = TrackAudioEffects(),
    val previousTrackId: String? = null,
    val nextTrackId: String? = null
) {
    val playbackSpeed: Float
        get() = audioEffects.speed
}

@OptIn(UnstableApi::class)
object AudioPlayer {
    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 4.0f
    private const val NEAR_END_THRESHOLD_MS = 10_000L

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var userPrefs: UserPreferences? = null
    private var appContext: Context? = null


    private val trackEffects = mutableMapOf<String, TrackAudioEffects>()
    private var wasPlaying = false

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    fun sanitizeSpeed(speed: Float): Float {
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        return (clamped * 20f).roundToInt() / 20f
    }

    fun sanitizeEffects(effects: TrackAudioEffects): TrackAudioEffects {
        return effects.copy(speed = sanitizeSpeed(effects.speed))
    }

    private fun applyEffectsToPlayer(
        ctrl: MediaController,
        trackId: String,
        effects: TrackAudioEffects
    ) {
        val clean = sanitizeEffects(effects)
        ctrl.setPlaybackParameters(PlaybackParameters(clean.speed, clean.effectivePitch))
        FvkAudioEngine.applyEffectsForTrack(
            context = appContext,
            trackId = trackId,
            effects = clean
        )
    }

    fun setSmartNormalizationEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        FvkAudioEngine.setSmartNormalizationEnabled(appContext, enabled)
    }

    fun connect(context: Context) {
        val appContext = context.applicationContext
        this.appContext = appContext
        if (userPrefs == null) {
            userPrefs = UserPreferences(appContext)
        }
        FvkAudioEngine.setSmartNormalizationEnabled(appContext, userPrefs?.smartNormalization ?: false)
        if (controller != null || controllerFuture != null) return

        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future

        future.addListener({
            runCatching { future.get() }
                .onSuccess { ctrl ->
                    controller = ctrl
                    applySavedModesToController(ctrl)
                    wasPlaying = ctrl.isPlaying

                    val activeId = ctrl.currentMediaItem?.mediaId
                    val activeEffects = activeId?.let { trackEffects[it] }
                        ?: TrackAudioEffects(speed = sanitizeSpeed(ctrl.playbackParameters.speed))
                    if (activeId != null) {
                        applyEffectsToPlayer(ctrl, activeId, activeEffects)
                    }

                    refreshStateFromController(ctrl, overrideEffects = activeEffects)

                    ctrl.addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(playing: Boolean) {
                            if (wasPlaying && !playing) {
                                persistPausePosition(ctrl)
                            }
                            wasPlaying = playing
                            refreshStateFromController(ctrl)
                        }

                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            val newId = mediaItem?.mediaId
                            val prevId = _playbackState.value.currentTrackId

                            if (newId != null && newId != prevId &&
                                reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK &&
                                ctrl.repeatMode == Player.REPEAT_MODE_ONE
                            ) {
                                disableRepeatOneInternal(ctrl)
                            }

                            if (newId != null) {
                                userPrefs?.lastTrackId = newId
                                userPrefs?.lastPositionMs = 0L

                                val nextEffects = trackEffects[newId] ?: TrackAudioEffects()
                                applyEffectsToPlayer(ctrl, newId, nextEffects)
                                refreshStateFromController(
                                    ctrl,
                                    overrideTrackId = newId,
                                    overrideEffects = nextEffects
                                )
                            } else {
                                FvkAudioEngine.resetDsp()
                                refreshStateFromController(
                                    ctrl,
                                    overrideTrackId = null,
                                    overrideEffects = TrackAudioEffects()
                                )
                            }
                        }

                        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                            refreshStateFromController(ctrl)
                        }

                        override fun onRepeatModeChanged(repeatMode: Int) {
                            refreshStateFromController(ctrl)
                        }

                        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                            refreshStateFromController(ctrl)
                        }
                    })
                }
                .onFailure { err ->
                    Log.e("AudioPlayer", "Failed to connect MediaController", err)
                    controllerFuture = null
                }
        }, ContextCompat.getMainExecutor(appContext))
    }

    fun release() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        wasPlaying = false
        _playbackState.value = PlaybackState()
    }

    fun syncTrackEffects(tracks: List<Track>) {
        trackEffects.clear()
        tracks.forEach { track ->
            trackEffects[track.id] = sanitizeEffects(track.audioEffects)
        }
        FvkAudioEngine.syncTrackEffects(tracks)

        val ctrl = controller ?: return
        val curId = ctrl.currentMediaItem?.mediaId ?: return
        val curEffects = trackEffects[curId] ?: TrackAudioEffects()
        val params = ctrl.playbackParameters
        val paramsDiffer = abs(params.speed - curEffects.speed) > 0.01f ||
                abs(params.pitch - curEffects.effectivePitch) > 0.01f
        if (paramsDiffer || _playbackState.value.audioEffects != curEffects) {
            applyEffectsToPlayer(ctrl, curId, curEffects)
            _playbackState.update { it.copy(audioEffects = curEffects) }
        }
    }

    private fun applySavedModesToController(ctrl: MediaController) {
        val prefs = userPrefs
        val repeatOne = prefs?.repeatOneEnabled ?: false
        val shuffle = !repeatOne && (prefs?.shuffleEnabled ?: false)
        if (repeatOne && prefs?.shuffleEnabled == true) {
            prefs.shuffleEnabled = false
        }
        ctrl.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
        ctrl.shuffleModeEnabled = shuffle
    }

    private fun disableRepeatOneInternal(ctrl: MediaController) {
        if (ctrl.repeatMode == Player.REPEAT_MODE_ONE) {
            ctrl.repeatMode = Player.REPEAT_MODE_ALL
        }
        userPrefs?.repeatOneEnabled = false
    }

    private fun persistPausePosition(ctrl: MediaController) {
        val id = ctrl.currentMediaItem?.mediaId ?: return
        val duration = ctrl.duration
        val pos = ctrl.currentPosition.coerceAtLeast(0L)
        val savedPos = if (duration > 0L && (duration - pos) < NEAR_END_THRESHOLD_MS) {
            0L
        } else {
            pos
        }
        userPrefs?.lastTrackId = id
        userPrefs?.lastPositionMs = savedPos
    }

    private fun computeAdjacentTrackIds(ctrl: MediaController): Pair<String?, String?> {
        val count = ctrl.mediaItemCount
        if (count <= 1) return null to null

        val curIdx = ctrl.currentMediaItemIndex
        if (curIdx == C.INDEX_UNSET || curIdx !in 0 until count) return null to null

        val prevIdx: Int
        val nextIdx: Int
        if (ctrl.repeatMode == Player.REPEAT_MODE_ONE) {
            prevIdx = (curIdx - 1 + count) % count
            nextIdx = (curIdx + 1) % count
        } else {
            prevIdx = ctrl.previousMediaItemIndex
            nextIdx = ctrl.nextMediaItemIndex
        }

        val prevId = if (prevIdx != C.INDEX_UNSET && prevIdx in 0 until count) {
            ctrl.getMediaItemAt(prevIdx).mediaId
        } else null
        val nextId = if (nextIdx != C.INDEX_UNSET && nextIdx in 0 until count) {
            ctrl.getMediaItemAt(nextIdx).mediaId
        } else null
        return prevId to nextId
    }

    private fun refreshStateFromController(
        ctrl: MediaController,
        overrideTrackId: String? = ctrl.currentMediaItem?.mediaId,
        overrideEffects: TrackAudioEffects? = null
    ) {
        val (prevId, nextId) = computeAdjacentTrackIds(ctrl)
        val repeatOne = ctrl.repeatMode == Player.REPEAT_MODE_ONE
        val shuffle = !repeatOne && ctrl.shuffleModeEnabled
        val resolvedEffects = overrideEffects
            ?: overrideTrackId?.let { trackEffects[it] }
            ?: TrackAudioEffects(speed = sanitizeSpeed(ctrl.playbackParameters.speed))

        _playbackState.value = PlaybackState(
            isConnected = true,
            currentTrackId = overrideTrackId,
            isPlaying = ctrl.isPlaying,
            shuffleEnabled = shuffle,
            repeatOneEnabled = repeatOne,
            audioEffects = if (overrideTrackId != null) resolvedEffects else TrackAudioEffects(),
            previousTrackId = prevId,
            nextTrackId = nextId
        )
        if (nextId != null) {
            FvkAudioEngine.prefetchGainIfNeeded(appContext, nextId)
        }
    }

    private fun Track.toMediaItem(): MediaItem {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)

        coverFile?.let { file ->
            metaBuilder.setArtworkUri(Uri.fromFile(file))
        }

        val builder = MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.fromFile(file))
            .setMediaMetadata(metaBuilder.build())

        val safeStart = trimStartMs.coerceAtLeast(0L)
        val safeEnd = trimEndMs?.takeIf { it > safeStart }
        if (safeStart > 0L || safeEnd != null) {
            val clipBuilder = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(safeStart)
            if (safeEnd != null) {
                clipBuilder.setEndPositionMs(safeEnd)
            }
            builder.setClippingConfiguration(clipBuilder.build())
        }

        return builder.build()
    }

    fun playFromList(tracks: List<Track>, clickedTrack: Track) {
        val ctrl = controller ?: return
        if (_playbackState.value.currentTrackId == clickedTrack.id) {
            togglePlayPause()
            return
        }

        tracks.forEach {
            val clean = sanitizeEffects(it.audioEffects)
            trackEffects[it.id] = clean
            FvkAudioEngine.putTrackEffects(it.id, clean, file = it.file, gainDb = it.gainDb)
        }
        val targetEffects = trackEffects[clickedTrack.id] ?: sanitizeEffects(clickedTrack.audioEffects)

        disableRepeatOneInternal(ctrl)
        val shuffle = userPrefs?.shuffleEnabled ?: false
        ctrl.shuffleModeEnabled = shuffle

        val startIndex = tracks.indexOfFirst { it.id == clickedTrack.id }.coerceAtLeast(0)
        ctrl.setMediaItems(tracks.map { it.toMediaItem() }, startIndex, 0L)
        applyEffectsToPlayer(ctrl, clickedTrack.id,targetEffects)
        ctrl.prepare()
        ctrl.play()

        userPrefs?.lastTrackId = clickedTrack.id
        userPrefs?.lastPositionMs = 0L

        refreshStateFromController(
            ctrl,
            overrideTrackId = clickedTrack.id,
            overrideEffects = targetEffects
        )
    }

    fun restoreSession(tracks: List<Track>, track: Track, positionMs: Long) {
        val ctrl = controller ?: return
        if (ctrl.mediaItemCount > 0) return

        tracks.forEach {
            val clean = sanitizeEffects(it.audioEffects)
            trackEffects[it.id] = clean
            FvkAudioEngine.putTrackEffects(it.id, clean, file = it.file, gainDb = it.gainDb)
        }
        val startIndex = tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        val safePosition = positionMs.coerceAtLeast(0L)
        val targetEffects = trackEffects[track.id] ?: sanitizeEffects(track.audioEffects)

        applySavedModesToController(ctrl)
        ctrl.setMediaItems(tracks.map { it.toMediaItem() }, startIndex, safePosition)
        applyEffectsToPlayer(ctrl, track.id,targetEffects)
        ctrl.prepare()

        refreshStateFromController(
            ctrl,
            overrideTrackId = track.id,
            overrideEffects = targetEffects
        )
    }

    fun togglePlayPause() {
        val ctrl = controller ?: return
        if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
    }
    fun pause() {
        val ctrl = controller ?: return
        if (ctrl.isPlaying) ctrl.pause()
    }
    fun toggleShuffle() {
        val ctrl = controller ?: return
        val nextShuffle = !_playbackState.value.shuffleEnabled
        if (nextShuffle) {
            disableRepeatOneInternal(ctrl)
        }
        ctrl.shuffleModeEnabled = nextShuffle
        userPrefs?.shuffleEnabled = nextShuffle
        refreshStateFromController(ctrl)
    }

    fun toggleRepeatOne() {
        val ctrl = controller ?: return
        val nextRepeat = !_playbackState.value.repeatOneEnabled
        if (nextRepeat) {
            ctrl.shuffleModeEnabled = false
            userPrefs?.shuffleEnabled = false
            ctrl.repeatMode = Player.REPEAT_MODE_ONE
        } else {
            ctrl.repeatMode = Player.REPEAT_MODE_ALL
        }
        userPrefs?.repeatOneEnabled = nextRepeat
        refreshStateFromController(ctrl)
    }

    fun setCurrentTrackEffects(trackId: String, effects: TrackAudioEffects) {
        val clean = sanitizeEffects(effects)
        trackEffects[trackId] = clean
        FvkAudioEngine.putTrackEffects(trackId, clean)
        val ctrl = controller ?: return
        if (ctrl.currentMediaItem?.mediaId == trackId) {
            applyEffectsToPlayer(ctrl, trackId,clean)
            _playbackState.update { it.copy(audioEffects = clean) }
        }
    }

    fun next() {
        val ctrl = controller ?: return
        if (ctrl.mediaItemCount <= 0) return
        disableRepeatOneInternal(ctrl)
        ctrl.seekToNextMediaItem()
        refreshStateFromController(ctrl)
    }

    fun previous() {
        val ctrl = controller ?: return
        if (ctrl.mediaItemCount <= 0) return
        disableRepeatOneInternal(ctrl)
        ctrl.seekToPreviousMediaItem()
        refreshStateFromController(ctrl)
    }

    fun getCurrentPosition(): Long = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun getDuration(): Long = controller?.duration?.coerceAtLeast(0L) ?: 0L

    fun seekTo(positionMs: Long) {
        val ctrl = controller ?: return
        val safePos = positionMs.coerceAtLeast(0L)
        ctrl.seekTo(safePos)
        if (!ctrl.isPlaying) {
            persistPausePosition(ctrl)
        }
    }

    fun updateTrackInQueue(track: Track, resetPositionIfCurrent: Boolean = false) {
        val clean = sanitizeEffects(track.audioEffects)
        trackEffects[track.id] = clean
        FvkAudioEngine.putTrackEffects(track.id, clean, file = track.file, gainDb = track.gainDb)

        val ctrl = controller ?: return
        val newItem = track.toMediaItem()

        var targetIndex = -1
        for (i in 0 until ctrl.mediaItemCount) {
            if (ctrl.getMediaItemAt(i).mediaId == track.id) {
                targetIndex = i
                break
            }
        }
        if (targetIndex < 0) return

        val isCurrent = ctrl.currentMediaItemIndex == targetIndex

        if (resetPositionIfCurrent) {
            if (isCurrent) {
                val wasPlaying = ctrl.isPlaying
                ctrl.addMediaItem(targetIndex + 1, newItem)
                ctrl.seekTo(targetIndex + 1, 0L)
                ctrl.removeMediaItem(targetIndex)
                if (ctrl.playbackState == Player.STATE_IDLE) {
                    ctrl.prepare()
                }
                if (wasPlaying && !ctrl.isPlaying) {
                    ctrl.play()
                }
                userPrefs?.lastPositionMs = 0L
            } else {
                ctrl.removeMediaItem(targetIndex)
                ctrl.addMediaItem(targetIndex, newItem)
            }
        } else {
            ctrl.replaceMediaItem(targetIndex, newItem)
        }

        if (ctrl.currentMediaItem?.mediaId == track.id) {
            applyEffectsToPlayer(ctrl, track.id, clean)
            refreshStateFromController(ctrl, overrideEffects = clean)
        }
    }

    fun removeTrackFromQueue(trackId: String) {
        trackEffects.remove(trackId)
        FvkAudioEngine.removeTrackEffects(trackId)
        val ctrl = controller ?: return
        for (i in 0 until ctrl.mediaItemCount) {
            if (ctrl.getMediaItemAt(i).mediaId == trackId) {
                ctrl.removeMediaItem(i)
                break
            }
        }
        if (ctrl.mediaItemCount == 0) {
            userPrefs?.clearLastPlaybackSession()
            FvkAudioEngine.resetDsp()
            refreshStateFromController(ctrl, overrideTrackId = null, overrideEffects = TrackAudioEffects())
        } else {
            refreshStateFromController(ctrl)
        }
    }

    fun updateQueueAroundCurrent(newTracks: List<Track>) {
        newTracks.forEach {
            val clean = sanitizeEffects(it.audioEffects)
            trackEffects[it.id] = clean
            FvkAudioEngine.putTrackEffects(it.id, clean, file = it.file, gainDb = it.gainDb)
        }
        val ctrl = controller ?: return
        val curId = _playbackState.value.currentTrackId ?: return
        val newCurrentIdx = newTracks.indexOfFirst { it.id == curId }
        if (newCurrentIdx < 0) return

        val curIdx = ctrl.currentMediaItemIndex
        if (curIdx == C.INDEX_UNSET || curIdx !in 0 until ctrl.mediaItemCount) return

        if (curIdx + 1 < ctrl.mediaItemCount) {
            ctrl.removeMediaItems(curIdx + 1, ctrl.mediaItemCount)
        }
        if (curIdx > 0) {
            ctrl.removeMediaItems(0, curIdx)
        }

        val before = newTracks.subList(0, newCurrentIdx).map { it.toMediaItem() }
        val after = newTracks.subList(newCurrentIdx + 1, newTracks.size).map { it.toMediaItem() }
        if (before.isNotEmpty()) {
            ctrl.addMediaItems(0, before)
        }
        if (after.isNotEmpty()) {
            ctrl.addMediaItems(ctrl.mediaItemCount, after)
        }
        refreshStateFromController(ctrl)
    }

    fun stopAndClear() {
        userPrefs?.clearLastPlaybackSession()
        FvkAudioEngine.resetDsp()
        val ctrl = controller
        ctrl?.stop()
        ctrl?.clearMediaItems()
        wasPlaying = false
        if (ctrl != null) {
            refreshStateFromController(ctrl, overrideTrackId = null, overrideEffects = TrackAudioEffects())
        } else {
            _playbackState.update {
                it.copy(
                    currentTrackId = null,
                    isPlaying = false,
                    audioEffects = TrackAudioEffects(),
                    previousTrackId = null,
                    nextTrackId = null
                )
            }
        }
    }
}