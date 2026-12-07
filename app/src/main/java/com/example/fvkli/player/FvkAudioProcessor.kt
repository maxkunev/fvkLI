package com.example.fvkli.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import com.example.fvkli.data.TrackStorage
import com.example.fvkli.models.Track
import com.example.fvkli.models.TrackAudioEffects
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

class AudioVisualFrame(
    val beatEnergy: Float = 0f,
    val bars: FloatArray = EMPTY_BARS
) {
    companion object {
        const val BAR_COUNT = 39
        val EMPTY_BARS = FloatArray(BAR_COUNT)
        val EMPTY = AudioVisualFrame(0f, EMPTY_BARS)
    }
}

@OptIn(UnstableApi::class)
object FvkAudioEngine {

    private const val NORMALIZATION_BOOST_DB = 4.0f

    @Volatile
    private var activeProcessor: FvkAudioProcessor? = null

    @Volatile
    private var reverbEnabled: Boolean = false

    @Volatile
    private var bassEnabled: Boolean = false

    @Volatile
    private var smartNormalizationEnabled: Boolean = false

    @Volatile
    private var currentTrackId: String? = null

    @Volatile
    private var normalizationGainDb: Float = 0f

    private val trackEffectsCache = ConcurrentHashMap<String, TrackAudioEffects>()
    private val trackFilesCache = ConcurrentHashMap<String, File>()
    private val trackGainDbCache = ConcurrentHashMap<String, Float>()
    private val analyzingIds = ConcurrentHashMap.newKeySet<String>()

    private val analysisScope = CoroutineScope(
        SupervisorJob() + Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    )

    private val _visualFrame = MutableStateFlow(AudioVisualFrame.EMPTY)
    val visualFrame: StateFlow<AudioVisualFrame> = _visualFrame.asStateFlow()

    @UnstableApi
    internal fun attachProcessor(processor: FvkAudioProcessor) {
        activeProcessor = processor
        processor.setDspParameters(
            reverb = reverbEnabled,
            bass = bassEnabled,
            gainDb = normalizationGainDb
        )
    }

    @UnstableApi
    internal fun detachProcessor(processor: FvkAudioProcessor) {
        if (activeProcessor === processor) {
            activeProcessor = null
        }
        _visualFrame.value = AudioVisualFrame.EMPTY
    }

    fun syncTrackEffects(tracks: List<Track>) {
        val validIds = tracks.map { it.id }.toSet()
        trackEffectsCache.keys.retainAll(validIds)
        trackFilesCache.keys.retainAll(validIds)
        trackGainDbCache.keys.retainAll(validIds)

        tracks.forEach { track ->
            trackEffectsCache[track.id] = AudioPlayer.sanitizeEffects(track.audioEffects)
            trackFilesCache[track.id] = track.file
            track.gainDb?.let { trackGainDbCache[track.id] = it }
        }
    }

    fun putTrackEffects(
        trackId: String,
        effects: TrackAudioEffects,
        file: File? = null,
        gainDb: Float? = null
    ) {
        trackEffectsCache[trackId] = AudioPlayer.sanitizeEffects(effects)
        if (file != null) trackFilesCache[trackId] = file
        if (gainDb != null) trackGainDbCache[trackId] = gainDb
    }

    fun removeTrackEffects(trackId: String) {
        trackEffectsCache.remove(trackId)
        trackFilesCache.remove(trackId)
        trackGainDbCache.remove(trackId)
    }

    fun getTrackEffects(trackId: String): TrackAudioEffects {
        return trackEffectsCache[trackId] ?: TrackAudioEffects()
    }

    private fun resolveEffectiveGainDb(trackId: String): Float {
        val baseGainDb = trackGainDbCache[trackId] ?: return 0f
        return (baseGainDb + NORMALIZATION_BOOST_DB).coerceIn(-10f, 11f)
    }

    fun getEffectiveGainDb(trackId: String): Float {
        return if (smartNormalizationEnabled) resolveEffectiveGainDb(trackId) else 0f
    }
    @UnstableApi
    fun setSmartNormalizationEnabled(context: Context?, enabled: Boolean) {
        smartNormalizationEnabled = enabled
        val activeId = currentTrackId
        val gainDb = if (enabled && activeId != null) {
            resolveEffectiveGainDb(activeId)
        } else {
            0f
        }
        pushDsp(reverbEnabled, bassEnabled, gainDb)

        if (enabled && activeId != null && context != null) {
            scheduleGainAnalysis(context, activeId)
        }
    }

    @UnstableApi
    fun applyEffectsForTrack(
        context: Context?,
        trackId: String?,
        effects: TrackAudioEffects,
        nextTrackId: String? = null
    ) {
        currentTrackId = trackId
        if (trackId == null) {
            pushDsp(reverb = false, bass = false, gainDb = 0f)
            _visualFrame.value = AudioVisualFrame.EMPTY
            return
        }

        val gainDb = if (smartNormalizationEnabled) {
            resolveEffectiveGainDb(trackId)
        } else {
            0f
        }
        pushDsp(
            reverb = effects.reverbEnabled,
            bass = effects.bassEnabled,
            gainDb = gainDb
        )

        if (smartNormalizationEnabled && context != null) {
            scheduleGainAnalysis(context, trackId)
            if (nextTrackId != null) {
                scheduleGainAnalysis(context, nextTrackId)
            }
        }
    }

    @UnstableApi
    fun prefetchGainIfNeeded(context: Context?, trackId: String?) {
        if (!smartNormalizationEnabled || context == null || trackId == null) return
        scheduleGainAnalysis(context, trackId)
    }

    @UnstableApi
    fun resetDsp() {
        currentTrackId = null
        pushDsp(reverb = false, bass = false, gainDb = 0f)
        _visualFrame.value = AudioVisualFrame.EMPTY
    }

    @UnstableApi
    private fun pushDsp(reverb: Boolean, bass: Boolean, gainDb: Float) {
        reverbEnabled = reverb
        bassEnabled = bass
        normalizationGainDb = gainDb
        activeProcessor?.setDspParameters(
            reverb = reverb,
            bass = bass,
            gainDb = gainDb
        )
    }

