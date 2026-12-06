package com.example.fvkli.player

import android.content.Context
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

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

    private val _beatEnergy = MutableStateFlow(0f)
    val beatEnergy: StateFlow<Float> = _beatEnergy.asStateFlow()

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
        _beatEnergy.value = 0f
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
            _beatEnergy.value = 0f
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
        _beatEnergy.value = 0f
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

    internal fun hasBeatObservers(): Boolean = _beatEnergy.subscriptionCount.value > 0

    internal fun publishBeatEnergy(value: Float) {
        _beatEnergy.value = value.coerceIn(0f, 1f)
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
            varispeedAudioProcessor.isResamplingActive ->
                varispeedAudioProcessor.getMediaDuration(playoutDuration)
            sonicAudioProcessor.isActive ->
                sonicAudioProcessor.getMediaDuration(playoutDuration)
            else -> playoutDuration
        }
    }

    override fun getSkippedOutputFrameCount(): Long = silenceSkippingAudioProcessor.skippedFrames
}

@UnstableApi
private class FvkVarispeedProcessor : BaseAudioProcessor() {

    @Volatile private var targetRate = 1.0
    @Volatile private var activeRate = 1.0
    @Volatile private var inputFrameCount = 0L
    @Volatile private var outputFrameCount = 0L

    private var sampleRate = 44100
    private var channelCount = 2

    private val aaFilter1 = StereoBiquadFilter()
    private val aaFilter2 = StereoBiquadFilter()
    private var useAntiAlias = false

    private var bufL = FloatArray(4096)
    private var bufR = FloatArray(4096)
    private var bufferedFrames = 0
    private var readPos = 0.0

    val isResamplingActive: Boolean
        get() = abs(activeRate - 1.0) > 0.001

    fun setRate(rate: Float) {
        targetRate = rate.toDouble().coerceIn(0.25, 4.0)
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
    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        if (inputAudioFormat.channelCount !in 1..2) {
            return AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        channelCount = inputAudioFormat.channelCount
        resetResamplerState()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val rate = activeRate
        if (abs(rate - 1.0) <= 0.001) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val ch = channelCount
        val bytesPerFrame = ch * 2
        val inFrames = remaining / bytesPerFrame
        if (inFrames <= 0) return

        ensureCapacity(bufferedFrames + inFrames + TAPS)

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
        renderAvailableFrames(rate, ch)
    }

    override fun onQueueEndOfStream() {
        val rate = activeRate
        if (abs(rate - 1.0) <= 0.001 || bufferedFrames <= PRE_PAD_FRAMES) return

        ensureCapacity(bufferedFrames + HALF_TAPS)
        for (i in 0 until HALF_TAPS) {
            bufL[bufferedFrames] = 0f
            bufR[bufferedFrames] = 0f
            bufferedFrames++
        }
        renderAvailableFrames(rate, channelCount)
    }

    private fun renderAvailableFrames(rate: Double, ch: Int) {
        val available = bufferedFrames - HALF_TAPS - readPos
        if (available <= 0.0) return

        val maxOutFrames = ceil(available / rate).toInt().coerceAtLeast(0) + 4
        val outputBuffer = replaceOutputBuffer(maxOutFrames * ch * 2)
        var produced = 0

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

                outputBuffer.putShort(floatToShort(outL))
                outputBuffer.putShort(floatToShort(outR))
                readPos += rate
                produced++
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

                outputBuffer.putShort(floatToShort(outM))
                readPos += rate
                produced++
            }
        }

        outputFrameCount += produced
        outputBuffer.flip()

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

    private fun ensureCapacity(required: Int) {
        if (required <= bufL.size) return
        val nextSize = maxOf(required, bufL.size * 2)
        bufL = bufL.copyOf(nextSize)
        bufR = bufR.copyOf(nextSize)
    }

