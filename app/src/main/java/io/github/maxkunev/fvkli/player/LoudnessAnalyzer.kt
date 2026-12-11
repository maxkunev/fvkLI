package io.github.maxkunev.fvkli.player

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import java.io.File
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object LoudnessAnalyzer {

    private const val TAG = "LoudnessAnalyzer"
    private const val TARGET_LUFS = -14.0
    private const val MIN_GAIN_DB = -10.0f
    private const val MAX_GAIN_DB = 9.0f

    private const val MULTI_WINDOW_THRESHOLD_US = 25_000_000L
    private const val WINDOW_DURATION_SEC = 2.5
    private const val SHORT_TRACK_MAX_SEC = 15.0
    private const val MAX_ITERATIONS_PER_WINDOW = 3000
    private const val MAX_EMPTY_TRIES = 40

    private val SAMPLE_FRACTIONS = doubleArrayOf(0.15, 0.32, 0.50, 0.68, 0.82)

    fun analyzeGainDb(file: File): Float? {
        if (!file.exists() || file.length() <= 0L) return null

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        return try {
            extractor.setDataSource(file.absolutePath)

            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = format
                    break
                }
            }

            if (audioTrackIndex < 0 || inputFormat == null) return null
            extractor.selectTrack(audioTrackIndex)

            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return null
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else {
                44100
            }
            var channelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                2
            }
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(inputFormat, null, null, 0)
                start()
            }

            val accumulator = LoudnessAccumulator(sampleRate, channelCount)
            val bufferInfo = MediaCodec.BufferInfo()

            val useMultiWindow = durationUs > MULTI_WINDOW_THRESHOLD_US
            val windowStartsUs = if (useMultiWindow) {
                LongArray(SAMPLE_FRACTIONS.size) { i -> (durationUs * SAMPLE_FRACTIONS[i]).toLong() }
            } else {
                longArrayOf(0L)
            }

            for ((windowIndex, startUs) in windowStartsUs.withIndex()) {
                if (useMultiWindow) {
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    if (windowIndex > 0) {
                        codec.flush()
                        accumulator.resetFilterState()
                    }
                }

                val targetFrames = ((if (useMultiWindow) WINDOW_DURATION_SEC else SHORT_TRACK_MAX_SEC) * sampleRate).toLong()
                var decodedFrames = 0L
                var inputEos = false
                var outputEos = false
                var emptyTries = 0
                var iterations = 0

                while (!outputEos && decodedFrames < targetFrames && iterations < MAX_ITERATIONS_PER_WINDOW) {
                    iterations++

                    if (!inputEos) {
                        val inIdx = codec.dequeueInputBuffer(5_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputEos = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                    when {
                        outIdx >= 0 -> {
                            emptyTries = 0
                            if (bufferInfo.size > 0) {
                                val outBuf = codec.getOutputBuffer(outIdx)
                                if (outBuf != null) {
                                    val slice = outBuf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                                    slice.position(bufferInfo.offset)
                                    slice.limit(bufferInfo.offset + bufferInfo.size)
                                    decodedFrames += accumulator.consumeBuffer(slice, pcmEncoding)
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputEos = true
                            }
                        }

                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFormat = codec.outputFormat
                            val newRate = if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                            } else {
                                sampleRate
                            }
                            val newChannels = if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            } else {
                                channelCount
                            }
                            if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                            if (newRate != sampleRate || newChannels != channelCount) {
                                sampleRate = newRate
                                channelCount = newChannels
                                accumulator.reconfigure(sampleRate, channelCount)
                            }
                        }

                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            emptyTries++
                            if (inputEos && emptyTries >= MAX_EMPTY_TRIES) break
                        }
                    }
                }

                accumulator.flushPartialBlock()
            }

            val integratedLufs = accumulator.computeIntegratedLufs() ?: return 0f
            val rawGain = (TARGET_LUFS - integratedLufs).toFloat().coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
            (rawGain * 10f).roundToInt() / 10f
        } catch (t: Throwable) {
            Log.w(TAG, "Loudness analysis failed for ${file.name}: ${t.message}")
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private class LoudnessAccumulator(
        private var sampleRate: Int,
        private var channelCount: Int
    ) {
        private val shelfFilter = KWeightBiquad()
        private val rlbFilter = KWeightBiquad()

        private var blockFramesTarget = (sampleRate * 0.4).toInt().coerceAtLeast(400)
        private var blockFrames = 0
        private var sumSqL = 0.0
        private var sumSqR = 0.0

        private val gatedBlocks = mutableListOf<Double>()

        init {
            configureFilters()
        }

        fun reconfigure(newSampleRate: Int, newChannelCount: Int) {
            sampleRate = newSampleRate.coerceAtLeast(8000)
            channelCount = newChannelCount.coerceAtLeast(1)
            blockFramesTarget = (sampleRate * 0.4).toInt().coerceAtLeast(400)
            configureFilters()
            resetBlock()
        }

        fun resetFilterState() {
            shelfFilter.clear()
            rlbFilter.clear()
            resetBlock()
        }

        private fun configureFilters() {
            shelfFilter.configureHighShelf(
                sampleRate = sampleRate,
                freqHz = 1681.974450955533,
                gainDb = 3.999843853973347,
                q = 0.7071752369554196
            )
            rlbFilter.configureHighPass(
                sampleRate = sampleRate,
                freqHz = 38.13547087602444,
                q = 0.5003270373238773
            )
        }

        private fun resetBlock() {
            blockFrames = 0
            sumSqL = 0.0
            sumSqR = 0.0
        }

        fun consumeBuffer(buffer: java.nio.ByteBuffer, encoding: Int): Long {
            val bytesPerSample = when (encoding) {
                AudioFormat.ENCODING_PCM_FLOAT -> 4
                AudioFormat.ENCODING_PCM_8BIT -> 1
                else -> 2
            }
            val ch = channelCount
            val frameBytes = bytesPerSample * ch
            if (frameBytes <= 0) return 0L

            val frames = buffer.remaining() / frameBytes
            for (i in 0 until frames) {
                val rawL = readSample(buffer, encoding)
                val rawR = if (ch >= 2) readSample(buffer, encoding) else 0f
                for (extra in 2 until ch) {
                    skipSample(buffer, encoding)
                }

                val wl = rlbFilter.processLeft(shelfFilter.processLeft(rawL))
                sumSqL += (wl * wl).toDouble()
                if (ch >= 2) {
                    val wr = rlbFilter.processRight(shelfFilter.processRight(rawR))
                    sumSqR += (wr * wr).toDouble()
                }

                blockFrames++
                if (blockFrames >= blockFramesTarget) {
                    commitBlock()
                }
            }
            return frames.toLong()
        }

        fun flushPartialBlock() {
            if (blockFrames >= blockFramesTarget / 2) {
                commitBlock()
            } else {
                resetBlock()
            }
        }

        private fun commitBlock() {
            if (blockFrames <= 0) return
            val meanSq = if (channelCount >= 2) {
                (sumSqL + sumSqR) / blockFrames
            } else {
                sumSqL / blockFrames
            }
            if (meanSq > 1e-12) {
                val blockLufs = -0.691 + 10.0 * log10(meanSq)
                if (blockLufs > -70.0) {
                    gatedBlocks.add(meanSq)
                }
            }
            resetBlock()
        }

        fun computeIntegratedLufs(): Double? {
            if (gatedBlocks.isEmpty()) return null
            val firstAvg = gatedBlocks.average()
            if (firstAvg <= 1e-12) return null

            val relativeThreshold = -0.691 + 10.0 * log10(firstAvg) - 10.0
            val finalBlocks = gatedBlocks.filter { z ->
                (-0.691 + 10.0 * log10(z)) > relativeThreshold
            }
            val finalAvg = if (finalBlocks.isNotEmpty()) finalBlocks.average() else firstAvg
            if (finalAvg <= 1e-12) return null
            return -0.691 + 10.0 * log10(finalAvg)
        }

        private fun readSample(buffer: java.nio.ByteBuffer, encoding: Int): Float = when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> buffer.float.coerceIn(-1f, 1f)
            AudioFormat.ENCODING_PCM_8BIT -> ((buffer.get().toInt() and 0xFF) - 128) / 128f
            else -> buffer.short / 32768f
        }

        private fun skipSample(buffer: java.nio.ByteBuffer, encoding: Int) {
            when (encoding) {
                AudioFormat.ENCODING_PCM_FLOAT -> buffer.float
                AudioFormat.ENCODING_PCM_8BIT -> buffer.get()
                else -> buffer.short
            }
        }
    }

    private class KWeightBiquad {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0

        private var lz1 = 0.0
        private var lz2 = 0.0
        private var rz1 = 0.0
        private var rz2 = 0.0

        fun configureHighShelf(sampleRate: Int, freqHz: Double, gainDb: Double, q: Double) {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * freqHz / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

            val nb0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
            val nb1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
            val nb2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
            val na0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
            val na1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
            val na2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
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

        private fun setNormalized(nb0: Double, nb1: Double, nb2: Double, na0: Double, na1: Double, na2: Double) {
            b0 = nb0 / na0
            b1 = nb1 / na0
            b2 = nb2 / na0
            a1 = na1 / na0
            a2 = na2 / na0
            clear()
        }

        fun processLeft(x: Float): Float {
            val xd = x.toDouble()
            val y = b0 * xd + lz1
            lz1 = b1 * xd - a1 * y + lz2
            lz2 = b2 * xd - a2 * y
            return y.toFloat()
        }

        fun processRight(x: Float): Float {
            val xd = x.toDouble()
            val y = b0 * xd + rz1
            rz1 = b1 * xd - a1 * y + rz2
            rz2 = b2 * xd - a2 * y
            return y.toFloat()
        }

        fun clear() {
            lz1 = 0.0
            lz2 = 0.0
            rz1 = 0.0
            rz2 = 0.0
        }
    }
}