    @UnstableApi
    private fun scheduleGainAnalysis(context: Context, trackId: String) {
        if (!smartNormalizationEnabled || trackGainDbCache.containsKey(trackId)) return
        val file = trackFilesCache[trackId] ?: return
        if (!analyzingIds.add(trackId)) return

        val appContext = context.applicationContext
        analysisScope.launch {
            try {
                val gainDb = LoudnessAnalyzer.analyzeGainDb(file) ?: return@launch
                trackGainDbCache[trackId] = gainDb
                TrackStorage.updateTrackGainDbSync(appContext, trackId, gainDb)

                if (currentTrackId == trackId && smartNormalizationEnabled) {
                    pushDsp(reverbEnabled, bassEnabled, resolveEffectiveGainDb(trackId))
                }
            } finally {
                analyzingIds.remove(trackId)
            }
        }
    }

    internal fun hasVisualObservers(): Boolean = _visualFrame.subscriptionCount.value > 0

    internal fun publishVisualFrame(frame: AudioVisualFrame) {
        _visualFrame.value = frame
    }
}

@UnstableApi
class FvkAudioProcessorChain(
    fvkAudioProcessor: FvkAudioProcessor
) : AudioProcessorChain {

    private val silenceSkippingAudioProcessor = SilenceSkippingAudioProcessor()
    private val varispeedAudioProcessor = FvkVarispeedProcessor()
    private val sonicAudioProcessor = SonicAudioProcessor()
    private val processors: Array<AudioProcessor> = arrayOf(
        silenceSkippingAudioProcessor,
        varispeedAudioProcessor,
        sonicAudioProcessor,
        fvkAudioProcessor
    )

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        val speed = playbackParameters.speed
        val pitch = playbackParameters.pitch
        val useVarispeed = abs(speed - pitch) < 0.001f && abs(speed - 1f) > 0.001f

        if (useVarispeed) {
            varispeedAudioProcessor.setRate(speed)
            sonicAudioProcessor.setSpeed(1f)
            sonicAudioProcessor.setPitch(1f)
        } else {
            varispeedAudioProcessor.setRate(1f)
            sonicAudioProcessor.setSpeed(speed)
            sonicAudioProcessor.setPitch(pitch)
        }
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
        silenceSkippingAudioProcessor.setEnabled(skipSilenceEnabled)
        return skipSilenceEnabled
    }

    override fun getMediaDuration(playoutDuration: Long): Long {
        return when {
            varispeedAudioProcessor.isActive() ->
                varispeedAudioProcessor.getMediaDuration(playoutDuration)
            sonicAudioProcessor.isActive() ->
                sonicAudioProcessor.getMediaDuration(playoutDuration)
            else -> playoutDuration
        }
    }

    override fun getSkippedOutputFrameCount(): Long = silenceSkippingAudioProcessor.skippedFrames
}

@UnstableApi
private class FvkVarispeedProcessor : AudioProcessor {

    @Volatile private var pendingRate = 1.0
    @Volatile private var activeRate = 1.0
    @Volatile private var inputFrameCount = 0L
    @Volatile private var outputFrameCount = 0L

    private var pendingInputAudioFormat = AudioFormat.NOT_SET
    private var pendingOutputAudioFormat = AudioFormat.NOT_SET
    private var inputAudioFormat = AudioFormat.NOT_SET
    private var outputAudioFormat = AudioFormat.NOT_SET

    private var sampleRate = 44100
    private var channelCount = 2
    private var inputEnded = false

    private val aaFilter1 = StereoBiquadFilter()
    private val aaFilter2 = StereoBiquadFilter()
    private var useAntiAlias = false

    private var bufL = FloatArray(4096)
    private var bufR = FloatArray(4096)
    private var bufferedFrames = 0
    private var readPos = 0.0

    private var outSamples = ShortArray(8192)
    private var outBufferedSamples = 0
    private var byteBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER

    fun setRate(rate: Float) {
        pendingRate = rate.toDouble().coerceIn(0.25, 4.0)
    }

    fun getMediaDuration(playoutDuration: Long): Long {
        val outFrames = outputFrameCount
        val inFrames = inputFrameCount
        return if (outFrames >= 1024L && inFrames > 0L) {
            Util.scaleLargeTimestamp(playoutDuration, inFrames, outFrames)
        } else {
            (playoutDuration.toDouble() * activeRate).toLong()
        }
    }