    private fun resetResamplerState() {
        activeRate = targetRate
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

    override fun onFlush() {
        resetResamplerState()
    }

    override fun onReset() {
        resetResamplerState()
    }

    private fun floatToShort(sample: Float): Short {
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
class FvkAudioProcessor : BaseAudioProcessor() {

    @Volatile private var targetReverbEnabled = false
    @Volatile private var targetBassEnabled = false
    @Volatile private var targetGainLinear = 1f

    private var sampleRate = 44100
    private var channelCount = 2

    private var currentReverbMix = 0f
    private var currentBassMix = 0f
    private var currentGainLinear = 1f
    private var smoothCoeff = 0.001f

    private var limiterGain = 1f
    private var limiterReleaseCoeff = 0.0004f

    private var reverbBuffersDirty = false
    private var bassFiltersDirty = false

    private val subShelfFilter = StereoBiquadFilter()
    private val punchPeakFilter = StereoBiquadFilter()
    private var stereoReverb = StereoFreeverb(44100)
    private var beatAnalyzer = BeatEnergyAnalyzer(44100)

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
        limiterReleaseCoeff = (1.0 - exp(-1.0 / (0.060 * sampleRate))).toFloat()
        limiterGain = 1f

        subShelfFilter.configureLowShelf(sampleRate, freqHz = 85.0, gainDb = 6.5, q = 0.707)
        punchPeakFilter.configurePeaking(sampleRate, freqHz = 135.0, gainDb = 2.5, q = 1.1)
        stereoReverb = StereoFreeverb(sampleRate)
        beatAnalyzer = BeatEnergyAnalyzer(sampleRate)

        currentReverbMix = if (targetReverbEnabled) 1f else 0f
        currentBassMix = if (targetBassEnabled) 1f else 0f
        currentGainLinear = targetGainLinear
        reverbBuffersDirty = false
        bassFiltersDirty = false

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
        val observeBeat = FvkAudioEngine.hasBeatObservers()

        val canPureBypass = !reverbOn && !bassOn &&
                currentReverbMix < 0.0005f &&
                currentBassMix < 0.0005f &&
                abs(targetGain - 1f) < 0.001f &&
                abs(currentGainLinear - 1f) < 0.001f &&
                !observeBeat

        if (canPureBypass) {
            if (reverbBuffersDirty) {
                stereoReverb.clear()
                reverbBuffersDirty = false
            }
            if (bassFiltersDirty) {
                subShelfFilter.clear()
                punchPeakFilter.clear()
                bassFiltersDirty = false
            }
            limiterGain = 1f
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val alpha = smoothCoeff
        val relCoeff = limiterReleaseCoeff

        if (channels == 2) {
            for (i in 0 until frameCount) {
                currentReverbMix += (targetRev - currentReverbMix) * alpha
                currentBassMix += (targetBass - currentBassMix) * alpha
                currentGainLinear += (targetGain - currentGainLinear) * alpha

                var left = inputBuffer.short * INV_SHORT_MAX
                var right = inputBuffer.short * INV_SHORT_MAX

                val bMix = currentBassMix
                if (bMix > 0.0005f) {
                    val shelfL = subShelfFilter.processLeft(left)
                    val shelfR = subShelfFilter.processRight(right)
                    val bassL = punchPeakFilter.processLeft(shelfL)
                    val bassR = punchPeakFilter.processRight(shelfR)
                    val invB = 1f - bMix
                    val headroom = 1f - 0.14f * bMix
                    left = (left * invB + bassL * bMix) * headroom
                    right = (right * invB + bassR * bMix) * headroom
                    bassFiltersDirty = true
                } else if (bassFiltersDirty) {
                    subShelfFilter.clear()
                    punchPeakFilter.clear()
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

                left *= currentGainLinear
                right *= currentGainLinear

                val peak = maxOf(abs(left), abs(right))
                val desiredGain = if (peak > LIMITER_THRESHOLD) LIMITER_THRESHOLD / peak else 1f
                limiterGain = if (desiredGain < limiterGain) {
                    desiredGain
                } else {
                    limiterGain + (desiredGain - limiterGain) * relCoeff
                }
                left = (left * limiterGain).coerceIn(-0.995f, 0.995f)
                right = (right * limiterGain).coerceIn(-0.995f, 0.995f)

                if (observeBeat) {
                    beatAnalyzer.processSample((left + right) * 0.5f)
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
                    val bass = punchPeakFilter.processLeft(subShelfFilter.processLeft(mono))
                    val headroom = 1f - 0.14f * bMix
                    mono = (mono * (1f - bMix) + bass * bMix) * headroom
                    bassFiltersDirty = true
                } else if (bassFiltersDirty) {
                    subShelfFilter.clear()
                    punchPeakFilter.clear()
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

                mono *= currentGainLinear
                val peak = abs(mono)
                val desiredGain = if (peak > LIMITER_THRESHOLD) LIMITER_THRESHOLD / peak else 1f
                limiterGain = if (desiredGain < limiterGain) {
                    desiredGain
                } else {
                    limiterGain + (desiredGain - limiterGain) * relCoeff
                }
                mono = (mono * limiterGain).coerceIn(-0.995f, 0.995f)

                if (observeBeat) {
                    beatAnalyzer.processSample(mono)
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
        subShelfFilter.clear()
        punchPeakFilter.clear()
        stereoReverb.clear()
        beatAnalyzer.reset()
        reverbBuffersDirty = false
        bassFiltersDirty = false
        limiterGain = 1f
        currentReverbMix = if (targetReverbEnabled) 1f else 0f
        currentBassMix = if (targetBassEnabled) 1f else 0f
        currentGainLinear = targetGainLinear
    }

    override fun onReset() {
        onFlush()
    }

    private fun floatToShort(sample: Float): Short {
        val scaled = (sample * 32767f).toInt().coerceIn(-32768, 32767)
        return scaled.toShort()
    }

    companion object {
        private const val INV_SHORT_MAX = 1f / 32768f
        private const val LIMITER_THRESHOLD = 0.94f
    }
}

private inline fun undenormalize(v: Float): Float =
    if (v > -1e-18f && v < 1e-18f) 0f else v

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
        lz1 = undenormalize(b1 * x - a1 * y + lz2)
        lz2 = undenormalize(b2 * x - a2 * y)
        return y
    }

    fun processRight(x: Float): Float {
        val y = b0 * x + rz1
        rz1 = undenormalize(b1 * x - a1 * y + rz2)
        rz2 = undenormalize(b2 * x - a2 * y)
        return y
    }

    fun clear() {
        lz1 = 0f
        lz2 = 0f
        rz1 = 0f
        rz2 = 0f
    }
}

private class StereoFreeverb(sampleRate: Int) {

    private class CombFilter(size: Int) {
        private val buffer = FloatArray(size.coerceAtLeast(16))
        private var idx = 0
        private var filterStore = 0f

        fun process(input: Float, feedback: Float, damp1: Float, damp2: Float): Float {
            val output = buffer[idx]
            filterStore = undenormalize(output * damp2 + filterStore * damp1)
            buffer[idx] = undenormalize(input + filterStore * feedback)
            idx++
            if (idx >= buffer.size) idx = 0
            return output
        }

        fun clear() {
            buffer.fill(0f)
            idx = 0
            filterStore = 0f
        }
    }

    private class AllpassFilter(size: Int) {
        private val buffer = FloatArray(size.coerceAtLeast(16))
        private var idx = 0

        fun process(input: Float): Float {
            val bufOut = buffer[idx]
            val output = -input + bufOut
            buffer[idx] = undenormalize(input + bufOut * 0.5f)
            idx++
            if (idx >= buffer.size) idx = 0
            return output
        }

        fun clear() {
            buffer.fill(0f)
            idx = 0
        }
    }

    private val scale = sampleRate / 44100.0
    private val combsL = COMB_TUNINGS.map { CombFilter((it * scale).toInt()) }
    private val combsR = COMB_TUNINGS.map { CombFilter(((it + STEREO_SPREAD) * scale).toInt()) }
    private val allpassL = ALLPASS_TUNINGS.map { AllpassFilter((it * scale).toInt()) }
    private val allpassR = ALLPASS_TUNINGS.map { AllpassFilter(((it + STEREO_SPREAD) * scale).toInt()) }

    private val hpCoeff = exp(-2.0 * PI * 160.0 / sampleRate).toFloat()
    private var hpPrevIn = 0f
    private var hpPrevOut = 0f

    var outL: Float = 0f
        private set
    var outR: Float = 0f
        private set

    fun processStereo(inL: Float, inR: Float) {
        val mono = (inL + inR) * 0.5f
        val hp = undenormalize(hpCoeff * (hpPrevOut + mono - hpPrevIn))
        hpPrevIn = mono
        hpPrevOut = hp

        val input = hp * INPUT_GAIN
        var sumL = 0f
        var sumR = 0f

        for (i in combsL.indices) {
            sumL += combsL[i].process(input, FEEDBACK, DAMP_1, DAMP_2)
            sumR += combsR[i].process(input, FEEDBACK, DAMP_1, DAMP_2)
        }
        for (i in allpassL.indices) {
            sumL = allpassL[i].process(sumL)
            sumR = allpassR[i].process(sumR)
        }

        outL = sumL * WET_1 + sumR * WET_2
        outR = sumR * WET_1 + sumL * WET_2
    }

    fun clear() {
        combsL.forEach { it.clear() }
        combsR.forEach { it.clear() }
        allpassL.forEach { it.clear() }
        allpassR.forEach { it.clear() }
        hpPrevIn = 0f
        hpPrevOut = 0f
        outL = 0f
        outR = 0f
    }

    companion object {
        private val COMB_TUNINGS = intArrayOf(1116, 1188, 1277, 1356, 1491, 1617)
        private val ALLPASS_TUNINGS = intArrayOf(556, 441, 225)
        private const val STEREO_SPREAD = 23

        private const val INPUT_GAIN = 0.14f
        private const val FEEDBACK = 0.84f
        private const val DAMP_1 = 0.36f
        private const val DAMP_2 = 1f - DAMP_1
        private const val WIDTH = 0.85f
        private const val WET_1 = WIDTH * 0.5f + 0.5f
        private const val WET_2 = (1f - WIDTH) * 0.5f
    }
}

private class BeatEnergyAnalyzer(sampleRate: Int) {
    private val lpAlpha = (1.0 - exp(-2.0 * PI * 130.0 / sampleRate)).toFloat()
    private val windowSamples = (sampleRate / 30).coerceAtLeast(256)

    private var lpState = 0f
    private var energySum = 0.0
    private var sampleCounter = 0
    private var peakEnvelope = 0.08f
    private var smoothOutput = 0f

    fun processSample(mono: Float) {
        lpState = undenormalize(lpState + lpAlpha * (mono - lpState))
        energySum += (lpState * lpState).toDouble()
        sampleCounter++

        if (sampleCounter >= windowSamples) {
            val rms = sqrt(energySum / sampleCounter).toFloat()
            peakEnvelope = maxOf(rms, peakEnvelope * 0.96f, 0.04f)
            val normalized = (rms / peakEnvelope).coerceIn(0f, 1f)
            smoothOutput = smoothOutput * 0.35f + normalized * 0.65f
            FvkAudioEngine.publishBeatEnergy(smoothOutput)
            energySum = 0.0
            sampleCounter = 0
        }
    }

    fun reset() {
        lpState = 0f
        energySum = 0.0
        sampleCounter = 0
        peakEnvelope = 0.08f
        smoothOutput = 0f
        FvkAudioEngine.publishBeatEnergy(0f)
    }
}