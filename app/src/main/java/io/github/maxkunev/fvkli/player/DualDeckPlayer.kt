package io.github.maxkunev.fvkli.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.ShuffleOrder
import io.github.maxkunev.fvkli.data.UserPreferences
import io.github.maxkunev.fvkli.models.TrackTransitionMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import android.media.AudioDeviceInfo
import android.os.Build

@UnstableApi
class DualDeckPlayer private constructor(
    context: Context,
    userPrefs: UserPreferences,
    initialDeck: Deck
) : ForwardingPlayer(initialDeck.player) {

    private class Deck(
        val player: ExoPlayer,
        val processor: FvkAudioProcessor
    )

    private enum class SecondaryState {
        IDLE,
        PRELOADED,
        FADING_OUT
    }

    private data class ActiveCrossfade(
        val outStartWallMs: Long,
        var inStartWallMs: Long,
        val durationMs: Long,
        val outgoingStartVol: Float,
        val isManual: Boolean
    )

    private data class ActiveSingleFade(
        val startWallMs: Long,
        val durationMs: Long,
        val fromVol: Float
    )

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val listeners = CopyOnWriteArraySet<Player.Listener>()

    private var activeDeck: Deck = initialDeck
    private var secondaryDeck: Deck? = null
    private var secondaryState: SecondaryState = SecondaryState.IDLE

    private var preloadedIndex: Int = C.INDEX_UNSET
    private var preloadedTrackId: String? = null

    private var mode: TrackTransitionMode = userPrefs.trackTransitionMode

    private var earpieceRoutingActive: Boolean = ProximityEarController.earpieceRoutingActive.value

    private var pendingEarpieceApplyRunnable: Runnable? = null
    private var masterVolume: Float = 1f
    private var activeFadeLevel: Float = 1f
    private var secondaryFadeLevel: Float = 0f

    private var activeCrossfade: ActiveCrossfade? = null
    private var activeMainFadeIn: ActiveSingleFade? = null
    private var activeSecondaryStopFade: ActiveSingleFade? = null

    private var isSoftFadingOut = false
    private var suppressDeckEvents = false
    private var isReleased = false





    private fun alignShuffleOrderOnPlayer(player: ExoPlayer) {
        val count = player.mediaItemCount
        if (!player.shuffleModeEnabled || count <= 1) return

        val curIdx = player.currentMediaItemIndex
        if (curIdx == C.INDEX_UNSET || curIdx !in 0 until count) return

        val upcomingManual = ArrayList<Pair<Int, Long>>()
        for (i in 0 until count) {
            if (i == curIdx) continue
            val entryId = getManualQueueEntryId(player.getMediaItemAt(i))
            if (entryId != null) {
                upcomingManual.add(i to entryId)
            }
        }
        if (upcomingManual.isEmpty()) return
        upcomingManual.sortBy { it.second }
        val upcomingIndices = upcomingManual.map { it.first }
        val upcomingSet = upcomingIndices.toHashSet()

        val timeline = player.currentTimeline
        if (timeline.isEmpty || timeline.windowCount != count) return

        val currentOrder = ArrayList<Int>(count)
        var idx = timeline.getFirstWindowIndex(true)
        while (idx != C.INDEX_UNSET && currentOrder.size < count) {
            currentOrder.add(idx)
            idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, true)
        }
        if (currentOrder.size != count) return

        val baseOrder = currentOrder.filter { it !in upcomingSet }
        val curPos = baseOrder.indexOf(curIdx)
        if (curPos < 0) return

        val newOrder = ArrayList<Int>(count)
        for (i in 0..curPos) newOrder.add(baseOrder[i])
        newOrder.addAll(upcomingIndices)
        for (i in (curPos + 1) until baseOrder.size) newOrder.add(baseOrder[i])

        if (newOrder != currentOrder) {
            player.setShuffleOrder(
                ShuffleOrder.DefaultShuffleOrder(newOrder.toIntArray(), System.nanoTime())
            )
        }
    }
    private val monitorRunnable = object : Runnable {
        override fun run() {
            if (isReleased || mode == TrackTransitionMode.OFF || !activeDeck.player.playWhenReady) return
            val nextDelay = evaluateTransitionWindow()
            if (nextDelay > 0L) {
                handler.postDelayed(this, nextDelay)
            }
        }
    }

    private val fadeTickerRunnable = object : Runnable {
        override fun run() {
            if (isReleased) return
            val now = SystemClock.elapsedRealtime()
            var needsMoreTicks = false

            activeCrossfade?.let { cf ->
                val outElapsed = (now - cf.outStartWallMs).coerceAtLeast(0L)
                val tOut = (outElapsed.toFloat() / cf.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                val outPow = if (cf.isManual) 1.40 else 1.45
                val outCurve = cos(tOut * (PI * 0.5)).coerceAtLeast(0.0).pow(outPow).toFloat()
                val outDone = tOut >= 1f || secondaryState != SecondaryState.FADING_OUT

                if (!outDone) {
                    setSecondaryFadeLevel(cf.outgoingStartVol * outCurve)
                } else if (secondaryState == SecondaryState.FADING_OUT) {
                    stopAndClearSecondary()
                }

                val activeReady = activeDeck.player.playbackState == Player.STATE_READY
                val inDone: Boolean
                if (!activeReady) {
                    cf.inStartWallMs = now
                    setActiveFadeLevel(0f)
                    inDone = false
                } else {
                    if (cf.inStartWallMs <= 0L) cf.inStartWallMs = now
                    val inElapsed = (now - cf.inStartWallMs).coerceAtLeast(0L)
                    val tIn = (inElapsed.toFloat() / cf.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                    val inPow = if (cf.isManual) 1.60 else 2.05
                    val inCurve = sin(tIn * (PI * 0.5)).coerceAtLeast(0.0).pow(inPow).toFloat()
                    setActiveFadeLevel(inCurve)
                    inDone = tIn >= 1f
                }

                if (outDone && inDone) {
                    activeCrossfade = null
                    setActiveFadeLevel(1f)
                    if (secondaryState == SecondaryState.FADING_OUT) {
                        stopAndClearSecondary()
                    }
                    if (activeDeck.player.playWhenReady) {
                        scheduleMonitor(120L)
                    }
                } else {
                    needsMoreTicks = true
                }
            }


            activeMainFadeIn?.let { fi ->
                if (activeDeck.player.playbackState != Player.STATE_READY) {
                    setActiveFadeLevel(fi.fromVol)
                    needsMoreTicks = true
                } else {
                    val t = ((now - fi.startWallMs).toFloat() / fi.durationMs.coerceAtLeast(1L))
                        .coerceIn(0f, 1f)
                    val curve = sin(t * (PI * 0.5)).coerceAtLeast(0.0).pow(1.85).toFloat()
                    setActiveFadeLevel(fi.fromVol + (1f - fi.fromVol) * curve)
                    if (t >= 1f) {
                        activeMainFadeIn = null
                        setActiveFadeLevel(1f)
                    } else {
                        needsMoreTicks = true
                    }
                }
            }

            activeSecondaryStopFade?.let { sf ->
                val t = ((now - sf.startWallMs).toFloat() / sf.durationMs.coerceAtLeast(1L))
                    .coerceIn(0f, 1f)
                setSecondaryFadeLevel(sf.fromVol * (1f - t))
                if (t >= 1f) {
                    activeSecondaryStopFade = null
                    stopAndClearSecondary()
                } else {
                    needsMoreTicks = true
                }
            }

            if (needsMoreTicks) {
                handler.postDelayed(this, FADE_TICK_MS)
            }
        }
    }

    init {
        val repeatOne = userPrefs.repeatOneEnabled
        val shuffle = !repeatOne && userPrefs.shuffleEnabled
        initialDeck.player.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
        initialDeck.player.shuffleModeEnabled = shuffle

        initialDeck.player.addListener(DeckListener(initialDeck))
        FvkAudioEngine.attachProcessor(initialDeck.processor)

        scope.launch {
            UserPreferences.trackTransitionModeFlow
                .filterNotNull()
                .collect { newMode ->
                    onModeChanged(newMode)
                }
        }

        if (earpieceRoutingActive) {
            applyAudioRoutingToDeck(
                initialDeck,
                currentAudioAttributes(),
                ProximityEarController.findEarpieceDevice(appContext)
            )
        }

        scope.launch {
            ProximityEarController.earpieceRoutingActive.collect { active ->
                onEarpieceRoutingChanged(active)
            }
        }
    }


    private fun onModeChanged(newMode: TrackTransitionMode) {
        if (isReleased || mode == newMode) return
        mode = newMode

        if (newMode == TrackTransitionMode.OFF) {
            handler.removeCallbacks(monitorRunnable)
            isSoftFadingOut = false
            activeCrossfade = null
            activeMainFadeIn = null
            setActiveFadeLevel(1f)

            if (secondaryState == SecondaryState.FADING_OUT) {
                startSecondaryQuickFadeOut(150L)
                handler.postDelayed({
                    if (!isReleased && mode == TrackTransitionMode.OFF) {
                        releaseSecondaryDeck()
                    }
                }, 200L)
            } else {
                releaseSecondaryDeck()
            }
        } else {
            if (!isCrossfadeMode(newMode) && secondaryState == SecondaryState.PRELOADED) {
                stopAndClearSecondary()
            }
            if (activeDeck.player.playWhenReady) {
                scheduleMonitor(80L)
            }
        }
    }
    private fun isCrossfadeMode(target: TrackTransitionMode): Boolean {
        return target == TrackTransitionMode.CROSSFADE_3S ||
                target == TrackTransitionMode.CROSSFADE_6S
    }
    private fun currentAudioAttributes(): AudioAttributes {
        return if (earpieceRoutingActive) {
            AudioAttributes.Builder()
                .setUsage(C.USAGE_VOICE_COMMUNICATION)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build()
        } else {
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()
        }
    }

    private fun applyAudioRoutingToDeck(
        deck: Deck,
        attrs: AudioAttributes,
        preferredDevice: AudioDeviceInfo?
    ) {
        deck.player.setAudioAttributes(attrs, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            deck.player.setPreferredAudioDevice(preferredDevice)
        }
    }

    private fun onEarpieceRoutingChanged(active: Boolean) {
        if (isReleased || earpieceRoutingActive == active) return
        earpieceRoutingActive = active
        pendingEarpieceApplyRunnable?.let { handler.removeCallbacks(it) }
        pendingEarpieceApplyRunnable = null

        val attrs = currentAudioAttributes()
        val preferredDevice = if (active) ProximityEarController.findEarpieceDevice(appContext) else null

        if (active) {
            // Кратковременно приглушаем на время переключения HAL в MODE_IN_COMMUNICATION,
            // затем пересоздаём AudioTrack строго на STREAM_VOICE_CALL
            activeDeck.player.volume = 0f
            secondaryDeck?.player?.volume = 0f

            val runnable = Runnable {
                if (isReleased || !earpieceRoutingActive) return@Runnable
                applyAudioRoutingToDeck(activeDeck, attrs, preferredDevice)
                secondaryDeck?.let { applyAudioRoutingToDeck(it, attrs, preferredDevice) }

                val p = activeDeck.player
                if (p.mediaItemCount > 0 && p.playbackState == Player.STATE_READY) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    p.seekTo(pos)
                }
                activeDeck.player.volume = activeFadeLevel * masterVolume
                secondaryDeck?.player?.volume = secondaryFadeLevel * masterVolume
            }
            pendingEarpieceApplyRunnable = runnable
            handler.postDelayed(runnable, 80L)
        } else {
            applyAudioRoutingToDeck(activeDeck, attrs, null)
            secondaryDeck?.let { applyAudioRoutingToDeck(it, attrs, null) }

            val p = activeDeck.player
            if (p.mediaItemCount > 0 && p.playbackState == Player.STATE_READY) {
                val pos = p.currentPosition.coerceAtLeast(0L)
                p.seekTo(pos)
            }
            activeDeck.player.volume = activeFadeLevel * masterVolume
            secondaryDeck?.player?.volume = secondaryFadeLevel * masterVolume
        }
    }

    private fun scheduleMonitor(delayMs: Long) {
        if (isReleased || mode == TrackTransitionMode.OFF) return
        handler.removeCallbacks(monitorRunnable)
        handler.postDelayed(monitorRunnable, delayMs)
    }

    private fun ensureFadeTickerRunning() {
        handler.removeCallbacks(fadeTickerRunnable)
        handler.post(fadeTickerRunnable)
    }

    private fun setActiveFadeLevel(level: Float) {
        activeFadeLevel = level.coerceIn(0f, 1f)
        activeDeck.player.volume = activeFadeLevel * masterVolume
    }

    private fun setSecondaryFadeLevel(level: Float) {
        secondaryFadeLevel = level.coerceIn(0f, 1f)
        secondaryDeck?.player?.volume = secondaryFadeLevel * masterVolume
    }

    private fun evaluateTransitionWindow(): Long {
        if (activeCrossfade != null) return 200L

        val p = activeDeck.player
        val nextIdx = p.nextMediaItemIndex
        val canTransition = p.playbackState == Player.STATE_READY &&
                p.repeatMode != Player.REPEAT_MODE_ONE &&
                p.mediaItemCount > 1 &&
                nextIdx != C.INDEX_UNSET &&
                nextIdx in 0 until p.mediaItemCount

        if (!canTransition) {
            if (isSoftFadingOut) {
                isSoftFadingOut = false
                startActiveFadeIn(200L, activeFadeLevel)
            }
            if (secondaryState == SecondaryState.PRELOADED) {
                stopAndClearSecondary()
            }
            return 350L
        }

        val duration = p.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return 300L

        val speed = p.playbackParameters.speed.coerceAtLeast(0.25f)
        val realDurationMs = (duration / speed).toLong()
        if (realDurationMs < MIN_TRACK_REAL_DURATION_MS) {
            if (isSoftFadingOut) {
                isSoftFadingOut = false
                startActiveFadeIn(200L, activeFadeLevel)
            }
            return 400L
        }

        val pos = p.currentPosition.coerceAtLeast(0L)
        val mediaRemainingMs = (duration - pos).coerceAtLeast(0L)
        val realRemainingMs = (mediaRemainingMs / speed).toLong()
        val effectiveFadeMs = min(mode.durationMs, (realDurationMs * 0.30f).toLong())
        if (effectiveFadeMs < 300L) return 350L


        if (mode == TrackTransitionMode.SOFT_FADE) {
            return if (realRemainingMs <= effectiveFadeMs) {
                activeMainFadeIn = null
                isSoftFadingOut = true
                val progress = (1f - (realRemainingMs.toFloat() / effectiveFadeMs)).coerceIn(0f, 1f)
                val level = cos(progress * (PI * 0.5)).coerceAtLeast(0.0).pow(1.65).toFloat()
                setActiveFadeLevel(level)
                FADE_TICK_MS
            } else {
                if (isSoftFadingOut) {
                    isSoftFadingOut = false
                    startActiveFadeIn(220L, activeFadeLevel)
                }
                val untilWindow = realRemainingMs - effectiveFadeMs
                when {
                    untilWindow > 1_500L -> 350L
                    untilWindow > 250L -> 70L
                    else -> FADE_TICK_MS
                }
            }
        }


        val nextItem = p.getMediaItemAt(nextIdx)
        val nextId = nextItem.mediaId

        if (realRemainingMs <= effectiveFadeMs) {
            val sec = secondaryDeck
            if (secondaryState == SecondaryState.PRELOADED &&
                preloadedIndex == nextIdx &&
                preloadedTrackId == nextId &&
                sec != null &&
                sec.player.playbackState == Player.STATE_READY
            ) {
                performDualDeckCrossfade(
                    targetIndex = nextIdx,
                    durationMs = effectiveFadeMs,
                    isManual = false,
                    alreadyPreloaded = true
                )
                return 250L
            }

            if (secondaryState == SecondaryState.IDLE && realRemainingMs > 900L) {
                preloadNextTrackOnSecondary(nextIdx, nextId)
            } else if (realRemainingMs <= 1_000L) {
                activeMainFadeIn = null
                isSoftFadingOut = true
                val softSpan = min(effectiveFadeMs, 1_000L).coerceAtLeast(300L)
                val progress = (1f - (realRemainingMs.toFloat() / softSpan)).coerceIn(0f, 1f)
                val level = cos(progress * (PI * 0.5)).coerceAtLeast(0.0).pow(1.65).toFloat()
                setActiveFadeLevel(level)
            }
            return FADE_TICK_MS
        }

        if (isSoftFadingOut) {
            isSoftFadingOut = false
            startActiveFadeIn(220L, activeFadeLevel)
        }

        val untilCrossfade = realRemainingMs - effectiveFadeMs
        if (untilCrossfade <= PRELOAD_LEAD_MS) {
            val needsPreload = secondaryState == SecondaryState.IDLE ||
                    (secondaryState == SecondaryState.PRELOADED &&
                            (preloadedIndex != nextIdx || preloadedTrackId != nextId))
            if (needsPreload && secondaryState != SecondaryState.FADING_OUT) {
                preloadNextTrackOnSecondary(nextIdx, nextId)
            }
            return if (untilCrossfade > 300L) 70L else FADE_TICK_MS
        }

        if (secondaryState == SecondaryState.PRELOADED && untilCrossfade > PRELOAD_LEAD_MS + 1_500L) {
            stopAndClearSecondary()
        }

        return min(450L, ((untilCrossfade - PRELOAD_LEAD_MS) / 2L).coerceAtLeast(70L))
    }

    private fun ensureSecondaryDeck(): Deck {
        secondaryDeck?.let { return it }
        val deck = createDeck(appContext, initialVisualsEnabled = false)
        val preferredDevice = if (earpieceRoutingActive) {
            ProximityEarController.findEarpieceDevice(appContext)
        } else {
            null
        }
        applyAudioRoutingToDeck(deck, currentAudioAttributes(), preferredDevice)
        deck.player.volume = 0f
        deck.player.addListener(DeckListener(deck))
        secondaryDeck = deck
        secondaryState = SecondaryState.IDLE
        return deck
    }

    private fun extractShuffleOrder(source: ExoPlayer): ShuffleOrder? {
        val count = source.mediaItemCount
        if (count <= 0 || !source.shuffleModeEnabled) return null
        val timeline = source.currentTimeline
        if (timeline.isEmpty || timeline.windowCount != count) return null

        val order = IntArray(count)
        var idx = timeline.getFirstWindowIndex(true)
        var pos = 0
        while (idx != C.INDEX_UNSET && pos < count) {
            order[pos++] = idx
            idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, true)
        }
        return if (pos == count) {
            ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime())
        } else {
            null
        }
    }

    private fun snapshotQueueItems(source: ExoPlayer): List<MediaItem> {
        val count = source.mediaItemCount
        val list = ArrayList<MediaItem>(count)
        for (i in 0 until count) {
            list.add(source.getMediaItemAt(i))
        }
        return list
    }

    private fun configureDeckForTrack(deck: Deck, trackId: String, nextTrackId: String?, isActive: Boolean) {
        val effects = FvkAudioEngine.getTrackEffects(trackId)
        deck.player.playbackParameters = PlaybackParameters(effects.speed, effects.effectivePitch)
        val gainDb = FvkAudioEngine.getEffectiveGainDb(trackId)
        deck.processor.setDspParameters(
            reverb = effects.reverbEnabled,
            bass = effects.bassEnabled,
            gainDb = gainDb
        )
        if (isActive) {
            FvkAudioEngine.applyEffectsForTrack(
                context = appContext,
                trackId = trackId,
                effects = effects,
                nextTrackId = nextTrackId
            )
        }
    }

    private fun preloadNextTrackOnSecondary(targetIndex: Int, targetTrackId: String) {
        val source = activeDeck.player
        val items = snapshotQueueItems(source)
        if (targetIndex !in items.indices) return

        val shuffleEnabled = source.shuffleModeEnabled
        val shuffleOrder = extractShuffleOrder(source)
        val repeatMode = source.repeatMode

        val sec = ensureSecondaryDeck()
        sec.player.playWhenReady = false
        sec.player.volume = 0f
        sec.player.setMediaItems(items, targetIndex, 0L)
        if (shuffleEnabled && shuffleOrder != null) {
            sec.player.setShuffleOrder(shuffleOrder)
        }
        sec.player.shuffleModeEnabled = shuffleEnabled
        sec.player.repeatMode = repeatMode
        configureDeckForTrack(sec, targetTrackId, nextTrackId = null, isActive = false)
        sec.player.prepare()

        preloadedIndex = targetIndex
        preloadedTrackId = targetTrackId
        secondaryState = SecondaryState.PRELOADED
        secondaryFadeLevel = 0f
    }

    private fun performDualDeckCrossfade(
        targetIndex: Int,
        durationMs: Long,
        isManual: Boolean,
        alreadyPreloaded: Boolean
    ) {
        val oldDeck = activeDeck
        val oldPlayer = oldDeck.player
        if (targetIndex !in 0 until oldPlayer.mediaItemCount) return

        val targetItem = oldPlayer.getMediaItemAt(targetIndex)
        val targetId = targetItem.mediaId

        if (secondaryState == SecondaryState.FADING_OUT) {
            activeCrossfade = null
            activeSecondaryStopFade = null
            stopAndClearSecondary()
        }

        val newDeck = ensureSecondaryDeck()
        val oldPosInfo = buildPositionInfo(oldPlayer)
        val outgoingVol = activeFadeLevel.coerceIn(0f, 1f)

        suppressDeckEvents = true
        try {
            if (!alreadyPreloaded) {
                val items = snapshotQueueItems(oldPlayer)
                val shuffleEnabled = oldPlayer.shuffleModeEnabled
                val shuffleOrder = extractShuffleOrder(oldPlayer)
                val repeatMode = oldPlayer.repeatMode

                newDeck.player.playWhenReady = false
                newDeck.player.volume = 0f
                newDeck.player.setMediaItems(items, targetIndex, 0L)
                if (shuffleEnabled && shuffleOrder != null) {
                    newDeck.player.setShuffleOrder(shuffleOrder)
                }
                newDeck.player.shuffleModeEnabled = shuffleEnabled
                newDeck.player.repeatMode = repeatMode
                configureDeckForTrack(newDeck, targetId, nextTrackId = null, isActive = false)
                newDeck.player.prepare()
            } else {

                configureDeckForTrack(newDeck, targetId, nextTrackId = null, isActive = false)
            }

            oldDeck.processor.setVisualsEnabled(false)
            newDeck.processor.setVisualsEnabled(true)
            FvkAudioEngine.attachProcessor(newDeck.processor)

            val nextAfterTargetId = newDeck.player.nextMediaItemIndex
                .takeIf { it in 0 until newDeck.player.mediaItemCount }
                ?.let { newDeck.player.getMediaItemAt(it).mediaId }
            configureDeckForTrack(newDeck, targetId, nextTrackId = nextAfterTargetId, isActive = true)

            newDeck.player.volume = 0f
            newDeck.player.play()

            activeDeck = newDeck
            secondaryDeck = oldDeck
            secondaryState = SecondaryState.FADING_OUT
            preloadedIndex = C.INDEX_UNSET
            preloadedTrackId = null

            activeFadeLevel = 0f
            secondaryFadeLevel = outgoingVol
            oldPlayer.volume = outgoingVol * masterVolume

            isSoftFadingOut = false
            activeMainFadeIn = null
            activeSecondaryStopFade = null

            val now = SystemClock.elapsedRealtime()
            val readyNow = newDeck.player.playbackState == Player.STATE_READY
            activeCrossfade = ActiveCrossfade(
                outStartWallMs = now,
                inStartWallMs = if (readyNow) now else 0L,
                durationMs = durationMs,
                outgoingStartVol = outgoingVol,
                isManual = isManual
            )
        } finally {
            suppressDeckEvents = false
        }

        notifyDeckSwapped(oldPosInfo, newDeck.player, isManual)
        ensureFadeTickerRunning()
    }

    private fun buildPositionInfo(player: ExoPlayer): Player.PositionInfo {
        return Player.PositionInfo(
            null,
            player.currentMediaItemIndex,
            player.currentMediaItem,
            null,
            player.currentPeriodIndex,
            player.currentPosition,
            player.contentPosition,
            player.currentAdGroupIndex,
            player.currentAdIndexInAdGroup
        )
    }

    private fun notifyDeckSwapped(
        oldPosInfo: Player.PositionInfo,
        newPlayer: ExoPlayer,
        isManual: Boolean
    ) {
        val newPosInfo = buildPositionInfo(newPlayer)
        val discReason = if (isManual) {
            Player.DISCONTINUITY_REASON_SEEK
        } else {
            Player.DISCONTINUITY_REASON_AUTO_TRANSITION
        }
        val transitionReason = if (isManual) {
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
        } else {
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
        }
        val events = Player.Events(
            FlagSet.Builder()
                .addAll(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_AVAILABLE_COMMANDS_CHANGED
                )
                .build()
        )

        for (l in listeners) {
            l.onTimelineChanged(newPlayer.currentTimeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            l.onPositionDiscontinuity(oldPosInfo, newPosInfo, discReason)
            l.onMediaItemTransition(newPlayer.currentMediaItem, transitionReason)
            l.onMediaMetadataChanged(newPlayer.mediaMetadata)
            l.onPlaybackParametersChanged(newPlayer.playbackParameters)
            l.onPlaybackStateChanged(newPlayer.playbackState)
            l.onPlayWhenReadyChanged(
                newPlayer.playWhenReady,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
            )
            l.onIsPlayingChanged(newPlayer.isPlaying)
            l.onAvailableCommandsChanged(newPlayer.availableCommands)
            l.onEvents(this, events)
        }
    }

    private fun tryManualCrossfadeTo(targetIndex: Int): Boolean {
        if (mode == TrackTransitionMode.OFF) return false
        val p = activeDeck.player
        if (!p.playWhenReady || p.mediaItemCount <= 1) return false
        if (targetIndex == C.INDEX_UNSET || targetIndex !in 0 until p.mediaItemCount) return false
        if (targetIndex == p.currentMediaItemIndex) return false

        // При очень быстрых свайпах подряд, пока активная дека ещё не зазвучала, переключаем напрямую
        if (!p.isPlaying || activeFadeLevel < 0.12f) return false

        val targetId = p.getMediaItemAt(targetIndex).mediaId
        val alreadyReady = secondaryState == SecondaryState.PRELOADED &&
                preloadedIndex == targetIndex &&
                preloadedTrackId == targetId &&
                secondaryDeck?.player?.playbackState == Player.STATE_READY

        performDualDeckCrossfade(
            targetIndex = targetIndex,
            durationMs = MANUAL_CROSSFADE_MS,
            isManual = true,
            alreadyPreloaded = alreadyReady
        )
        return true
    }

    private fun startActiveFadeIn(durationMs: Long, fromVol: Float) {
        activeCrossfade = null
        setActiveFadeLevel(fromVol)
        activeMainFadeIn = ActiveSingleFade(
            startWallMs = SystemClock.elapsedRealtime(),
            durationMs = durationMs,
            fromVol = fromVol.coerceIn(0f, 1f)
        )
        ensureFadeTickerRunning()
    }

    private fun startSecondaryQuickFadeOut(durationMs: Long) {
        val sec = secondaryDeck
        if (sec == null || secondaryState != SecondaryState.FADING_OUT || secondaryFadeLevel <= 0.01f) {
            stopAndClearSecondary()
            return
        }
        activeSecondaryStopFade = ActiveSingleFade(
            startWallMs = SystemClock.elapsedRealtime(),
            durationMs = durationMs,
            fromVol = secondaryFadeLevel
        )
        ensureFadeTickerRunning()
    }

    private fun cancelActiveCrossfadeOnInterrupt(fadeOutMs: Long, fadeInMs: Long) {
        if (activeCrossfade != null) {
            activeCrossfade = null
            startSecondaryQuickFadeOut(fadeOutMs)
            if (fadeInMs > 0L && activeDeck.player.playWhenReady) {
                startActiveFadeIn(fadeInMs, activeFadeLevel)
            } else {
                activeMainFadeIn = null
                setActiveFadeLevel(1f)
            }
        } else if (secondaryState == SecondaryState.PRELOADED) {
            stopAndClearSecondary()
        }
    }

    private fun invalidateSecondaryPreload() {
        if (secondaryState == SecondaryState.PRELOADED) {
            stopAndClearSecondary()
        }
    }

    private fun stopAndClearSecondary() {
        preloadedIndex = C.INDEX_UNSET
        preloadedTrackId = null
        secondaryState = SecondaryState.IDLE
        secondaryFadeLevel = 0f
        secondaryDeck?.player?.let { p ->
            p.volume = 0f
            p.playWhenReady = false
            p.stop()
            p.clearMediaItems()
        }
    }

    private fun releaseSecondaryDeck() {
        activeSecondaryStopFade = null
        stopAndClearSecondary()
        secondaryDeck?.let { deck ->
            FvkAudioEngine.detachProcessor(deck.processor)
            deck.player.release()
        }
        secondaryDeck = null
    }

    private inner class DeckListener(private val deck: Deck) : Player.Listener {

        override fun onEvents(player: Player, events: Player.Events) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) {
                l.onEvents(this@DualDeckPlayer, events)
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            invalidateSecondaryPreload()
            for (l in listeners) l.onTimelineChanged(timeline, reason)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return

            isSoftFadingOut = false
            if (activeCrossfade != null) {
                activeCrossfade = null
                startSecondaryQuickFadeOut(150L)
            } else {
                invalidateSecondaryPreload()
            }

            if (mediaItem != null) {
                val id = mediaItem.mediaId
                val nextId = deck.player.nextMediaItemIndex
                    .takeIf { it in 0 until deck.player.mediaItemCount }
                    ?.let { deck.player.getMediaItemAt(it).mediaId }
                configureDeckForTrack(deck, id, nextTrackId = nextId, isActive = true)

                if (mode != TrackTransitionMode.OFF) {
                    when (reason) {
                        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> {
                            startActiveFadeIn(SOFT_FADE_IN_MS, 0f)
                        }
                        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> {
                            if (deck.player.playWhenReady) {
                                startActiveFadeIn(MANUAL_SINGLE_FADE_IN_MS, 0f)
                            } else {
                                activeMainFadeIn = null
                                setActiveFadeLevel(1f)
                            }
                        }
                        else -> {
                            activeMainFadeIn = null
                            setActiveFadeLevel(1f)
                        }
                    }
                } else {
                    activeMainFadeIn = null
                    setActiveFadeLevel(1f)
                }

                if (deck.player.playWhenReady) {
                    scheduleMonitor(100L)
                }
            } else {
                activeMainFadeIn = null
                setActiveFadeLevel(1f)
            }

            for (l in listeners) l.onMediaItemTransition(mediaItem, reason)
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onTracksChanged(tracks)
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onMediaMetadataChanged(mediaMetadata)
        }

        override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onPlaylistMetadataChanged(mediaMetadata)
        }

        override fun onIsLoadingChanged(isLoading: Boolean) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onIsLoadingChanged(isLoading)
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onAvailableCommandsChanged(availableCommands)
        }

        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onTrackSelectionParametersChanged(parameters)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isReleased) return
            if (deck !== activeDeck) {
                if (deck === secondaryDeck &&
                    secondaryState == SecondaryState.FADING_OUT &&
                    (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE)
                ) {
                    stopAndClearSecondary()
                }
                return
            }
            if (suppressDeckEvents) return

            when (playbackState) {
                Player.STATE_IDLE, Player.STATE_ENDED -> {
                    handler.removeCallbacks(monitorRunnable)
                    isSoftFadingOut = false
                    cancelActiveCrossfadeOnInterrupt(fadeOutMs = 140L, fadeInMs = 0L)
                    activeMainFadeIn = null
                    setActiveFadeLevel(1f)
                }
                Player.STATE_READY -> {
                    if (deck.player.playWhenReady) {
                        scheduleMonitor(100L)
                    }
                }
                else -> Unit
            }

            for (l in listeners) l.onPlaybackStateChanged(playbackState)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return

            if (!playWhenReady) {
                handler.removeCallbacks(monitorRunnable)
                isSoftFadingOut = false
                if (activeCrossfade != null) {
                    activeCrossfade = null
                    startSecondaryQuickFadeOut(150L)
                }
                activeMainFadeIn = null
                setActiveFadeLevel(1f)
            } else {
                if (activeCrossfade == null && activeMainFadeIn == null && activeFadeLevel < 0.99f) {
                    startActiveFadeIn(180L, activeFadeLevel)
                }
                scheduleMonitor(80L)
            }

            for (l in listeners) l.onPlayWhenReadyChanged(playWhenReady, reason)
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onIsPlayingChanged(isPlaying)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            invalidateSecondaryPreload()
            for (l in listeners) l.onRepeatModeChanged(repeatMode)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            invalidateSecondaryPreload()
            for (l in listeners) l.onShuffleModeEnabledChanged(shuffleModeEnabled)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onPlayerError(error)
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onPlayerErrorChanged(error)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            if (reason == Player.DISCONTINUITY_REASON_SEEK && activeCrossfade != null) {
                cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 200L)
            }
            for (l in listeners) l.onPositionDiscontinuity(oldPosition, newPosition, reason)
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onPlaybackParametersChanged(playbackParameters)
        }

        override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onSeekBackIncrementChanged(seekBackIncrementMs)
        }

        override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onSeekForwardIncrementChanged(seekForwardIncrementMs)
        }

        override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)
        }

        override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onAudioAttributesChanged(audioAttributes)
        }

        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onDeviceInfoChanged(deviceInfo)
        }

        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
            if (deck !== activeDeck || suppressDeckEvents || isReleased) return
            for (l in listeners) l.onDeviceVolumeChanged(volume, muted)
        }
    }

    // endregion

    // region ForwardingPlayer overrides (all delegated dynamically to activeDeck)

    override fun getWrappedPlayer(): Player = activeDeck.player

    override fun getApplicationLooper(): Looper = activeDeck.player.applicationLooper

    override fun addListener(listener: Player.Listener) {
        listeners.add(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners.remove(listener)
    }

    override fun setMediaItems(mediaItems: MutableList<MediaItem>) {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 0L)
        activeDeck.player.setMediaItems(mediaItems)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 0L)
        activeDeck.player.setMediaItems(mediaItems, resetPosition)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun setMediaItems(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long
    ) {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 0L)
        activeDeck.player.setMediaItems(mediaItems, startIndex, startPositionMs)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun setMediaItem(mediaItem: MediaItem) {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 0L)
        activeDeck.player.setMediaItem(mediaItem)
    }

    override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 0L)
        activeDeck.player.setMediaItem(mediaItem, startPositionMs)
    }

    override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 0L)
        activeDeck.player.setMediaItem(mediaItem, resetPosition)
    }

    override fun addMediaItem(mediaItem: MediaItem) {
        invalidateSecondaryPreload()
        activeDeck.player.addMediaItem(mediaItem)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun addMediaItem(index: Int, mediaItem: MediaItem) {
        invalidateSecondaryPreload()
        activeDeck.player.addMediaItem(index, mediaItem)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun addMediaItems(mediaItems: MutableList<MediaItem>) {
        invalidateSecondaryPreload()
        activeDeck.player.addMediaItems(mediaItems)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun addMediaItems(index: Int, mediaItems: MutableList<MediaItem>) {
        invalidateSecondaryPreload()
        activeDeck.player.addMediaItems(index, mediaItems)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun moveMediaItem(currentIndex: Int, newIndex: Int) {
        invalidateSecondaryPreload()
        activeDeck.player.moveMediaItem(currentIndex, newIndex)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun moveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int) {
        invalidateSecondaryPreload()
        activeDeck.player.moveMediaItems(fromIndex, toIndex, newIndex)
    }

    override fun replaceMediaItem(index: Int, mediaItem: MediaItem) {
        invalidateSecondaryPreload()
        activeDeck.player.replaceMediaItem(index, mediaItem)
    }

    override fun replaceMediaItems(
        fromIndex: Int,
        toIndex: Int,
        mediaItems: MutableList<MediaItem>
    ) {
        invalidateSecondaryPreload()
        activeDeck.player.replaceMediaItems(fromIndex, toIndex, mediaItems)
    }

    override fun removeMediaItem(index: Int) {
        invalidateSecondaryPreload()
        activeDeck.player.removeMediaItem(index)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun removeMediaItems(fromIndex: Int, toIndex: Int) {
        invalidateSecondaryPreload()
        activeDeck.player.removeMediaItems(fromIndex, toIndex)
        alignShuffleOrderOnPlayer(activeDeck.player)
    }

    override fun clearMediaItems() {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 120L, fadeInMs = 0L)
        activeDeck.player.clearMediaItems()
    }

    override fun isCommandAvailable(command: Int): Boolean = activeDeck.player.isCommandAvailable(command)

    override fun getAvailableCommands(): Player.Commands = activeDeck.player.availableCommands

    override fun prepare() = activeDeck.player.prepare()

    override fun getPlaybackState(): Int = activeDeck.player.playbackState

    override fun getPlaybackSuppressionReason(): Int = activeDeck.player.playbackSuppressionReason

    override fun isPlaying(): Boolean = activeDeck.player.isPlaying

    override fun getPlayerError(): PlaybackException? = activeDeck.player.playerError

    override fun play() {
        activeDeck.player.play()
    }

    override fun pause() {
        activeDeck.player.pause()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        activeDeck.player.playWhenReady = playWhenReady
    }

    override fun getPlayWhenReady(): Boolean = activeDeck.player.playWhenReady

    override fun setRepeatMode(repeatMode: Int) {
        invalidateSecondaryPreload()
        activeDeck.player.repeatMode = repeatMode
    }

    override fun getRepeatMode(): Int = activeDeck.player.repeatMode

    override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
        invalidateSecondaryPreload()
        activeDeck.player.shuffleModeEnabled = shuffleModeEnabled
        if (shuffleModeEnabled) {
            alignShuffleOrderOnPlayer(activeDeck.player)
        }
    }

    override fun getShuffleModeEnabled(): Boolean = activeDeck.player.shuffleModeEnabled

    override fun isLoading(): Boolean = activeDeck.player.isLoading

    override fun seekToDefaultPosition() {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 200L)
        activeDeck.player.seekToDefaultPosition()
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 200L)
        activeDeck.player.seekToDefaultPosition(mediaItemIndex)
    }

    override fun seekTo(positionMs: Long) {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 200L)
        activeDeck.player.seekTo(positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 200L)
        activeDeck.player.seekTo(mediaItemIndex, positionMs)
    }

    override fun getSeekBackIncrement(): Long = activeDeck.player.seekBackIncrement

    override fun seekBack() {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 200L)
        activeDeck.player.seekBack()
    }

    override fun getSeekForwardIncrement(): Long = activeDeck.player.seekForwardIncrement

    override fun seekForward() {
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 150L, fadeInMs = 200L)
        activeDeck.player.seekForward()
    }

    override fun hasPreviousMediaItem(): Boolean = activeDeck.player.hasPreviousMediaItem()

    override fun seekToPreviousMediaItem() {
        val prevIdx = activeDeck.player.previousMediaItemIndex
        if (!tryManualCrossfadeTo(prevIdx)) {
            activeDeck.player.seekToPreviousMediaItem()
        }
    }

    override fun getMaxSeekToPreviousPosition(): Long = activeDeck.player.maxSeekToPreviousPosition

    override fun seekToPrevious() {
        val p = activeDeck.player
        if (p.currentPosition <= p.maxSeekToPreviousPosition && p.hasPreviousMediaItem()) {
            seekToPreviousMediaItem()
        } else {
            seekTo(0L)
        }
    }

    override fun hasNextMediaItem(): Boolean = activeDeck.player.hasNextMediaItem()

    override fun seekToNextMediaItem() {
        val nextIdx = activeDeck.player.nextMediaItemIndex
        if (!tryManualCrossfadeTo(nextIdx)) {
            activeDeck.player.seekToNextMediaItem()
        }
    }

    override fun seekToNext() {
        if (activeDeck.player.hasNextMediaItem()) {
            seekToNextMediaItem()
        } else {
            activeDeck.player.seekToNext()
        }
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        activeDeck.player.playbackParameters = playbackParameters
    }

    override fun setPlaybackSpeed(speed: Float) {
        activeDeck.player.setPlaybackSpeed(speed)
    }

    override fun getPlaybackParameters(): PlaybackParameters = activeDeck.player.playbackParameters

    override fun stop() {
        handler.removeCallbacks(monitorRunnable)
        isSoftFadingOut = false
        cancelActiveCrossfadeOnInterrupt(fadeOutMs = 120L, fadeInMs = 0L)
        activeMainFadeIn = null
        setActiveFadeLevel(1f)
        activeDeck.player.stop()
    }

    override fun release() {
        if (isReleased) return
        isReleased = true
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        listeners.clear()
        releaseSecondaryDeck()
        FvkAudioEngine.detachProcessor(activeDeck.processor)
        activeDeck.player.release()
    }

    override fun getCurrentTracks(): Tracks = activeDeck.player.currentTracks

    override fun getTrackSelectionParameters(): TrackSelectionParameters =
        activeDeck.player.trackSelectionParameters

    override fun setTrackSelectionParameters(parameters: TrackSelectionParameters) {
        activeDeck.player.trackSelectionParameters = parameters
    }

    override fun getMediaMetadata(): MediaMetadata = activeDeck.player.mediaMetadata

    override fun getPlaylistMetadata(): MediaMetadata = activeDeck.player.playlistMetadata

    override fun setPlaylistMetadata(mediaMetadata: MediaMetadata) {
        activeDeck.player.playlistMetadata = mediaMetadata
    }

    override fun getCurrentManifest(): Any? = activeDeck.player.currentManifest

    override fun getCurrentTimeline(): Timeline = activeDeck.player.currentTimeline

    override fun getCurrentPeriodIndex(): Int = activeDeck.player.currentPeriodIndex

    override fun getCurrentMediaItemIndex(): Int = activeDeck.player.currentMediaItemIndex

    override fun getNextMediaItemIndex(): Int = activeDeck.player.nextMediaItemIndex

    override fun getPreviousMediaItemIndex(): Int = activeDeck.player.previousMediaItemIndex

    override fun getCurrentMediaItem(): MediaItem? = activeDeck.player.currentMediaItem

    override fun getMediaItemCount(): Int = activeDeck.player.mediaItemCount

    override fun getMediaItemAt(index: Int): MediaItem = activeDeck.player.getMediaItemAt(index)

    override fun getDuration(): Long = activeDeck.player.duration

    override fun getCurrentPosition(): Long = activeDeck.player.currentPosition

    override fun getBufferedPosition(): Long = activeDeck.player.bufferedPosition

    override fun getBufferedPercentage(): Int = activeDeck.player.bufferedPercentage

    override fun getTotalBufferedDuration(): Long = activeDeck.player.totalBufferedDuration

    override fun isCurrentMediaItemDynamic(): Boolean = activeDeck.player.isCurrentMediaItemDynamic

    override fun isCurrentMediaItemLive(): Boolean = activeDeck.player.isCurrentMediaItemLive

    override fun getCurrentLiveOffset(): Long = activeDeck.player.currentLiveOffset

    override fun isCurrentMediaItemSeekable(): Boolean = activeDeck.player.isCurrentMediaItemSeekable

    override fun isPlayingAd(): Boolean = activeDeck.player.isPlayingAd

    override fun getCurrentAdGroupIndex(): Int = activeDeck.player.currentAdGroupIndex

    override fun getCurrentAdIndexInAdGroup(): Int = activeDeck.player.currentAdIndexInAdGroup

    override fun getContentDuration(): Long = activeDeck.player.contentDuration

    override fun getContentPosition(): Long = activeDeck.player.contentPosition

    override fun getContentBufferedPosition(): Long = activeDeck.player.contentBufferedPosition

    override fun getAudioAttributes(): AudioAttributes = activeDeck.player.audioAttributes

    override fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        if (masterVolume == clamped) return
        masterVolume = clamped
        activeDeck.player.volume = activeFadeLevel * masterVolume
        secondaryDeck?.player?.volume = secondaryFadeLevel * masterVolume
        for (l in listeners) l.onVolumeChanged(clamped)
    }

    override fun getVolume(): Float = masterVolume

    override fun getDeviceInfo(): DeviceInfo = activeDeck.player.deviceInfo

    override fun getDeviceVolume(): Int = activeDeck.player.deviceVolume

    override fun isDeviceMuted(): Boolean = activeDeck.player.isDeviceMuted

    override fun setDeviceVolume(volume: Int, flags: Int) {
        activeDeck.player.setDeviceVolume(volume, flags)
    }

    override fun increaseDeviceVolume(flags: Int) {
        activeDeck.player.increaseDeviceVolume(flags)
    }

    override fun decreaseDeviceVolume(flags: Int) {
        activeDeck.player.decreaseDeviceVolume(flags)
    }

    override fun setDeviceMuted(muted: Boolean, flags: Int) {
        activeDeck.player.setDeviceMuted(muted, flags)
    }


    companion object {
        private const val FADE_TICK_MS = 16L
        private const val PRELOAD_LEAD_MS = 2_500L
        private const val MIN_TRACK_REAL_DURATION_MS = 4_000L
        private const val SOFT_FADE_IN_MS = 850L
        private const val MANUAL_CROSSFADE_MS = 340L
        private const val MANUAL_SINGLE_FADE_IN_MS = 220L

        const val EXTRA_MANUAL_QUEUE_ENTRY_ID = "fvk_manual_queue_entry_id"
        fun getManualQueueEntryId(item: MediaItem?): Long? {
            val id = item?.mediaMetadata?.extras?.getLong(EXTRA_MANUAL_QUEUE_ENTRY_ID, -1L) ?: -1L
            return if (id > 0L) id else null
        }

        fun create(context: Context, userPrefs: UserPreferences): DualDeckPlayer {
            val appContext = context.applicationContext
            val deckA = createDeck(appContext, initialVisualsEnabled = true)
            return DualDeckPlayer(appContext, userPrefs, deckA)
        }

        private fun createDeck(context: Context, initialVisualsEnabled: Boolean): Deck {
            val processor = FvkAudioProcessor(initialVisualsEnabled = initialVisualsEnabled)
            val renderersFactory = object : DefaultRenderersFactory(context) {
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
            val player = ExoPlayer.Builder(context, renderersFactory).build()
            return Deck(player, processor)
        }
    }
}