    @Throws(UnhandledAudioFormatException::class)
    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        if (inputAudioFormat.channelCount !in 1..2) {
            pendingInputAudioFormat = AudioFormat.NOT_SET
            pendingOutputAudioFormat = AudioFormat.NOT_SET
            return AudioFormat.NOT_SET
        }
        pendingInputAudioFormat = inputAudioFormat
        pendingOutputAudioFormat = inputAudioFormat
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return pendingOutputAudioFormat != AudioFormat.NOT_SET && abs(pendingRate - 1.0) > 0.001
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0 || inputEnded) return

        val ch = channelCount
        val bytesPerFrame = ch * 2
        val inFrames = remaining / bytesPerFrame
        if (inFrames <= 0) return

        ensureInputCapacity(bufferedFrames + inFrames + TAPS)

        if (ch == 2) {
            if (useAntiAlias) {
                for (i in 0 until inFrames) {
                    val l = inputBuffer.short * INV_SHORT_MAX
                    val r = inputBuffer.short * INV_SHORT_MAX
                    bufL[bufferedFrames] = aaFilter2.processLeft(aaFilter1.processLeft(l))
                    bufR[bufferedFrames] = aaFilter2.processRight(aaFilter1.processRight(r))
                    bufferedFrames++
                }
            } else {
                for (i in 0 until inFrames) {
                    bufL[bufferedFrames] = inputBuffer.short * INV_SHORT_MAX
                    bufR[bufferedFrames] = inputBuffer.short * INV_SHORT_MAX
                    bufferedFrames++
                }
            }
        } else {
            if (useAntiAlias) {
                for (i in 0 until inFrames) {
                    val m = inputBuffer.short * INV_SHORT_MAX
                    bufL[bufferedFrames] = aaFilter2.processLeft(aaFilter1.processLeft(m))
                    bufferedFrames++
                }
            } else {
                for (i in 0 until inFrames) {
                    bufL[bufferedFrames] = inputBuffer.short * INV_SHORT_MAX
                    bufferedFrames++
                }
            }
        }

        val trailing = remaining - inFrames * bytesPerFrame
        for (i in 0 until trailing) {
            inputBuffer.get()
        }

        inputFrameCount += inFrames
        renderAvailableToInternalBuffer(activeRate, ch)
    }

    override fun queueEndOfStream() {
        if (inputEnded) return
        inputEnded = true

        val rate = activeRate
        if (abs(rate - 1.0) <= 0.001 || bufferedFrames <= PRE_PAD_FRAMES) return

        ensureInputCapacity(bufferedFrames + HALF_TAPS)
        for (i in 0 until HALF_TAPS) {
            bufL[bufferedFrames] = 0f
            bufR[bufferedFrames] = 0f
            bufferedFrames++
        }
        renderAvailableToInternalBuffer(rate, channelCount)
    }

    override fun getOutput(): ByteBuffer {
        val count = outBufferedSamples
        if (count <= 0) return AudioProcessor.EMPTY_BUFFER

        val bytes = count * 2
        if (byteBuffer.capacity() < bytes) {
            byteBuffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
        } else {
            byteBuffer.clear()
        }
        for (i in 0 until count) {
            byteBuffer.putShort(outSamples[i])
        }
        byteBuffer.flip()
        outBufferedSamples = 0
        return byteBuffer
    }

    override fun isEnded(): Boolean = inputEnded && outBufferedSamples == 0

    override fun flush() {
        inputAudioFormat = pendingInputAudioFormat
        outputAudioFormat = pendingOutputAudioFormat
        inputEnded = false
        outBufferedSamples = 0
        if (inputAudioFormat != AudioFormat.NOT_SET) {
            sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
            channelCount = inputAudioFormat.channelCount
        }
        resetResamplerState()
    }

    override fun reset() {
        pendingRate = 1.0
        activeRate = 1.0
        pendingInputAudioFormat = AudioFormat.NOT_SET
        pendingOutputAudioFormat = AudioFormat.NOT_SET
        inputAudioFormat = AudioFormat.NOT_SET
        outputAudioFormat = AudioFormat.NOT_SET
        inputEnded = false
        outBufferedSamples = 0
        bufferedFrames = 0
        readPos = 0.0
        inputFrameCount = 0L
        outputFrameCount = 0L
        aaFilter1.clear()
        aaFilter2.clear()
        byteBuffer = AudioProcessor.EMPTY_BUFFER
    }

    private fun renderAvailableToInternalBuffer(rate: Double, ch: Int) {
        val available = bufferedFrames - HALF_TAPS - readPos
        if (available <= 0.0) return

        val estimatedFrames = (available / rate).toInt().coerceAtLeast(0) + 8
        ensureOutputCapacity(outBufferedSamples + estimatedFrames * ch)

        var producedFrames = 0
        if (ch == 2) {
            while (true) {
                val k = floor(readPos).toInt()
                if (k + HALF_TAPS >= bufferedFrames) break

                val frac = readPos - k
                val phase = (frac * NUM_PHASES).toInt().coerceIn(0, NUM_PHASES - 1)
                val tableBase = phase * TAPS
                val sampleBase = k - PRE_PAD_FRAMES

                var outL = 0f
                var outR = 0f
                for (t in 0 until TAPS) {
                    val c = SINC_TABLE[tableBase + t]
                    val idx = sampleBase + t
                    outL += bufL[idx] * c
                    outR += bufR[idx] * c
                }

                ensureOutputCapacity(outBufferedSamples + 2)
                outSamples[outBufferedSamples++] = floatToShort(outL)
                outSamples[outBufferedSamples++] = floatToShort(outR)
                readPos += rate
                producedFrames++
            }
        } else {
            while (true) {
                val k = floor(readPos).toInt()
                if (k + HALF_TAPS >= bufferedFrames) break

                val frac = readPos - k
                val phase = (frac * NUM_PHASES).toInt().coerceIn(0, NUM_PHASES - 1)
                val tableBase = phase * TAPS
                val sampleBase = k - PRE_PAD_FRAMES

                var outM = 0f
                for (t in 0 until TAPS) {
                    outM += bufL[sampleBase + t] * SINC_TABLE[tableBase + t]
                }

                ensureOutputCapacity(outBufferedSamples + 1)
                outSamples[outBufferedSamples++] = floatToShort(outM)
                readPos += rate
                producedFrames++
            }
        }

        outputFrameCount += producedFrames

        val kNext = floor(readPos).toInt()
        val discard = (kNext - PRE_PAD_FRAMES).coerceIn(0, bufferedFrames)
        if (discard > 0) {
            val keep = bufferedFrames - discard
            if (keep > 0) {
                System.arraycopy(bufL, discard, bufL, 0, keep)
                if (ch == 2) {
                    System.arraycopy(bufR, discard, bufR, 0, keep)
                }
            }
            bufferedFrames = keep
            readPos -= discard
        }
    }

    private fun ensureInputCapacity(required: Int) {
        if (required <= bufL.size) return
        val nextSize = maxOf(required, bufL.size * 2)
        bufL = bufL.copyOf(nextSize)
        bufR = bufR.copyOf(nextSize)
    }

    private fun ensureOutputCapacity(required: Int) {
        if (required <= outSamples.size) return
        val nextSize = maxOf(required, outSamples.size * 2)
        outSamples = outSamples.copyOf(nextSize)
    }

    private fun resetResamplerState() {
        activeRate = pendingRate
        inputFrameCount = 0L
        outputFrameCount = 0L
        useAntiAlias = activeRate > 1.001

        if (useAntiAlias) {
            val cutoffHz = (sampleRate * 0.44 / activeRate).coerceIn(1000.0, sampleRate * 0.45)
            aaFilter1.configureLowPass(sampleRate, cutoffHz, q = 0.54119610)
            aaFilter2.configureLowPass(sampleRate, cutoffHz, q = 1.30656296)
        } else {
            aaFilter1.clear()
            aaFilter2.clear()
        }

        for (i in 0 until PRE_PAD_FRAMES) {
            bufL[i] = 0f
            bufR[i] = 0f
        }
        bufferedFrames = PRE_PAD_FRAMES
        readPos = PRE_PAD_FRAMES.toDouble()
    }

    private fun floatToShort(sample: Float): Short {
        if (!sample.isFinite()) return 0
        return (sample * 32767f).toInt().coerceIn(-32768, 32767).toShort()
    }

    companion object {
        private const val INV_SHORT_MAX = 1f / 32768f
        private const val TAPS = 8
        private const val HALF_TAPS = 4
        private const val PRE_PAD_FRAMES = HALF_TAPS - 1
        private const val NUM_PHASES = 512

        private val SINC_TABLE: FloatArray = FloatArray(NUM_PHASES * TAPS).also { table ->
            for (p in 0 until NUM_PHASES) {
                val frac = p.toDouble() / NUM_PHASES
                var sum = 0.0
                val offset = p * TAPS
                for (t in 0 until TAPS) {
                    val m = t - PRE_PAD_FRAMES
                    val d = frac - m
                    val sinc = if (abs(d) < 1e-9) 1.0 else sin(PI * d) / (PI * d)
                    val u = (d + HALF_TAPS) / TAPS
                    val window = if (u <= 0.0 || u >= 1.0) {
                        0.0
                    } else {
                        0.42 - 0.5 * cos(2.0 * PI * u) + 0.08 * cos(4.0 * PI * u)
                    }
                    val coeff = sinc * window
                    table[offset + t] = coeff.toFloat()
                    sum += coeff
                }
                if (sum > 1e-9) {
                    val invSum = (1.0 / sum).toFloat()
                    for (t in 0 until TAPS) {
                        table[offset + t] *= invSum
                    }
                }
            }
        }
    }
}

@UnstableApi
class FvkAudioProcessor(
    initialVisualsEnabled: Boolean = true,
    private val onVisualFrame: ((Long, AudioVisualFrame) -> Unit)? = null
) : BaseAudioProcessor() {

    @Volatile
    private var visualsEnabled: Boolean = initialVisualsEnabled

    fun setVisualsEnabled(enabled: Boolean) {
        visualsEnabled = enabled
    }

    @Volatile private var targetReverbEnabled = false
    @Volatile private var targetBassEnabled = false
    @Volatile private var targetGainLinear = 1f

    private var sampleRate = 44100
    private var channelCount = 2

    private var currentReverbMix = 0f
    private var currentBassMix = 0f
    private var currentGainLinear = 1f
    private var smoothCoeff = 0.001f

    private var reverbBuffersDirty = false
    private var bassFiltersDirty = false

    private var bassBoost = StereoBassBoost(44100)
    private var stereoReverb = StereoDattorroReverb(44100)

    private var visualAnalyzer = AudioVisualAnalyzer(
        sampleRate = 44100,
        delayFrames = if (onVisualFrame != null) 1 else 5,
        onFrame = onVisualFrame
    )




    fun setDspParameters(reverb: Boolean, bass: Boolean, gainDb: Float) {
        targetReverbEnabled = reverb
        targetBassEnabled = bass
        val clampedDb = gainDb.coerceIn(-12f, 12f)
        targetGainLinear = 10.0.pow(clampedDb / 20.0).toFloat()
    }

    @Throws(UnhandledAudioFormatException::class)
    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        if (inputAudioFormat.channelCount !in 1..2) {
            return AudioFormat.NOT_SET
        }

        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        channelCount = inputAudioFormat.channelCount
        smoothCoeff = (1.0 - exp(-1.0 / (0.022 * sampleRate))).toFloat()

        bassBoost = StereoBassBoost(sampleRate)
        stereoReverb = StereoDattorroReverb(sampleRate)
        visualAnalyzer = AudioVisualAnalyzer(sampleRate)

        currentReverbMix = if (targetReverbEnabled) 1f else 0f
        currentBassMix = if (targetBassEnabled) 1f else 0f
        currentGainLinear = targetGainLinear
        reverbBuffersDirty = false
        bassFiltersDirty = false

        visualAnalyzer = AudioVisualAnalyzer(
            sampleRate = sampleRate,
            delayFrames = if (onVisualFrame != null) 1 else 5,
            onFrame = onVisualFrame
        )

        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val channels = channelCount
        val bytesPerFrame = channels * 2
        val frameCount = remaining / bytesPerFrame

        val reverbOn = targetReverbEnabled
        val bassOn = targetBassEnabled
        val targetRev = if (reverbOn) 1f else 0f
        val targetBass = if (bassOn) 1f else 0f
        val targetGain = targetGainLinear
        val observeVisuals = visualsEnabled && (onVisualFrame != null || FvkAudioEngine.hasVisualObservers())

        val isDspIdle = !reverbOn && !bassOn &&
                currentReverbMix < 0.0005f &&
                currentBassMix < 0.0005f &&
                abs(targetGain - 1f) < 0.001f &&
                abs(currentGainLinear - 1f) < 0.001f

        if (isDspIdle) {
            if (reverbBuffersDirty) {
                stereoReverb.clear()
                reverbBuffersDirty = false
            }
            if (bassFiltersDirty) {
                bassBoost.clear()
                bassFiltersDirty = false
            }

            if (observeVisuals) {
                val peek = inputBuffer.duplicate().order(inputBuffer.order())
                if (channels == 2) {
                    for (i in 0 until frameCount) {
                        val l = peek.short * INV_SHORT_MAX
                        val r = peek.short * INV_SHORT_MAX
                        visualAnalyzer.processSample((l + r) * 0.5f)
                    }
                } else {
                    for (i in 0 until frameCount) {
                        visualAnalyzer.processSample(peek.short * INV_SHORT_MAX)
                    }
                }
            }

            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val alpha = smoothCoeff

        if (channels == 2) {
            for (i in 0 until frameCount) {
                currentReverbMix += (targetRev - currentReverbMix) * alpha
                currentBassMix += (targetBass - currentBassMix) * alpha
                currentGainLinear += (targetGain - currentGainLinear) * alpha

                var left = inputBuffer.short * INV_SHORT_MAX
                var right = inputBuffer.short * INV_SHORT_MAX

                val bMix = currentBassMix
                if (bMix > 0.0005f) {
                    bassBoost.processStereo(left, right, bMix)
                    left = bassBoost.outL
                    right = bassBoost.outR
                    bassFiltersDirty = true
                } else if (bassFiltersDirty) {
                    bassBoost.clear()
                    bassFiltersDirty = false
                }

                val rMix = currentReverbMix
                if (rMix > 0.0005f) {
                    stereoReverb.processStereo(left, right)
                    val dryGain = 1f - 0.14f * rMix
                    val wetGain = 0.52f * rMix
                    left = left * dryGain + stereoReverb.outL * wetGain
                    right = right * dryGain + stereoReverb.outR * wetGain
                    reverbBuffersDirty = true
                } else if (reverbBuffersDirty) {
                    stereoReverb.clear()
                    reverbBuffersDirty = false
                }

                left = softClip(left * currentGainLinear)
                right = softClip(right * currentGainLinear)

                if (observeVisuals) {
                    visualAnalyzer.processSample((left + right) * 0.5f)
                }

                outputBuffer.putShort(floatToShort(left))
                outputBuffer.putShort(floatToShort(right))
            }
        } else {
            for (i in 0 until frameCount) {
                currentReverbMix += (targetRev - currentReverbMix) * alpha
                currentBassMix += (targetBass - currentBassMix) * alpha
                currentGainLinear += (targetGain - currentGainLinear) * alpha

                var mono = inputBuffer.short * INV_SHORT_MAX

                val bMix = currentBassMix
                if (bMix > 0.0005f) {
                    mono = bassBoost.processMono(mono, bMix)
                    bassFiltersDirty = true
                } else if (bassFiltersDirty) {
                    bassBoost.clear()
                    bassFiltersDirty = false
                }

                val rMix = currentReverbMix
                if (rMix > 0.0005f) {
                    stereoReverb.processStereo(mono, mono)
                    val dryGain = 1f - 0.14f * rMix
                    val wetGain = 0.52f * rMix
                    mono = mono * dryGain + (stereoReverb.outL + stereoReverb.outR) * 0.5f * wetGain
                    reverbBuffersDirty = true
                } else if (reverbBuffersDirty) {
                    stereoReverb.clear()
                    reverbBuffersDirty = false
                }

                mono = softClip(mono * currentGainLinear)

                if (observeVisuals) {
                    visualAnalyzer.processSample(mono)
                }

                outputBuffer.putShort(floatToShort(mono))
            }
        }

        val trailing = remaining - frameCount * bytesPerFrame
        for (i in 0 until trailing) {
            outputBuffer.put(inputBuffer.get())
        }

        outputBuffer.flip()
    }

    override fun onFlush() {
        bassBoost.clear()
        stereoReverb.clear()
        if (visualsEnabled) {
            visualAnalyzer.reset()
        }
        reverbBuffersDirty = false
        bassFiltersDirty = false
        currentReverbMix = if (targetReverbEnabled) 1f else 0f
        currentBassMix = if (targetBassEnabled) 1f else 0f
        currentGainLinear = targetGainLinear
    }

    override fun onReset() {
        onFlush()
    }

    private fun softClip(x: Float): Float {
        val ax = abs(x)
        if (ax <= CLIP_KNEE) return x
        val excess = (ax - CLIP_KNEE) / CLIP_HEADROOM
        val shaped = CLIP_KNEE + CLIP_HEADROOM * tanh(excess.toDouble()).toFloat()
        return if (x >= 0f) shaped else -shaped
    }

    private fun floatToShort(sample: Float): Short {
        if (!sample.isFinite()) return 0
        val scaled = (sample * 32767f).toInt().coerceIn(-32768, 32767)
        return scaled.toShort()
    }

    companion object {
        private const val INV_SHORT_MAX = 1f / 32768f
        private const val CLIP_KNEE = 0.88f
        private const val CLIP_HEADROOM = 0.115f
    }
}

private inline fun sanitizeSignal(v: Float): Float =
    if (!v.isFinite() || (v > -1e-18f && v < 1e-18f)) 0f else v

private class StereoBiquadFilter {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f

    private var lz1 = 0f
    private var lz2 = 0f
    private var rz1 = 0f
    private var rz2 = 0f

    fun configureLowPass(sampleRate: Int, freqHz: Double, q: Double) {
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)

        val nb0 = (1.0 - cosW0) * 0.5
        val nb1 = 1.0 - cosW0
        val nb2 = (1.0 - cosW0) * 0.5
        val na0 = 1.0 + alpha
        val na1 = -2.0 * cosW0
        val na2 = 1.0 - alpha

        setNormalized(nb0, nb1, nb2, na0, na1, na2)
    }

    fun configureHighPass(sampleRate: Int, freqHz: Double, q: Double) {
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)

        val nb0 = (1.0 + cosW0) * 0.5
        val nb1 = -(1.0 + cosW0)
        val nb2 = (1.0 + cosW0) * 0.5
        val na0 = 1.0 + alpha
        val na1 = -2.0 * cosW0
        val na2 = 1.0 - alpha

        setNormalized(nb0, nb1, nb2, na0, na1, na2)
    }

    fun configureLowShelf(sampleRate: Int, freqHz: Double, gainDb: Double, q: Double) {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        val nb0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
        val nb1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
        val nb2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
        val na0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
        val na1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
        val na2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha

        setNormalized(nb0, nb1, nb2, na0, na1, na2)
    }

    fun configurePeaking(sampleRate: Int, freqHz: Double, gainDb: Double, q: Double) {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * q)

        val nb0 = 1.0 + alpha * a
        val nb1 = -2.0 * cosW0
        val nb2 = 1.0 - alpha * a
        val na0 = 1.0 + alpha / a
        val na1 = -2.0 * cosW0
        val na2 = 1.0 - alpha / a

        setNormalized(nb0, nb1, nb2, na0, na1, na2)
    }

    private fun setNormalized(nb0: Double, nb1: Double, nb2: Double, na0: Double, na1: Double, na2: Double) {
        b0 = (nb0 / na0).toFloat()
        b1 = (nb1 / na0).toFloat()
        b2 = (nb2 / na0).toFloat()
        a1 = (na1 / na0).toFloat()
        a2 = (na2 / na0).toFloat()
        clear()
    }

    fun processLeft(x: Float): Float {
        val y = b0 * x + lz1
        if (!y.isFinite()) {
            lz1 = 0f
            lz2 = 0f
            return 0f
        }
        lz1 = sanitizeSignal(b1 * x - a1 * y + lz2)
        lz2 = sanitizeSignal(b2 * x - a2 * y)
        return y
    }

    fun processRight(x: Float): Float {
        val y = b0 * x + rz1
        if (!y.isFinite()) {
            rz1 = 0f
            rz2 = 0f
            return 0f
        }
        rz1 = sanitizeSignal(b1 * x - a1 * y + rz2)
        rz2 = sanitizeSignal(b2 * x - a2 * y)
        return y
    }

    fun clear() {
        lz1 = 0f
        lz2 = 0f
        rz1 = 0f
        rz2 = 0f
    }
}

private class StereoBassBoost(sampleRate: Int) {

    private val subsonicHp = StereoBiquadFilter()
    private val lowShelf = StereoBiquadFilter()
    private val kickPeak = StereoBiquadFilter()

    var outL: Float = 0f
        private set
    var outR: Float = 0f
        private set

    init {
        subsonicHp.configureHighPass(sampleRate, freqHz = 32.0, q = 0.70710678)
        lowShelf.configureLowShelf(sampleRate, freqHz = 115.0, gainDb = 3.8, q = 0.72)
        kickPeak.configurePeaking(sampleRate, freqHz = 68.0, gainDb = 1.6, q = 0.95)
    }

    fun processStereo(inL: Float, inR: Float, mix: Float) {
        val cleanL = subsonicHp.processLeft(inL)
        val cleanR = subsonicHp.processRight(inR)

        val eqL = kickPeak.processLeft(lowShelf.processLeft(cleanL))
        val eqR = kickPeak.processRight(lowShelf.processRight(cleanR))

        val boostedL = fruitySoftClip(eqL)
        val boostedR = fruitySoftClip(eqR)

        val inv = 1f - mix
        outL = inL * inv + boostedL * mix
        outR = inR * inv + boostedR * mix
    }

    fun processMono(input: Float, mix: Float): Float {
        val clean = subsonicHp.processLeft(input)
        val eq = kickPeak.processLeft(lowShelf.processLeft(clean))
        val boosted = fruitySoftClip(eq)
        return input * (1f - mix) + boosted * mix
    }

    private fun fruitySoftClip(x: Float): Float {
        val ax = abs(x)
        if (ax <= BOOST_CLIP_KNEE) return x
        val excess = (ax - BOOST_CLIP_KNEE) / BOOST_CLIP_HEADROOM
        val shaped = BOOST_CLIP_KNEE + BOOST_CLIP_HEADROOM * tanh(excess.toDouble()).toFloat()
        return if (x >= 0f) shaped else -shaped
    }

    fun clear() {
        subsonicHp.clear()
        lowShelf.clear()
        kickPeak.clear()
        outL = 0f
        outR = 0f
    }

    companion object {
        private const val BOOST_CLIP_KNEE = 0.78f
        private const val BOOST_CLIP_HEADROOM = 0.20f
    }
}

private class StereoDattorroReverb(sampleRate: Int) {

    private class DelayLine(size: Int) {
        private val buffer = FloatArray(size.coerceAtLeast(16))
        private var writeIdx = 0

        fun write(sample: Float) {
            buffer[writeIdx] = sanitizeSignal(sample)
            writeIdx++
            if (writeIdx >= buffer.size) writeIdx = 0
        }

        fun readEnd(): Float = buffer[writeIdx]

        fun readAt(offset: Int): Float {
            val safeOffset = offset.coerceIn(1, buffer.size - 1)
            var idx = writeIdx - safeOffset
            if (idx < 0) idx += buffer.size
            return buffer[idx]
        }

        fun clear() {
            buffer.fill(0f)
            writeIdx = 0
        }
    }

    private class SimpleAllpass(size: Int, private val gain: Float) {
        private val buffer = FloatArray(size.coerceAtLeast(16))
        private var idx = 0

        fun process(input: Float): Float {
            val delayed = buffer[idx]
            val v = sanitizeSignal(input - gain * delayed)
            buffer[idx] = v
            idx++
            if (idx >= buffer.size) idx = 0
            return sanitizeSignal(delayed + gain * v)
        }

        fun readAt(offset: Int): Float {
            val safeOffset = offset.coerceIn(1, buffer.size - 1)
            var readIdx = idx - safeOffset
            if (readIdx < 0) readIdx += buffer.size
            return buffer[readIdx]
        }

        fun clear() {
            buffer.fill(0f)
            idx = 0
        }
    }

    private class ModulatedAllpass(
        baseDelay: Int,
        private val excursion: Float,
        private val gain: Float,
        lfoFreqHz: Double,
        sampleRate: Int,
        initialPhaseRad: Double
    ) {
        private val safeBase = baseDelay.coerceAtLeast(16)
        private val size = safeBase + excursion.toInt() + 8
        private val buffer = FloatArray(size)
        private var writeIdx = 0

        private val dCos = cos(2.0 * PI * lfoFreqHz / sampleRate).toFloat()
        private val dSin = sin(2.0 * PI * lfoFreqHz / sampleRate).toFloat()
        private var lfoCos = cos(initialPhaseRad).toFloat()
        private var lfoSin = sin(initialPhaseRad).toFloat()
        private var renormCounter = 0

        fun process(input: Float): Float {
            val nextCos = lfoCos * dCos - lfoSin * dSin
            val nextSin = lfoSin * dCos + lfoCos * dSin
            lfoCos = nextCos
            lfoSin = nextSin
            if (++renormCounter >= 1024) {
                renormCounter = 0
                val norm = sqrt(lfoCos * lfoCos + lfoSin * lfoSin)
                if (norm > 1e-6f) {
                    lfoCos /= norm
                    lfoSin /= norm
                }
            }

            val modDelay = (safeBase + lfoSin * excursion).coerceIn(2f, (size - 3).toFloat())
            val dInt = modDelay.toInt()
            val frac = modDelay - dInt
            var i0 = writeIdx - dInt
            if (i0 < 0) i0 += size
            var i1 = i0 - 1
            if (i1 < 0) i1 += size

            val delayed = buffer[i0] * (1f - frac) + buffer[i1] * frac
            val v = sanitizeSignal(input - gain * delayed)
            buffer[writeIdx] = v
            writeIdx++
            if (writeIdx >= size) writeIdx = 0
            return sanitizeSignal(delayed + gain * v)
        }

        fun clear() {
            buffer.fill(0f)
            writeIdx = 0
        }
    }

    private val scale = sampleRate / BASE_RATE
    private fun scaled(baseSamples: Int): Int = (baseSamples * scale).toInt().coerceAtLeast(8)

    private val lowCut = StereoBiquadFilter().apply {
        configureHighPass(sampleRate, freqHz = 260.0, q = 0.707)
    }
    private val highCut = StereoBiquadFilter().apply {
        configureLowPass(sampleRate, freqHz = 5800.0, q = 0.707)
    }

    private val inDiff1 = SimpleAllpass(scaled(142), 0.75f)
    private val inDiff2 = SimpleAllpass(scaled(107), 0.75f)
    private val inDiff3 = SimpleAllpass(scaled(379), 0.625f)
    private val inDiff4 = SimpleAllpass(scaled(277), 0.625f)

    private val modApA = ModulatedAllpass(
        baseDelay = scaled(672),
        excursion = (12.0 * scale).toFloat().coerceAtLeast(1f),
        gain = -0.70f,
        lfoFreqHz = 0.78,
        sampleRate = sampleRate,
        initialPhaseRad = 0.0
    )
    private val delayA1 = DelayLine(scaled(4453))
    private val apA2 = SimpleAllpass(scaled(1800), 0.50f)
    private val delayA2 = DelayLine(scaled(3720))

    private val modApB = ModulatedAllpass(
        baseDelay = scaled(908),
        excursion = (12.0 * scale).toFloat().coerceAtLeast(1f),
        gain = -0.70f,
        lfoFreqHz = 1.07,
        sampleRate = sampleRate,
        initialPhaseRad = PI * 0.5
    )
    private val delayB1 = DelayLine(scaled(4217))
    private val apB2 = SimpleAllpass(scaled(2656), 0.50f)
    private val delayB2 = DelayLine(scaled(3163))

    private val tapL1 = scaled(266)
    private val tapL2 = scaled(2974)
    private val tapL3 = scaled(1913)
    private val tapL4 = scaled(1996)
    private val tapL5 = scaled(1990)
    private val tapL6 = scaled(187)
    private val tapL7 = scaled(1066)

    private val tapR1 = scaled(353)
    private val tapR2 = scaled(3627)
    private val tapR3 = scaled(1228)
    private val tapR4 = scaled(2673)
    private val tapR5 = scaled(2111)
    private val tapR6 = scaled(335)
    private val tapR7 = scaled(121)

    private var dampStateA = 0f
    private var dampStateB = 0f
    private var tankOutA = 0f
    private var tankOutB = 0f

    var outL: Float = 0f
        private set
    var outR: Float = 0f
        private set

    fun processStereo(inL: Float, inR: Float) {
        val mono = (inL + inR) * 0.5f
        val filtered = highCut.processLeft(lowCut.processLeft(mono))

        var d = inDiff1.process(filtered)
        d = inDiff2.process(d)
        d = inDiff3.process(d)
        d = inDiff4.process(d)

        val feedA = d + tankOutB * DECAY
        val feedB = d + tankOutA * DECAY

        var a = modApA.process(feedA)
        delayA1.write(a)
        a = delayA1.readEnd()
        dampStateA = sanitizeSignal(a * ONE_MINUS_DAMP + dampStateA * DAMP)
        a = apA2.process(dampStateA * DECAY)
        delayA2.write(a)
        tankOutA = delayA2.readEnd()

        var b = modApB.process(feedB)
        delayB1.write(b)
        b = delayB1.readEnd()
        dampStateB = sanitizeSignal(b * ONE_MINUS_DAMP + dampStateB * DAMP)
        b = apB2.process(dampStateB * DECAY)
        delayB2.write(b)
        tankOutB = delayB2.readEnd()

        val accL = delayB1.readAt(tapL1) +
                delayB1.readAt(tapL2) -
                apB2.readAt(tapL3) +
                delayB2.readAt(tapL4) -
                delayA1.readAt(tapL5) -
                apA2.readAt(tapL6) -
                delayA2.readAt(tapL7)

        val accR = delayA1.readAt(tapR1) +
                delayA1.readAt(tapR2) -
                apA2.readAt(tapR3) +
                delayA2.readAt(tapR4) -
                delayB1.readAt(tapR5) -
                apB2.readAt(tapR6) -
                delayB2.readAt(tapR7)

        outL = accL * OUTPUT_SCALE
        outR = accR * OUTPUT_SCALE
    }

    fun clear() {
        lowCut.clear()
        highCut.clear()
        inDiff1.clear()
        inDiff2.clear()
        inDiff3.clear()
        inDiff4.clear()
        modApA.clear()
        delayA1.clear()
        apA2.clear()
        delayA2.clear()
        modApB.clear()
        delayB1.clear()
        apB2.clear()
        delayB2.clear()
        dampStateA = 0f
        dampStateB = 0f
        tankOutA = 0f
        tankOutB = 0f
        outL = 0f
        outR = 0f
    }

    companion object {
        private const val BASE_RATE = 29761.0
        private const val DECAY = 0.56f
        private const val DAMP = 0.40f
        private const val ONE_MINUS_DAMP = 1f - DAMP
        private const val OUTPUT_SCALE = 0.34f
    }
}

private class AudioVisualAnalyzer(
    sampleRate: Int,
    private val delayFrames: Int = DELAY_FRAMES,
    private val onFrame: ((Long, AudioVisualFrame) -> Unit)? = null
) {

    private val hopSamples = (sampleRate / 38).coerceIn(512, 2048)
    private val lpAlpha = (1.0 - exp(-2.0 * PI * 125.0 / sampleRate)).toFloat()

    private val pcmRing = FloatArray(FFT_SIZE)
    private var ringWriteIdx = 0
    private var hopCounter = 0

    private var lpState = 0f
    private var lowEnergySum = 0.0
    private var avgLowRms = 0.08f
    private var peakLowRms = 0.14f
    private var specCeiling = 0.42f

    private val fftReal = FloatArray(FFT_SIZE)
    private val fftImag = FloatArray(FFT_SIZE)
    private val bandStartBin = IntArray(BAR_COUNT)
    private val bandEndBin = IntArray(BAR_COUNT)
    private val bandToBarIndex = IntArray(BAR_COUNT)
    private val barSilhouette = FloatArray(BAR_COUNT)

    private val safeDelayFrames = delayFrames.coerceAtLeast(1)
    private val delayBeats = FloatArray(safeDelayFrames)
    private val delayBars = Array(safeDelayFrames) { FloatArray(BAR_COUNT) }
    private var delayWriteIdx = 0
    private var totalSamplesProcessed = 0L

    init {
        val center = BAR_COUNT / 2
        val maxBin = (FFT_SIZE / 2) - 1
        val minFreq = 46.0
        val maxFreq = minOf(10500.0, sampleRate * 0.44)
        val freqRatio = maxFreq / minFreq

        for (b in 0 until BAR_COUNT) {
            val f0 = minFreq * freqRatio.pow(b.toDouble() / BAR_COUNT)
            val f1 = minFreq * freqRatio.pow((b + 1).toDouble() / BAR_COUNT)
            val start = (f0 * FFT_SIZE / sampleRate).toInt().coerceIn(1, maxBin)
            val end = (f1 * FFT_SIZE / sampleRate).toInt().coerceIn(start, maxBin)
            bandStartBin[b] = start
            bandEndBin[b] = end

            // Низкие частоты — в центр, средние и высокие чередуются влево и вправо (естественная асимметрия)
            val barIdx = if (b == 0) {
                center
            } else {
                val step = (b + 1) / 2
                if (b % 2 == 1) (center + step).coerceAtMost(BAR_COUNT - 1)
                else (center - step).coerceAtLeast(0)
            }
            bandToBarIndex[b] = barIdx
        }

        for (i in 0 until BAR_COUNT) {
            val dist = abs(i - center) / center.toFloat()
            barSilhouette[i] = (1f - 0.58f * dist.pow(1.45f)).coerceIn(0.32f, 1f)
        }
    }

    fun processSample(mono: Float) {
        totalSamplesProcessed++
        pcmRing[ringWriteIdx] = mono
        ringWriteIdx = (ringWriteIdx + 1) and FFT_MASK

        lpState = sanitizeSignal(lpState + lpAlpha * (mono - lpState))
        lowEnergySum += (lpState * lpState).toDouble()
        hopCounter++

        if (hopCounter >= hopSamples) {
            analyzeFrame()
            lowEnergySum = 0.0
            hopCounter = 0
        }
    }

    private fun analyzeFrame() {
        val lowRms = sqrt(lowEnergySum / hopCounter.coerceAtLeast(1)).toFloat()
        avgLowRms = avgLowRms * 0.93f + lowRms * 0.07f
        peakLowRms = maxOf(lowRms, peakLowRms * 0.975f, 0.04f)

        val transient = ((lowRms - avgLowRms * 0.84f) / (avgLowRms + 0.025f)).coerceIn(0f, 1.35f)
        val level = (lowRms / peakLowRms).coerceIn(0f, 1f)
        val beatEnergy = (transient * 0.62f + level * 0.38f).coerceIn(0f, 1f).pow(1.22f)

        var rIdx = ringWriteIdx
        for (i in 0 until FFT_SIZE) {
            fftReal[i] = pcmRing[rIdx] * HANN_WINDOW[i]
            fftImag[i] = 0f
            rIdx = (rIdx + 1) and FFT_MASK
        }
        fft(fftReal, fftImag)

        val targetBars = delayBars[delayWriteIdx]
        val invNorm = 1f / (FFT_SIZE * 0.25f)
        var frameMax = 0f

        for (b in 0 until BAR_COUNT) {
            val start = bandStartBin[b]
            val end = bandEndBin[b]
            var peakMag = 0f
            var sumMag = 0f
            for (k in start..end) {
                val re = fftReal[k]
                val im = fftImag[k]
                val m = sqrt(re * re + im * im) * invNorm
                if (m > peakMag) peakMag = m
                sumMag += m
            }
            val avgMag = sumMag / (end - start + 1)
            val tilt = 1f + 0.45f * (b.toFloat() / BAR_COUNT)
            val blended = (peakMag * 0.65f + avgMag * 0.35f) * tilt
            val compressed = ln(1f + blended * 12f)
            if (compressed > frameMax) frameMax = compressed

            val barIdx = bandToBarIndex[b]
            targetBars[barIdx] = compressed
        }

        specCeiling = maxOf(frameMax, specCeiling * 0.985f, 0.30f)
        val invCeil = 1f / specCeiling
        val center = BAR_COUNT / 2

        for (i in 0 until BAR_COUNT) {
            var v = (targetBars[i] * invCeil).coerceIn(0f, 1f)
            val dist = abs(i - center)
            if (dist <= 2) {
                val kickBoost = beatEnergy * (1f - dist * 0.28f) * 0.32f
                v = (v + kickBoost).coerceIn(0f, 1f)
            }
            targetBars[i] = (v.pow(1.18f) * barSilhouette[i]).coerceIn(0f, 1f)
        }

        delayBeats[delayWriteIdx] = beatEnergy

        val publishIdx = (delayWriteIdx + 1) % safeDelayFrames
        delayWriteIdx = publishIdx

        val frame = AudioVisualFrame(
            beatEnergy = delayBeats[publishIdx],
            bars = delayBars[publishIdx].copyOf()
        )
        if (onFrame != null) {
            onFrame.invoke(totalSamplesProcessed, frame)
        } else {
            FvkAudioEngine.publishVisualFrame(frame)
        }

    }

    private fun fft(real: FloatArray, imag: FloatArray) {
        val n = FFT_SIZE
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]
                real[i] = real[j]
                real[j] = tr
                val ti = imag[i]
                imag[i] = imag[j]
                imag[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val half = len shr 1
            val angle = -2.0 * PI / len
            val wLenCos = cos(angle).toFloat()
            val wLenSin = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wCos = 1f
                var wSin = 0f
                for (k in 0 until half) {
                    val u = i + k
                    val v = u + half
                    val vr = real[v] * wCos - imag[v] * wSin
                    val vi = real[v] * wSin + imag[v] * wCos
                    real[v] = real[u] - vr
                    imag[v] = imag[u] - vi
                    real[u] += vr
                    imag[u] += vi
                    val nextCos = wCos * wLenCos - wSin * wLenSin
                    wSin = wCos * wLenSin + wSin * wLenCos
                    wCos = nextCos
                }
                i += len
            }
            len = len shl 1
        }
    }

    fun reset() {
        pcmRing.fill(0f)
        ringWriteIdx = 0
        hopCounter = 0
        lpState = 0f
        lowEnergySum = 0.0
        avgLowRms = 0.08f
        peakLowRms = 0.14f
        specCeiling = 0.42f
        delayBeats.fill(0f)
        delayBars.forEach { it.fill(0f) }
        delayWriteIdx = 0
        totalSamplesProcessed = 0L
        if (onFrame == null) FvkAudioEngine.publishVisualFrame(AudioVisualFrame.EMPTY)
    }

    companion object {
        private const val FFT_SIZE = 1024
        private const val FFT_MASK = FFT_SIZE - 1
        private const val BAR_COUNT = AudioVisualFrame.BAR_COUNT
        private const val DELAY_FRAMES = 5

        private val HANN_WINDOW = FloatArray(FFT_SIZE) { i ->
            (0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
        }
    }
}