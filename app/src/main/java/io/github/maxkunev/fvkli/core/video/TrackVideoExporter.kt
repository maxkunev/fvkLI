package io.github.maxkunev.fvkli.core.video

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.media.AudioFormat as AndroidAudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.maxkunev.fvkli.core.util.CoverColorExtractor
import io.github.maxkunev.fvkli.core.util.CoverGlowPalette
import io.github.maxkunev.fvkli.core.util.FileUtils
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.models.TrackAudioEffects
import io.github.maxkunev.fvkli.player.AudioVisualFrame
import io.github.maxkunev.fvkli.player.FvkAudioEngine
import io.github.maxkunev.fvkli.player.FvkAudioProcessor
import io.github.maxkunev.fvkli.player.FvkAudioProcessorChain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlin.math.ceil
import android.graphics.LinearGradient
import android.graphics.Shader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed class ExportBackground {
    data object LiquidMesh : ExportBackground()
    data class CustomImage(val uri: Uri) : ExportBackground()
    data class CustomVideo(val uri: Uri) : ExportBackground()
}

data class VideoExportRequest(
    val track: Track,
    val effects: TrackAudioEffects,
    val smartNormalizationEnabled: Boolean,
    val clipStartRealMs: Long,
    val clipDurationRealMs: Long,
    val showEqualizer: Boolean = true,
    val showTrackInfo: Boolean = true,
    val showTags: Boolean = true,
    val showParticles: Boolean = true,
    val contentScale: Float = 1.0f,
    val contentOffsetYNorm: Float = 0.0f,
    val background: ExportBackground = ExportBackground.LiquidMesh
)

data class VideoExportProgress(
    val fraction: Float,
    val stageLabel: String
)

@OptIn(UnstableApi::class)
object TrackVideoExporter {

    private const val FPS = 30
    private const val AAC_BITRATE = 192_000
    private const val EGL_OPENGL_ES3_BIT = 0x0040
    private const val EGL_RECORDABLE_ANDROID = 0x3142
    private const val CODEC_TIMEOUT_US = 10_000L

    private const val GRID_COLS = 7
    private const val GRID_ROWS = 12
    private const val PARTICLE_COUNT = GRID_COLS * GRID_ROWS
    private const val FLOATS_PER_PARTICLE = 5

    const val COVER_BASE_WIDTH_FRAC = 0.74f
    const val COVER_BASE_CENTER_Y_FRAC = 0.44f

    const val MARQUEE_HOLD_SEC = 1.5f
    const val MARQUEE_GAP_FRAC = 0.22f
    const val MARQUEE_SPEED_FRAC = 0.17f
    const val MARQUEE_FADE_FRAC = 0.085f
    const val MIN_CONTENT_SCALE = 0.65f
    const val MAX_CONTENT_SCALE = 1.05f
    const val MIN_OFFSET_Y = -0.22f
    const val MAX_OFFSET_Y = 0.24f

    private data class TimedVisualFrame(
        val timeSec: Double,
        val frame: AudioVisualFrame
    )

    private data class AudioPassResult(
        val tempAudioFile: File,
        val actualDurationSec: Double,
        val visualFrames: List<TimedVisualFrame>
    )

    fun exportsDir(context: Context): File {
        return File(context.cacheDir, "exported_videos").apply { mkdirs() }
    }

    fun clearAllExports(context: Context, keepFile: File? = null) {
        val dir = exportsDir(context)
        dir.listFiles()?.forEach { file ->
            if (file != keepFile) {
                runCatching { file.delete() }
            }
        }
    }
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun deleteExportFileDelayed(file: File?, delayMs: Long = 120L) {
        if (file == null) return
        cleanupScope.launch {
            if (delayMs > 0L) delay(delayMs)
            deleteExportFile(file)
        }
    }

    fun deleteExportFile(file: File?) {
        if (file == null) return
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    private fun buildExportFile(context: Context, trackTitle: String): File {
        val safeName = FileUtils.sanitizeFileName(trackTitle, "fvkli_clip").take(36)
        return File(exportsDir(context), "FVKLI_${safeName}_${System.currentTimeMillis()}.mp4")
    }

    suspend fun saveToGallery(context: Context, videoFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = videoFile.name
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/FVKLI")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create MediaStore entry")
                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        videoFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: error("Could not open MediaStore stream")
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                } catch (e: Throwable) {
                    resolver.delete(itemUri, null, null)
                    throw e
                }
                "Movies/FVKLI/$fileName"
            } else {
                @Suppress("DEPRECATION")
                val moviesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "FVKLI"
                ).apply { mkdirs() }
                val dest = File(moviesDir, fileName)
                videoFile.copyTo(dest, overwrite = true)
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(dest.absolutePath),
                    arrayOf("video/mp4"),
                    null
                )
                dest.absolutePath
            }
        }
    }

    fun readSourceDurationMs(file: File): Long {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/") && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                    val us = fmt.getLong(MediaFormat.KEY_DURATION)
                    if (us > 0L) return us / 1000L
                }
            }
        } catch (_: Throwable) {
            // fallback below
        } finally {
            runCatching { extractor.release() }
        }

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Отдельные чистые теги активных эффектов без числовых значений скорости.
     */
    fun extractEffectTags(effects: TrackAudioEffects): List<String> {
        val tags = ArrayList<String>(3)
        when {
            effects.speed < 0.99f -> tags.add("Slowed")
            effects.speed > 1.01f -> tags.add("Sped Up")
        }
        if (effects.reverbEnabled) tags.add("Reverb")
        if (effects.bassEnabled) tags.add("Bass")
        return tags
    }

    suspend fun export(
        context: Context,
        request: VideoExportRequest,
        onProgress: (VideoExportProgress) -> Unit
    ): File = withContext(Dispatchers.Default) {
        val appContext = context.applicationContext
        clearAllExports(appContext)
        val outputFile = buildExportFile(appContext, request.track.title)
        val tempAudioFile = File(
            exportsDir(appContext),
            "tmp_audio_${System.currentTimeMillis()}.m4a"
        )

        try {
            onProgress(VideoExportProgress(0.02f, "Processing audio..."))
            val palette = CoverColorExtractor.extract(request.track.coverFile)
            coroutineContext.ensureActive()

            val audioResult = renderProcessedAudio(
                request = request,
                tempAudioFile = tempAudioFile,
                onAudioProgress = { p ->
                    onProgress(VideoExportProgress(0.02f + p * 0.20f, "Processing audio..."))
                }
            )
            coroutineContext.ensureActive()

            renderAndMuxVideo(
                context = appContext,
                request = request,
                palette = palette,
                audioResult = audioResult,
                outputFile = outputFile,
                onVideoProgress = { p, label ->
                    onProgress(VideoExportProgress(0.22f + p * 0.78f, label))
                }
            )

            onProgress(VideoExportProgress(1f, "Done"))
            outputFile
        } catch (e: Throwable) {
            runCatching { outputFile.delete() }
            throw e
        } finally {
            runCatching { tempAudioFile.delete() }
        }
    }

    // region Pass 1: Offline Audio Decode -> DSP Chain -> AAC Encode

    private suspend fun renderProcessedAudio(
        request: VideoExportRequest,
        tempAudioFile: File,
        onAudioProgress: (Float) -> Unit
    ): AudioPassResult {
        val activeContext = coroutineContext
        val track = request.track
        val effects = request.effects
        val speed = effects.speed.coerceIn(0.5f, 4.0f)

        val rawDurationMs = readSourceDurationMs(track.file).coerceAtLeast(1_000L)
        val trackMinMs = track.trimStartMs.coerceAtLeast(0L)
        val trackMaxMs = track.trimEndMs
            ?.takeIf { it > trackMinMs }
            ?.coerceAtMost(rawDurationMs)
            ?: rawDurationMs

        val sourceStartMs = (trackMinMs + (request.clipStartRealMs * speed).toLong())
            .coerceIn(trackMinMs, trackMaxMs)
        val sourceSpanMs = (request.clipDurationRealMs * speed).toLong().coerceAtLeast(500L)
        val sourceEndMs = (sourceStartMs + sourceSpanMs).coerceAtMost(trackMaxMs)
        val sourceStartUs = sourceStartMs * 1000L
        val sourceEndUs = sourceEndMs * 1000L

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var aacEncoder: MediaCodec? = null
        var audioMuxer: MediaMuxer? = null
        var muxerStarted = false

        val visualFrames = ArrayList<TimedVisualFrame>(1024)

        try {
            extractor.setDataSource(track.file.absolutePath)
            var audioTrackIdx = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIdx < 0 || inputFormat == null) {
                error("No audio track found in file")
            }

            extractor.selectTrack(audioTrackIdx)
            extractor.seekTo(sourceStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: error("Unknown audio MIME")
            var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                44100
            }
            var srcChannels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                2
            }
            var pcmEncoding = if (inputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                inputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AndroidAudioFormat.ENCODING_PCM_16BIT
            }

            val isRawPcm = mime == MediaFormat.MIMETYPE_AUDIO_RAW
            if (!isRawPcm) {
                decoder = MediaCodec.createDecoderByType(mime).apply {
                    configure(inputFormat, null, null, 0)
                    start()
                }
            }

            var activeProcessors: List<AudioProcessor>? = null
            var encoderTrackIdx = -1
            var encodedOutputFrames = 0L
            var fadeInFrames = (sampleRate * 0.025).toLong()
            var fadeOutFrames = (sampleRate * 0.160).toLong()
            var actualTargetFrames = ((request.clipDurationRealMs.coerceAtLeast(500L) * sampleRate) / 1000L)

            val gainDb = if (request.smartNormalizationEnabled) {
                val engineGain = FvkAudioEngine.getEffectiveGainDb(track.id)
                if (abs(engineGain) > 0.001f) {
                    engineGain
                } else {
                    track.gainDb?.let { (it + 4.0f).coerceIn(-10f, 11f) } ?: 0f
                }
            } else {
                0f
            }

            fun ensureDspAndEncoderInitialized(sr: Int) {
                if (activeProcessors != null) return
                sampleRate = sr.coerceIn(8000, 96000)
                fadeInFrames = (sampleRate * 0.025).toLong()
                fadeOutFrames = (sampleRate * 0.160).toLong()
                actualTargetFrames = ((request.clipDurationRealMs.coerceAtLeast(500L) * sampleRate) / 1000L)

                val fvkProcessor = FvkAudioProcessor(
                    initialVisualsEnabled = true,
                    onVisualFrame = { sampleIdx, frame ->
                        visualFrames.add(TimedVisualFrame(sampleIdx.toDouble() / sampleRate, frame))
                    }
                )
                fvkProcessor.setDspParameters(
                    reverb = effects.reverbEnabled,
                    bass = effects.bassEnabled,
                    gainDb = gainDb
                )

                val chain = FvkAudioProcessorChain(fvkProcessor)
                chain.applyPlaybackParameters(PlaybackParameters(effects.speed, effects.effectivePitch))

                var curFmt = AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT)
                val list = mutableListOf<AudioProcessor>()
                for (proc in chain.audioProcessors) {
                    val outFmt = proc.configure(curFmt)
                    if (proc.isActive() && outFmt != AudioProcessor.AudioFormat.NOT_SET) {
                        proc.flush()
                        list.add(proc)
                        curFmt = outFmt
                    }
                }
                activeProcessors = list

                val encFormat = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_AAC,
                    sampleRate,
                    2
                ).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, AAC_BITRATE)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32768)
                }
                aacEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                    configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
                audioMuxer = MediaMuxer(tempAudioFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }

            val encOutInfo = MediaCodec.BufferInfo()
            var lastMuxedAudioPtsUs = -1L

            fun drainAacEncoder(endOfStream: Boolean) {
                val enc = aacEncoder ?: return
                val mux = audioMuxer ?: return
                var eosQueued = !endOfStream
                var emptyTries = 0

                while (true) {
                    activeContext.ensureActive()
                    if (!eosQueued) {
                        val inIdx = enc.dequeueInputBuffer(CODEC_TIMEOUT_US)
                        if (inIdx >= 0) {
                            val ptsUs = (encodedOutputFrames * 1_000_000L) / sampleRate
                            enc.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosQueued = true
                        }
                    }

                    val outIdx = enc.dequeueOutputBuffer(encOutInfo, if (endOfStream) CODEC_TIMEOUT_US else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            if (++emptyTries >= 250) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            emptyTries = 0
                            if (!muxerStarted) {
                                encoderTrackIdx = mux.addTrack(enc.outputFormat)
                                mux.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            emptyTries = 0
                            val outBuf = enc.getOutputBuffer(outIdx)
                            val isConfig = (encOutInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isConfig && encOutInfo.size > 0 && outBuf != null && muxerStarted) {
                                outBuf.position(encOutInfo.offset)
                                outBuf.limit(encOutInfo.offset + encOutInfo.size)
                                if (encOutInfo.presentationTimeUs <= lastMuxedAudioPtsUs) {
                                    encOutInfo.presentationTimeUs = lastMuxedAudioPtsUs + 1L
                                }
                                lastMuxedAudioPtsUs = encOutInfo.presentationTimeUs
                                mux.writeSampleData(encoderTrackIdx, outBuf, encOutInfo)
                            }
                            enc.releaseOutputBuffer(outIdx, false)
                            if ((encOutInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            fun feedStereoPcmToEncoder(stereoBuf: ByteBuffer) {
                val enc = aacEncoder ?: return
                val remainingBytes = stereoBuf.remaining()
                if (remainingBytes < 4) return

                val totalFramesInBuf = remainingBytes / 4
                val allowedFrames = (actualTargetFrames - encodedOutputFrames)
                    .coerceAtLeast(0L)
                    .toInt()
                    .let { min(totalFramesInBuf, it) }
                if (allowedFrames <= 0) {
                    stereoBuf.position(stereoBuf.limit())
                    return
                }

                val startFrame = encodedOutputFrames
                val needsFade = startFrame < fadeInFrames ||
                        (startFrame + allowedFrames) > (actualTargetFrames - fadeOutFrames)
                val readyBytes = allowedFrames * 4
                val workBuf = if (needsFade) {
                    val copy = ByteBuffer.allocate(readyBytes).order(ByteOrder.LITTLE_ENDIAN)
                    val fadeOutStart = (actualTargetFrames - fadeOutFrames).coerceAtLeast(fadeInFrames)
                    for (f in 0 until allowedFrames) {
                        val gIdx = startFrame + f
                        var gain = 1f
                        if (gIdx < fadeInFrames && fadeInFrames > 0L) {
                            gain *= gIdx.toFloat() / fadeInFrames.toFloat()
                        }
                        if (gIdx >= fadeOutStart && fadeOutFrames > 0L) {
                            val rem = (actualTargetFrames - gIdx).coerceAtLeast(0L)
                            gain *= rem.toFloat() / fadeOutFrames.toFloat()
                        }
                        val l = (stereoBuf.short * gain).toInt().coerceIn(-32768, 32767).toShort()
                        val r = (stereoBuf.short * gain).toInt().coerceIn(-32768, 32767).toShort()
                        copy.putShort(l)
                        copy.putShort(r)
                    }
                    copy.flip()
                    copy
                } else {
                    val slice = stereoBuf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                    slice.limit(slice.position() + readyBytes)
                    stereoBuf.position(stereoBuf.position() + readyBytes)
                    slice
                }

                while (workBuf.hasRemaining()) {
                    drainAacEncoder(endOfStream = false)
                    val inIdx = enc.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = enc.getInputBuffer(inIdx) ?: continue
                        inBuf.clear()
                        val chunkBytes = min(workBuf.remaining(), inBuf.remaining()) and 3.inv()
                        if (chunkBytes <= 0) continue
                        val oldLimit = workBuf.limit()
                        workBuf.limit(workBuf.position() + chunkBytes)
                        inBuf.put(workBuf)
                        workBuf.limit(oldLimit)

                        val ptsUs = (encodedOutputFrames * 1_000_000L) / sampleRate
                        enc.queueInputBuffer(inIdx, 0, chunkBytes, ptsUs, 0)
                        encodedOutputFrames += chunkBytes / 4L
                    }
                }
                drainAacEncoder(endOfStream = false)
            }

            fun pushThroughStage(
                stages: List<AudioProcessor>,
                stageIdx: Int,
                buf: ByteBuffer
            ) {
                if (!buf.hasRemaining() || encodedOutputFrames >= actualTargetFrames) return
                if (stageIdx >= stages.size) {
                    feedStereoPcmToEncoder(buf)
                    return
                }
                val proc = stages[stageIdx]
                while (buf.hasRemaining() && encodedOutputFrames < actualTargetFrames) {
                    proc.queueInput(buf)
                    while (encodedOutputFrames < actualTargetFrames) {
                        val out = proc.output
                        if (!out.hasRemaining()) break
                        pushThroughStage(stages, stageIdx + 1, out)
                    }
                }
            }

            fun finishStages(stages: List<AudioProcessor>, stageIdx: Int) {
                if (stageIdx >= stages.size || encodedOutputFrames >= actualTargetFrames) return
                val proc = stages[stageIdx]
                proc.queueEndOfStream()
                while (encodedOutputFrames < actualTargetFrames) {
                    val out = proc.output
                    if (out.hasRemaining()) {
                        pushThroughStage(stages, stageIdx + 1, out)
                    } else {
                        break
                    }
                }
                finishStages(stages, stageIdx + 1)
            }

            fun processDecodedChunk(rawBuf: ByteBuffer, ptsUs: Long) {
                ensureDspAndEncoderInitialized(sampleRate)
                val stages = activeProcessors ?: return

                val bytesPerSample = when (pcmEncoding) {
                    AndroidAudioFormat.ENCODING_PCM_FLOAT -> 4
                    AndroidAudioFormat.ENCODING_PCM_8BIT -> 1
                    else -> 2
                }
                val frameBytes = srcChannels.coerceAtLeast(1) * bytesPerSample
                val frameCount = rawBuf.remaining() / frameBytes
                if (frameCount <= 0) return

                val chunkEndUs = ptsUs + (frameCount * 1_000_000L) / sampleRate
                if (chunkEndUs <= sourceStartUs || ptsUs >= sourceEndUs) return

                val skipFrames = if (ptsUs < sourceStartUs) {
                    (((sourceStartUs - ptsUs) * sampleRate) / 1_000_000L).toInt().coerceIn(0, frameCount)
                } else {
                    0
                }
                val endFrame = if (chunkEndUs > sourceEndUs) {
                    (((sourceEndUs - ptsUs) * sampleRate) / 1_000_000L).toInt().coerceIn(skipFrames, frameCount)
                } else {
                    frameCount
                }
                val keepFrames = endFrame - skipFrames
                if (keepFrames <= 0) return

                rawBuf.order(ByteOrder.LITTLE_ENDIAN)
                rawBuf.position(rawBuf.position() + skipFrames * frameBytes)

                val stereoBuf = ByteBuffer.allocate(keepFrames * 4).order(ByteOrder.LITTLE_ENDIAN)
                for (f in 0 until keepFrames) {
                    val l: Short
                    val r: Short
                    when (pcmEncoding) {
                        AndroidAudioFormat.ENCODING_PCM_FLOAT -> {
                            val lf = rawBuf.float.coerceIn(-1f, 1f)
                            val rf = if (srcChannels >= 2) rawBuf.float.coerceIn(-1f, 1f) else lf
                            for (extra in 2 until srcChannels) rawBuf.float
                            l = (lf * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                            r = (rf * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                        }
                        AndroidAudioFormat.ENCODING_PCM_8BIT -> {
                            val lb = ((rawBuf.get().toInt() and 0xFF) - 128) shl 8
                            val rb = if (srcChannels >= 2) ((rawBuf.get().toInt() and 0xFF) - 128) shl 8 else lb
                            for (extra in 2 until srcChannels) rawBuf.get()
                            l = lb.coerceIn(-32768, 32767).toShort()
                            r = rb.coerceIn(-32768, 32767).toShort()
                        }
                        else -> {
                            l = rawBuf.short
                            r = if (srcChannels >= 2) rawBuf.short else l
                            for (extra in 2 until srcChannels) rawBuf.short
                        }
                    }
                    stereoBuf.putShort(l)
                    stereoBuf.putShort(r)
                }
                stereoBuf.flip()

                pushThroughStage(stages, 0, stereoBuf)
            }

            if (isRawPcm) {
                val readBuf = ByteBuffer.allocate(32768).order(ByteOrder.LITTLE_ENDIAN)
                while (encodedOutputFrames < actualTargetFrames) {
                    coroutineContext.ensureActive()
                    readBuf.clear()
                    val size = extractor.readSampleData(readBuf, 0)
                    if (size < 0) break
                    val ptsUs = extractor.sampleTime
                    if (ptsUs >= sourceEndUs) break
                    readBuf.limit(size)
                    processDecodedChunk(readBuf, ptsUs)
                    val p = ((ptsUs - sourceStartUs).toFloat() / (sourceEndUs - sourceStartUs).coerceAtLeast(1L))
                        .coerceIn(0f, 1f)
                    onAudioProgress(p)
                    extractor.advance()
                }
            } else {
                val dec = decoder!!
                val decInfo = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false

                while (!outputDone && encodedOutputFrames < actualTargetFrames) {
                    coroutineContext.ensureActive()

                    if (!inputDone) {
                        val inIdx = dec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                        if (inIdx >= 0) {
                            val inBuf = dec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            val samplePtsUs = extractor.sampleTime
                            if (sampleSize < 0 || samplePtsUs >= sourceEndUs + 250_000L) {
                                dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                dec.queueInputBuffer(inIdx, 0, sampleSize, samplePtsUs, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = dec.dequeueOutputBuffer(decInfo, CODEC_TIMEOUT_US)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val fmt = dec.outputFormat
                            if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                srcChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                            if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = dec.getOutputBuffer(outIdx)
                            if (decInfo.size > 0 && outBuf != null) {
                                outBuf.position(decInfo.offset)
                                outBuf.limit(decInfo.offset + decInfo.size)
                                processDecodedChunk(outBuf, decInfo.presentationTimeUs)
                                val p = ((decInfo.presentationTimeUs - sourceStartUs).toFloat() /
                                        (sourceEndUs - sourceStartUs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                                onAudioProgress(p)
                            }
                            dec.releaseOutputBuffer(outIdx, false)
                            if ((decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
                                decInfo.presentationTimeUs >= sourceEndUs
                            ) {
                                outputDone = true
                            }
                        }
                    }
                }
            }

            activeProcessors?.let { finishStages(it, 0) }
            drainAacEncoder(endOfStream = true)
            onAudioProgress(1f)

            val actualDurationSec = (encodedOutputFrames.toDouble() / sampleRate).coerceAtLeast(0.5)
            return AudioPassResult(
                tempAudioFile = tempAudioFile,
                actualDurationSec = actualDurationSec,
                visualFrames = visualFrames
            )
        } finally {
            runCatching { extractor.release() }
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { aacEncoder?.stop() }
            runCatching { aacEncoder?.release() }
            runCatching {
                if (muxerStarted) audioMuxer?.stop()
                audioMuxer?.release()
            }
        }
    }

    // endregion

    // region Pass 2: Offscreen OpenGL ES 3.0 Video Render + Final Mux

    private suspend fun renderAndMuxVideo(
        context: Context,
        request: VideoExportRequest,
        palette: CoverGlowPalette,
        audioResult: AudioPassResult,
        outputFile: File,
        onVideoProgress: (Float, String) -> Unit
    ) {
        val activeContext = coroutineContext
        val audioExtractor = MediaExtractor()
        var videoEncoder: MediaCodec? = null
        var inputSurface: Surface? = null
        var glRenderer: OfflineVideoGlRenderer? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            audioExtractor.setDataSource(audioResult.tempAudioFile.absolutePath)
            var audioSrcTrackIdx = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                    audioSrcTrackIdx = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioSrcTrackIdx < 0 || audioFormat == null) {
                error("Processed audio track missing")
            }
            audioExtractor.selectTrack(audioSrcTrackIdx)

            val (videoW, videoH, encoder, surface) = createVideoEncoderWithFallback()
            videoEncoder = encoder
            inputSurface = surface

            val overlay = buildStaticOverlayBitmap(
                context = context,
                width = videoW,
                height = videoH,
                track = request.track,
                palette = palette,
                effects = request.effects,
                showTrackInfo = request.showTrackInfo,
                showTags = request.showTags,
                contentScale = request.contentScale,
                contentOffsetYNorm = request.contentOffsetYNorm
            )

            val bgImageBitmap = (request.background as? ExportBackground.CustomImage)?.let { bg ->
                loadCroppedBackgroundImage(context, bg.uri, videoW, videoH)
            }
            val bgVideoUri = (request.background as? ExportBackground.CustomVideo)?.uri

            try {
                glRenderer = OfflineVideoGlRenderer(
                    context = context,
                    surface = surface,
                    width = videoW,
                    height = videoH,
                    trackId = request.track.id,
                    palette = palette,
                    overlayBitmap = overlay.bitmap,
                    coverRectNorm = overlay.coverRectNorm,
                    titleMarquee = overlay.titleMarquee,
                    showEqualizer = request.showEqualizer,
                    showParticles = request.showParticles,
                    bgImageBitmap = bgImageBitmap,
                    bgVideoUri = bgVideoUri
                )
            } finally {
                overlay.bitmap.recycle()
                overlay.titleMarquee?.bitmap?.recycle()
                bgImageBitmap?.recycle()
            }


            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxVideoTrackIdx = -1
            var muxAudioTrackIdx = -1
            val bufInfo = MediaCodec.BufferInfo()
            var lastVideoPtsUs = -1L

            fun drainVideoEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    encoder.signalEndOfInputStream()
                }
                var emptyTries = 0
                while (true) {
                    activeContext.ensureActive()
                    val outIdx = encoder.dequeueOutputBuffer(bufInfo, if (endOfStream) CODEC_TIMEOUT_US else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                            if (++emptyTries >= 250) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            emptyTries = 0
                            if (!muxerStarted) {
                                muxVideoTrackIdx = muxer.addTrack(encoder.outputFormat)
                                muxAudioTrackIdx = muxer.addTrack(audioFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            emptyTries = 0
                            val outBuf = encoder.getOutputBuffer(outIdx)
                            val isConfig = (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isConfig && bufInfo.size > 0 && outBuf != null && muxerStarted) {
                                outBuf.position(bufInfo.offset)
                                outBuf.limit(bufInfo.offset + bufInfo.size)
                                if (bufInfo.presentationTimeUs <= lastVideoPtsUs) {
                                    bufInfo.presentationTimeUs = lastVideoPtsUs + 1L
                                }
                                lastVideoPtsUs = bufInfo.presentationTimeUs
                                muxer.writeSampleData(muxVideoTrackIdx, outBuf, bufInfo)
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            val totalFrames = max(1, (audioResult.actualDurationSec * FPS).roundToInt())
            val dt = 1f / FPS.toFloat()
            val speedScale = request.effects.speed.coerceIn(0.60f, 1.55f)

            val visualList = audioResult.visualFrames
            var visualCursor = 0
            var smoothBeat = 0f
            val smoothBars = FloatArray(AudioVisualFrame.BAR_COUNT)
            val barAttack = 1f - exp(-dt / 0.028f)
            val barRelease = 1f - exp(-dt / 0.155f)

            for (frameIdx in 0 until totalFrames) {
                coroutineContext.ensureActive()

                val timeSec = frameIdx.toDouble() / FPS.toDouble()
                while (visualCursor + 1 < visualList.size && visualList[visualCursor + 1].timeSec <= timeSec) {
                    visualCursor++
                }
                val rawVisual = if (visualList.isNotEmpty()) {
                    visualList[visualCursor].frame
                } else {
                    AudioVisualFrame.EMPTY
                }

                val targetBeat = rawVisual.beatEnergy
                val beatTau = if (targetBeat > smoothBeat) 0.032f else 0.21f
                smoothBeat += (targetBeat - smoothBeat) * (1f - exp(-dt / beatTau))

                val srcBars = rawVisual.bars
                for (b in smoothBars.indices) {
                    val target = if (b < srcBars.size) srcBars[b] else 0f
                    val cur = smoothBars[b]
                    smoothBars[b] = cur + (target - cur) * if (target > cur) barAttack else barRelease
                }

                val ptsNs = (frameIdx * 1_000_000_000L) / FPS.toLong()
                glRenderer.renderFrame(
                    dt = dt,
                    speedScale = speedScale,
                    beat = smoothBeat,
                    bars = smoothBars,
                    ptsNs = ptsNs
                )
                drainVideoEncoder(endOfStream = false)

                if (frameIdx % 4 == 0 || frameIdx == totalFrames - 1) {
                    val p = (frameIdx + 1).toFloat() / totalFrames.toFloat()
                    onVideoProgress(p * 0.94f, "Rendering video...")
                }
            }

            onVideoProgress(0.95f, "Finalizing MP4...")
            drainVideoEncoder(endOfStream = true)

            if (muxerStarted && muxAudioTrackIdx >= 0) {
                val copyBuf = ByteBuffer.allocate(65536)
                val copyInfo = MediaCodec.BufferInfo()
                var lastAudioPtsUs = -1L
                while (true) {
                    coroutineContext.ensureActive()
                    copyBuf.clear()
                    val size = audioExtractor.readSampleData(copyBuf, 0)
                    if (size < 0) break
                    val samplePtsUs = audioExtractor.sampleTime.coerceAtLeast(0L)
                    copyInfo.offset = 0
                    copyInfo.size = size
                    copyInfo.presentationTimeUs = if (samplePtsUs <= lastAudioPtsUs) {
                        lastAudioPtsUs + 1L
                    } else {
                        samplePtsUs
                    }
                    lastAudioPtsUs = copyInfo.presentationTimeUs
                    copyInfo.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    muxer.writeSampleData(muxAudioTrackIdx, copyBuf, copyInfo)
                    audioExtractor.advance()
                }
            }
            onVideoProgress(1f, "Done")
        } finally {
            runCatching { audioExtractor.release() }
            runCatching { glRenderer?.release() }
            runCatching { inputSurface?.release() }
            runCatching { videoEncoder?.stop() }
            runCatching { videoEncoder?.release() }
            runCatching {
                if (muxerStarted) muxer?.stop()
                muxer?.release()
            }
        }
    }

    private data class EncoderConfigResult(
        val width: Int,
        val height: Int,
        val encoder: MediaCodec,
        val surface: Surface
    )

    private fun createVideoEncoderWithFallback(): EncoderConfigResult {
        val candidates = listOf(
            Triple(1080, 1920, 9_000_000),
            Triple(720, 1280, 5_000_000)
        )
        var lastError: Throwable? = null
        for ((w, h, bitrate) in candidates) {
            var codec: MediaCodec? = null
            try {
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val surface = codec.createInputSurface()
                codec.start()
                return EncoderConfigResult(w, h, codec, surface)
            } catch (e: Throwable) {
                lastError = e
                runCatching { codec?.release() }
            }
        }
        throw lastError ?: IllegalStateException("Failed to configure video encoder")
    }

    private fun loadCroppedBackgroundImage(
        context: Context,
        uri: Uri,
        targetW: Int,
        targetH: Int
    ): Bitmap {
        val rawBmp: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val srcW = info.size.width.coerceAtLeast(1)
                val srcH = info.size.height.coerceAtLeast(1)
                val scale = max(targetW.toFloat() / srcW, targetH.toFloat() / srcH)
                if (scale < 1f) {
                    decoder.setTargetSize(
                        (srcW * scale).roundToInt().coerceAtLeast(targetW),
                        (srcH * scale).roundToInt().coerceAtLeast(targetH)
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetW && bounds.outHeight / (sample * 2) >= targetH) {
                sample *= 2
            }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: error("Could not read background image")
        }

        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val srcAspect = rawBmp.width.toFloat() / rawBmp.height.coerceAtLeast(1)
        val dstAspect = targetW.toFloat() / targetH.toFloat()
        val srcRect = if (srcAspect > dstAspect) {
            val cropW = (rawBmp.height * dstAspect).roundToInt().coerceIn(1, rawBmp.width)
            val left = (rawBmp.width - cropW) / 2
            Rect(left, 0, left + cropW, rawBmp.height)
        } else {
            val cropH = (rawBmp.width / dstAspect).roundToInt().coerceIn(1, rawBmp.height)
            val top = (rawBmp.height - cropH) / 2
            Rect(0, top, rawBmp.width, top + cropH)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(rawBmp, srcRect, Rect(0, 0, targetW, targetH), paint)
        rawBmp.recycle()
        return out
    }

    private data class TitleMarqueeData(
        val bitmap: Bitmap,
        val rectNorm: FloatArray,
        val cyclePx: Float,
        val windowWidthPx: Float
    )

    private data class StaticOverlayData(
        val bitmap: Bitmap,
        val coverRectNorm: FloatArray,
        val titleMarquee: TitleMarqueeData? = null
    )

    private fun buildStaticOverlayBitmap(
        context: Context,
        width: Int,
        height: Int,
        track: Track,
        effects: TrackAudioEffects,
        showTrackInfo: Boolean,
        showTags: Boolean,
        contentScale: Float,
        contentOffsetYNorm: Float,
        palette: CoverGlowPalette
    ): StaticOverlayData {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val wF = width.toFloat()
        val hF = height.toFloat()

        // 1. Обложка трека по центру с учётом масштаба и вертикального сдвига
        val cardSize = wF * COVER_BASE_WIDTH_FRAC * contentScale
        val coverLeft = (wF - cardSize) * 0.5f
        val coverCenterY = hF * (COVER_BASE_CENTER_Y_FRAC + contentOffsetYNorm)
        val coverTop = coverCenterY - cardSize * 0.5f
        val coverRect = RectF(coverLeft, coverTop, coverLeft + cardSize, coverTop + cardSize)
        val cornerRadius = cardSize * 0.062f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 0, 0, 0)
            setShadowLayer(cardSize * 0.065f, 0f, cardSize * 0.028f, Color.argb(175, 0, 0, 0))
        }
        canvas.drawRoundRect(coverRect, cornerRadius, cornerRadius, shadowPaint)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 26, 32)
        }
        canvas.drawRoundRect(coverRect, cornerRadius, cornerRadius, bgPaint)

        val coverBmp = track.coverFile?.takeIf { it.exists() }?.let { file ->
            decodeSampledBitmap(file, cardSize.roundToInt())
        }
        if (coverBmp != null) {
            val clipPath = Path().apply {
                addRoundRect(coverRect, cornerRadius, cornerRadius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clipPath)
            val srcRect = centerCropRect(coverBmp.width, coverBmp.height)
            val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(coverBmp, srcRect, coverRect, imgPaint)
            canvas.restore()
            coverBmp.recycle()
        } else {
            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(140, 210, 215, 225)
                style = Paint.Style.FILL
            }
            val cx = coverRect.centerX()
            val cy = coverRect.centerY()
            val r = cardSize * 0.07f
            canvas.drawCircle(cx - r * 0.3f, cy + r * 1.1f, r, notePaint)
            val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = notePaint.color
                strokeWidth = r * 0.45f
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(cx + r * 0.48f, cy + r * 1.0f, cx + r * 0.48f, cy - r * 1.8f, stemPaint)
            canvas.drawLine(cx + r * 0.48f, cy - r * 1.8f, cx + r * 1.85f, cy - r * 1.15f, stemPaint)
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(2f, wF * 0.0022f)
            color = Color.argb(46, 255, 255, 255)
        }
        canvas.drawRoundRect(coverRect, cornerRadius, cornerRadius, borderPaint)

        drawCoverStamp(canvas, coverRect, palette)

        // 3. Название (статика или бегущая строка Apple Music), артист и приглушённые теги
        var nextTopY = coverRect.bottom + hF * 0.024f * contentScale
        val maxTextWidth = cardSize * 0.96f
        var titleMarquee: TitleMarqueeData? = null

        if (showTrackInfo) {
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = wF * 0.045f * contentScale
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(180, 255, 255, 255)
                textSize = wF * 0.030f * contentScale
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                textAlign = Paint.Align.CENTER
            }

            val titleFm = titlePaint.fontMetrics
            val rawTitleWidth = titlePaint.measureText(track.title)

            if (rawTitleWidth <= maxTextWidth) {
                val titleBaseline = nextTopY - titleFm.ascent
                canvas.drawText(track.title, wF * 0.5f, titleBaseline, titlePaint)
                nextTopY = titleBaseline + titleFm.descent + hF * 0.005f * contentScale
            } else {
                // Строка длиннее ширины обложки — рендерим текстуру для плавного marquee в GLSL
                val vPad = hF * 0.002f * contentScale
                val titleH = ceil((titleFm.descent - titleFm.ascent) + vPad * 2f).toInt().coerceAtLeast(2)
                val gapPx = maxTextWidth * MARQUEE_GAP_FRAC
                val cyclePx = rawTitleWidth + gapPx
                val stripW = ceil(cyclePx).toInt().coerceAtLeast(2)

                val titleBmp = Bitmap.createBitmap(stripW, titleH, Bitmap.Config.ARGB_8888)
                val titleCanvas = Canvas(titleBmp)
                val leftTitlePaint = TextPaint(titlePaint).apply { textAlign = Paint.Align.LEFT }
                titleCanvas.drawText(track.title, 0f, vPad - titleFm.ascent, leftTitlePaint)

                val winLeft = (wF - maxTextWidth) * 0.5f
                val winTop = nextTopY - vPad
                titleMarquee = TitleMarqueeData(
                    bitmap = titleBmp,
                    rectNorm = floatArrayOf(
                        winLeft / wF,
                        winTop / hF,
                        maxTextWidth / wF,
                        titleH / hF
                    ),
                    cyclePx = cyclePx,
                    windowWidthPx = maxTextWidth
                )
                nextTopY = nextTopY + (titleFm.descent - titleFm.ascent) + hF * 0.005f * contentScale
            }

            val ellipsizedArtist = TextUtils.ellipsize(
                track.artist,
                artistPaint,
                maxTextWidth,
                TextUtils.TruncateAt.END
            ).toString()

            val artistFm = artistPaint.fontMetrics
            val artistBaseline = nextTopY - artistFm.ascent
            canvas.drawText(ellipsizedArtist, wF * 0.5f, artistBaseline, artistPaint)
            nextTopY = artistBaseline + artistFm.descent + hF * 0.015f * contentScale
        }

        val effectTags = if (showTags) extractEffectTags(effects) else emptyList()
        if (effectTags.isNotEmpty()) {
            val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(158, 255, 255, 255)
                textSize = wF * 0.021f * contentScale
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                textAlign = Paint.Align.CENTER
            }
            val tagPadH = wF * 0.024f * contentScale
            val pillH = hF * 0.023f * contentScale
            val pillGap = wF * 0.015f * contentScale

            val pillWidths = effectTags.map { tag -> tagPaint.measureText(tag) + tagPadH * 2f }
            val totalRowW = pillWidths.sum() + pillGap * (effectTags.size - 1).coerceAtLeast(0)
            var curX = (wF - totalRowW) * 0.5f

            val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(18, 255, 255, 255)
            }
            val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = max(1.2f, wF * 0.0014f)
                color = Color.argb(33, 255, 255, 255)
            }
            val tagFm = tagPaint.fontMetrics

            effectTags.forEachIndexed { idx, tag ->
                val pw = pillWidths[idx]
                val rect = RectF(curX, nextTopY, curX + pw, nextTopY + pillH)
                canvas.drawRoundRect(rect, pillH * 0.5f, pillH * 0.5f, pillBg)
                canvas.drawRoundRect(rect, pillH * 0.5f, pillH * 0.5f, pillStroke)
                val baseline = rect.centerY() - (tagFm.ascent + tagFm.descent) * 0.5f
                canvas.drawText(tag, rect.centerX(), baseline, tagPaint)
                curX += pw + pillGap
            }
        }

        return StaticOverlayData(
            bitmap = bmp,
            coverRectNorm = floatArrayOf(
                coverRect.left / wF,
                coverRect.top / hF,
                coverRect.width() / wF,
                coverRect.height() / hF
            ),
            titleMarquee = titleMarquee
        )
    }
    fun drawCoverStamp(
        canvas: Canvas,
        coverRect: RectF,
        palette: CoverGlowPalette
    ) {
        val cardSize = coverRect.width()
        if (cardSize <= 1f) return

        val accentColor = palette.meshColors.getOrElse(0) { palette.color }
        val accentHsv = FloatArray(3)
        Color.colorToHSV(
            Color.rgb(
                (accentColor.red * 255f).roundToInt().coerceIn(0, 255),
                (accentColor.green * 255f).roundToInt().coerceIn(0, 255),
                (accentColor.blue * 255f).roundToInt().coerceIn(0, 255)
            ),
            accentHsv
        )
        if (palette.isNeutralWhite) {
            accentHsv[0] = 148f
            accentHsv[1] = 0.34f
            accentHsv[2] = 0.92f
        } else {
            accentHsv[1] = accentHsv[1].coerceIn(0.38f, 0.72f)
            accentHsv[2] = accentHsv[2].coerceIn(0.86f, 0.98f)
        }

        val liTopColor = Color.HSVToColor(224, accentHsv)
        val liBottomHsv = floatArrayOf(
            accentHsv[0],
            (accentHsv[1] * 1.12f).coerceAtMost(0.85f),
            (accentHsv[2] * 0.78f).coerceAtLeast(0.50f)
        )
        val liBottomColor = Color.HSVToColor(224, liBottomHsv)

        val logoH = cardSize * 0.044f
        val totalW = 4.23f * logoH
        val stampRight = coverRect.right - cardSize * 0.056f
        val stampBottom = coverRect.bottom - cardSize * 0.048f
        val startX = stampRight - totalW
        val topY = stampBottom - logoH

        val shadowColor = Color.argb(160, 0, 0, 0)
        val shadowRadius = logoH * 0.34f
        val shadowDy = logoH * 0.08f

        val fvkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(214, 255, 255, 255)
            setShadowLayer(shadowRadius, 0f, shadowDy, shadowColor)
        }
        val liPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, topY,
                0f, topY + logoH,
                liTopColor,
                liBottomColor,
                Shader.TileMode.CLAMP
            )
            setShadowLayer(shadowRadius, 0f, shadowDy, shadowColor)
        }

        drawFvkliBrandWordmark(canvas, startX, topY, logoH, fvkPaint, liPaint)
    }

    private fun drawFvkliBrandWordmark(
        canvas: Canvas,
        startX: Float,
        topY: Float,
        heightPx: Float,
        fvkPaint: Paint,
        liPaint: Paint
    ) {
        fun addPoly(path: Path, xOffset: Float, vararg pts: Float) {
            path.moveTo(startX + (xOffset + pts[0]) * heightPx, topY + pts[1] * heightPx)
            var i = 2
            while (i < pts.size) {
                path.lineTo(startX + (xOffset + pts[i]) * heightPx, topY + pts[i + 1] * heightPx)
                i += 2
            }
            path.close()
        }

        val fvkPath = Path()
        // F (0.00 .. 0.76) — жирный штрих 0.33
        addPoly(
            fvkPath, 0.00f,
            0.00f, 0.00f, 0.76f, 0.00f, 0.76f, 0.24f, 0.33f, 0.24f,
            0.33f, 0.39f, 0.70f, 0.39f, 0.70f, 0.62f, 0.33f, 0.62f,
            0.33f, 1.00f, 0.00f, 1.00f
        )
        // V (0.79 .. 1.81) — плотный стык с F
        addPoly(
            fvkPath, 0.79f,
            0.00f, 0.00f, 0.33f, 0.00f, 0.51f, 0.56f, 0.69f, 0.00f,
            1.02f, 0.00f, 0.69f, 1.00f, 0.33f, 1.00f
        )
        // K (1.85 .. 2.89)
        addPoly(
            fvkPath, 1.85f,
            0.00f, 0.00f, 0.33f, 0.00f, 0.33f, 0.37f, 0.66f, 0.00f,
            1.02f, 0.00f, 0.63f, 0.45f, 1.04f, 1.00f, 0.65f, 1.00f,
            0.33f, 0.59f, 0.33f, 1.00f, 0.00f, 1.00f
        )
        canvas.drawPath(fvkPath, fvkPaint)

        val liPath = Path()
        // L (2.94 .. 3.82)
        addPoly(
            liPath, 2.94f,
            0.00f, 0.00f, 0.34f, 0.00f, 0.34f, 0.74f,
            0.88f, 0.74f, 0.88f, 1.00f, 0.00f, 1.00f
        )
        // I (3.88 .. 4.23)
        addPoly(
            liPath, 3.88f,
            0.00f, 0.00f, 0.35f, 0.00f, 0.35f, 1.00f, 0.00f, 1.00f
        )
        canvas.drawPath(liPath, liPaint)
    }



    private fun decodeSampledBitmap(file: File, targetSize: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetSize &&
                bounds.outHeight / (sample * 2) >= targetSize
            ) {
                sample *= 2
            }
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        }.getOrNull()
    }

    private fun centerCropRect(w: Int, h: Int): Rect {
        return if (w >= h) {
            val left = (w - h) / 2
            Rect(left, 0, left + h, h)
        } else {
            val top = (h - w) / 2
            Rect(0, top, w, top + w)
        }
    }

    // endregion

    // region Background Video Decoder (MediaCodec -> OES SurfaceTexture, looping)

    private class BackgroundVideoDecoder(
        context: Context,
        uri: Uri,
        outWidth: Int,
        outHeight: Int
    ) {
        val oesTextureId: Int
        val stMatrix = FloatArray(16)
        val cropScaleX: Float
        val cropScaleY: Float
        val videoRotationDeg: Int

        private val handlerThread = HandlerThread("FvkBgVideoTex").apply { start() }
        private val surfaceTexture: SurfaceTexture
        private val decoderSurface: Surface
        private val extractor = MediaExtractor()
        private val decoder: MediaCodec

        private val frameSyncLock = Object()
        private var frameAvailable = false

        private val bufferInfo = MediaCodec.BufferInfo()
        private var inputDone = false
        private var outputDone = false
        private var hasFirstFrame = false
        private var currentFrameGlobalPtsUs = -1L
        private var lastDecodedGlobalPtsUs = 0L
        private var loopOffsetUs = 0L

        init {
            val tex = IntArray(1)
            GLES30.glGenTextures(1, tex, 0)
            oesTextureId = tex[0]
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

            surfaceTexture = SurfaceTexture(oesTextureId)
            surfaceTexture.setOnFrameAvailableListener({
                synchronized(frameSyncLock) {
                    frameAvailable = true
                    frameSyncLock.notifyAll()
                }
            }, Handler(handlerThread.looper))
            decoderSurface = Surface(surfaceTexture)

            var rot = 0
            var metaW = 0
            var metaH = 0
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, uri)
                rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                metaW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                metaH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            }
            runCatching { retriever.release() }

            extractor.setDataSource(context, uri, null)
            var videoTrackIdx = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")) {
                    videoTrackIdx = i
                    videoFormat = fmt
                    break
                }
            }
            if (videoTrackIdx < 0 || videoFormat == null) {
                release()
                error("No video track found in selected background")
            }
            extractor.selectTrack(videoTrackIdx)

            val fmtRot = if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                videoFormat.getInteger(MediaFormat.KEY_ROTATION)
            } else {
                rot
            }
            videoRotationDeg = ((fmtRot % 360) + 360) % 360
            if (!videoFormat.containsKey(MediaFormat.KEY_ROTATION) && videoRotationDeg != 0) {
                videoFormat.setInteger(MediaFormat.KEY_ROTATION, videoRotationDeg)
            }

            val rawW = if (metaW > 0) metaW else videoFormat.getInteger(MediaFormat.KEY_WIDTH)
            val rawH = if (metaH > 0) metaH else videoFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val displayW = if (videoRotationDeg == 90 || videoRotationDeg == 270) rawH else rawW
            val displayH = if (videoRotationDeg == 90 || videoRotationDeg == 270) rawW else rawH

            val srcAspect = displayW.coerceAtLeast(1).toFloat() / displayH.coerceAtLeast(1).toFloat()
            val dstAspect = outWidth.toFloat() / outHeight.toFloat()
            if (srcAspect > dstAspect) {
                cropScaleX = (dstAspect / srcAspect).coerceIn(0.05f, 1f)
                cropScaleY = 1f
            } else {
                cropScaleX = 1f
                cropScaleY = (srcAspect / dstAspect).coerceIn(0.05f, 1f)
            }

            val mime = videoFormat.getString(MediaFormat.KEY_MIME) ?: error("Unknown video MIME")
            decoder = try {
                MediaCodec.createDecoderByType(mime).apply {
                    configure(videoFormat, decoderSurface, null, 0)
                    start()
                }
            } catch (e: Throwable) {
                release()
                throw IllegalStateException("Background video codec unsupported on this device", e)
            }
            android.opengl.Matrix.setIdentityM(stMatrix, 0)
        }

        fun advanceToTimeUs(targetTimeUs: Long) {
            if (hasFirstFrame && currentFrameGlobalPtsUs >= targetTimeUs) return

            var guard = 0
            while (guard < 400) {
                guard++

                if (inputDone && outputDone) {
                    // Бесшовное зацикливание фонового видео
                    decoder.flush()
                    extractor.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    loopOffsetUs = max(loopOffsetUs + 33_333L, lastDecodedGlobalPtsUs + 33_333L)
                    inputDone = false
                    outputDone = false
                    if (!hasFirstFrame) {
                        error("Background video contains no decodable frames")
                    }
                }

                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val size = extractor.readSampleData(inBuf, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val pts = extractor.sampleTime.coerceAtLeast(0L)
                            decoder.queueInputBuffer(inIdx, 0, size, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
                if (outIdx >= 0) {
                    val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    val globalPts = loopOffsetUs + bufferInfo.presentationTimeUs.coerceAtLeast(0L)

                    if (bufferInfo.size > 0) {
                        lastDecodedGlobalPtsUs = max(lastDecodedGlobalPtsUs, globalPts)
                        val shouldRender = !hasFirstFrame || globalPts >= targetTimeUs - 18_000L
                        if (shouldRender) {
                            synchronized(frameSyncLock) {
                                frameAvailable = false
                            }
                            decoder.releaseOutputBuffer(outIdx, true)
                            if (awaitFrame()) {
                                surfaceTexture.updateTexImage()
                                surfaceTexture.getTransformMatrix(stMatrix)
                                hasFirstFrame = true
                                currentFrameGlobalPtsUs = globalPts
                            }
                            if (isEos) outputDone = true
                            if (currentFrameGlobalPtsUs >= targetTimeUs) return
                        } else {
                            decoder.releaseOutputBuffer(outIdx, false)
                            if (isEos) outputDone = true
                        }
                    } else {
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos) outputDone = true
                    }
                }
            }
        }

        private fun awaitFrame(): Boolean {
            synchronized(frameSyncLock) {
                val deadline = System.currentTimeMillis() + 1_500L
                while (!frameAvailable) {
                    val rem = deadline - System.currentTimeMillis()
                    if (rem <= 0L) return false
                    try {
                        frameSyncLock.wait(rem)
                    } catch (_: InterruptedException) {
                        return false
                    }
                }
                frameAvailable = false
                return true
            }
        }

        fun release() {
            runCatching { decoder.stop() }
            runCatching { decoder.release() }
            runCatching { extractor.release() }
            runCatching { decoderSurface.release() }
            runCatching { surfaceTexture.release() }
            runCatching { handlerThread.quitSafely() }
            runCatching { GLES30.glDeleteTextures(1, intArrayOf(oesTextureId), 0) }
        }
    }

    // endregion

    // region Offscreen OpenGL ES 3.0 Renderer

    private class ExportParticle(
        val colIndex: Int,
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var sizeNorm: Float,
        var baseAlpha: Float,
        var tint: Float,
        var phase: Float,
        var depth: Float
    )

    private class OfflineVideoGlRenderer(
        context: Context,
        surface: Surface,
        private val width: Int,
        private val height: Int,
        trackId: String,
        private val palette: CoverGlowPalette,
        overlayBitmap: Bitmap,
        private val coverRectNorm: FloatArray,
        private val showEqualizer: Boolean,
        private val showParticles: Boolean,
        bgImageBitmap: Bitmap?,
        bgVideoUri: Uri?,
        titleMarquee: TitleMarqueeData?
    ) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        private val meshProgram: Int
        private val particleProgram: Int
        private val overlayProgram: Int
        private val eqProgram: Int

        private val marqueeProgram: Int
        private var titleTexture: Int = 0
        private val titleRectNorm: FloatArray? = titleMarquee?.rectNorm
        private val titleCyclePx: Float = titleMarquee?.cyclePx ?: 0f
        private val titleWindowPx: Float = titleMarquee?.windowWidthPx ?: 0f
        private val imageBgProgram: Int
        private val videoBgProgram: Int

        private val quadVbo: Int
        private val quadEbo: Int
        private val particleVbo: Int
        private val overlayTexture: Int
        private var bgImageTexture: Int = 0
        private var bgVideoDecoder: BackgroundVideoDecoder? = null

        private val seed: Float
        private val random: Random
        private val particles: Array<ExportParticle>
        private val particleFloats = FloatArray(PARTICLE_COUNT * FLOATS_PER_PARTICLE)
        private val particleBuffer: FloatBuffer = ByteBuffer
            .allocateDirect(PARTICLE_COUNT * FLOATS_PER_PARTICLE * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        private var meshPhase = 0f
        private var particleClock = 0f
        private var prevBeat = 0f
        private var beatSurge = 0f

        init {
            initEgl(surface)

            var h = trackId.hashCode()
            h = h xor (h ushr 16)
            h *= 0x45d9f3b
            h = h xor (h ushr 16)
            seed = ((h and 0xFFFF) / 65535f) * (2f * PI.toFloat())
            random = Random(h.toLong())

            meshProgram = linkProgram(QUAD_VERTEX_SHADER, MESH_FRAGMENT_SHADER)
            particleProgram = linkProgram(PARTICLE_VERTEX_SHADER, PARTICLE_FRAGMENT_SHADER)
            overlayProgram = linkProgram(QUAD_VERTEX_SHADER, OVERLAY_FRAGMENT_SHADER)
            eqProgram = linkProgram(QUAD_VERTEX_SHADER, EQ_FRAGMENT_SHADER)
            marqueeProgram = if (titleMarquee != null) {
                linkProgram(QUAD_VERTEX_SHADER, MARQUEE_FRAGMENT_SHADER)
            } else {
                0
            }
            imageBgProgram = linkProgram(QUAD_VERTEX_SHADER, IMAGE_BG_FRAGMENT_SHADER)
            videoBgProgram = if (bgVideoUri != null) {
                linkProgram(OES_VERTEX_SHADER, OES_VIDEO_BG_FRAGMENT_SHADER, bindPosAtZero = true)
            } else {
                0
            }

            val quadVertices = floatArrayOf(-1f, -1f, -1f, 1f, 1f, 1f, 1f, -1f)
            val quadIndices = shortArrayOf(0, 1, 2, 0, 2, 3)

            val vBuf: FloatBuffer = ByteBuffer.allocateDirect(quadVertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .put(quadVertices)
                .apply { position(0) }
            val iBuf: ShortBuffer = ByteBuffer.allocateDirect(quadIndices.size * 2)
                .order(ByteOrder.nativeOrder())
                .asShortBuffer()
                .put(quadIndices)
                .apply { position(0) }

            val buffers = IntArray(3)
            GLES30.glGenBuffers(3, buffers, 0)
            quadVbo = buffers[0]
            quadEbo = buffers[1]
            particleVbo = buffers[2]

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quadVertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, quadEbo)
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, quadIndices.size * 2, iBuf, GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, particleVbo)
            GLES30.glBufferData(
                GLES30.GL_ARRAY_BUFFER,
                PARTICLE_COUNT * FLOATS_PER_PARTICLE * 4,
                null,
                GLES30.GL_DYNAMIC_DRAW
            )

            overlayTexture = uploadTexture(overlayBitmap)
            if (titleMarquee != null) {
                titleTexture = uploadTexture(titleMarquee.bitmap, repeatS = true)
            }
            if (bgImageBitmap != null) {
                bgImageTexture = uploadTexture(bgImageBitmap)
            }
            if (bgVideoUri != null) {
                bgVideoDecoder = BackgroundVideoDecoder(context, bgVideoUri, width, height)
            }


            particles = Array(PARTICLE_COUNT) { idx -> spawnParticle(idx) }
        }

        private fun uploadTexture(bitmap: Bitmap, repeatS: Boolean = false): Int {
            val tex = IntArray(1)
            GLES30.glGenTextures(1, tex, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(
                GLES30.GL_TEXTURE_2D,
                GLES30.GL_TEXTURE_WRAP_S,
                if (repeatS) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
            )
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
            return tex[0]
        }

        private fun initEgl(surface: Surface) {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
                error("eglInitialize failed")
            }

            val withRecordable = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
            )
            val fallbackAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            var chosen = EGL14.eglChooseConfig(eglDisplay, withRecordable, 0, configs, 0, 1, numConfigs, 0) &&
                    numConfigs[0] > 0 && configs[0] != null
            if (!chosen) {
                chosen = EGL14.eglChooseConfig(eglDisplay, fallbackAttribs, 0, configs, 0, 1, numConfigs, 0) &&
                        numConfigs[0] > 0 && configs[0] != null
            }
            if (!chosen) error("Could not choose EGLConfig for video export")

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) error("eglCreateContext failed")

            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) error("eglCreateWindowSurface failed")

            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                error("eglMakeCurrent failed")
            }
        }

        private fun spawnParticle(index: Int): ExportParticle {
            val col = index % GRID_COLS
            val row = index / GRID_COLS
            val cellW = 2f / GRID_COLS
            val cellH = 2f / GRID_ROWS
            val x = (-1f + (col + 0.12f + random.nextFloat() * 0.76f) * cellW).coerceIn(-0.98f, 0.98f)
            val y = (-1f + (row + 0.12f + random.nextFloat() * 0.76f) * cellH).coerceIn(-0.98f, 0.98f)

            val tier = random.nextFloat()
            val depth = 0.35f + random.nextFloat() * 0.65f
            val sizeNorm: Float
            val baseAlpha: Float
            when {
                tier < 0.56f -> {
                    sizeNorm = 0.0046f + random.nextFloat() * 0.0034f
                    baseAlpha = 0.30f + random.nextFloat() * 0.32f
                }
                tier < 0.84f -> {
                    sizeNorm = 0.0082f + random.nextFloat() * 0.0045f
                    baseAlpha = 0.22f + random.nextFloat() * 0.24f
                }
                else -> {
                    sizeNorm = 0.015f + random.nextFloat() * 0.010f
                    baseAlpha = 0.11f + random.nextFloat() * 0.13f
                }
            }
            return ExportParticle(
                colIndex = col,
                x = x,
                y = y,
                vx = (random.nextFloat() - 0.5f) * 0.036f * depth,
                vy = (0.038f + random.nextFloat() * 0.068f) * depth,
                sizeNorm = sizeNorm,
                baseAlpha = baseAlpha,
                tint = random.nextFloat(),
                phase = random.nextFloat() * (2f * PI.toFloat()),
                depth = depth
            )
        }

        fun renderFrame(
            dt: Float,
            speedScale: Float,
            beat: Float,
            bars: FloatArray,
            ptsNs: Long
        ) {
            val rise = (beat - prevBeat).coerceAtLeast(0f)
            prevBeat = beat
            if (rise > 0.045f) {
                beatSurge = min(1f, beatSurge + rise * 2.4f)
            }
            beatSurge *= (1f - dt * 4.2f).coerceIn(0.75f, 0.99f)

            meshPhase += dt * (0.34f + 0.56f * beat + 0.34f * beatSurge) * (0.75f + 0.25f * speedScale)
            particleClock += dt

            val beatEnergy = (beat * 0.72f + beatSurge * 0.28f).coerceIn(0f, 1f)
            val c0 = palette.meshColors.getOrElse(0) { palette.color }
            val c1 = palette.meshColors.getOrElse(1) { palette.color }
            val c2 = palette.meshColors.getOrElse(2) { palette.color }
            val c3 = palette.meshColors.getOrElse(3) { palette.color }

            val coverCenterU = coverRectNorm[0] + coverRectNorm[2] * 0.5f
            val coverCenterV = 1f - (coverRectNorm[1] + coverRectNorm[3] * 0.5f)
            val coverHalfU = coverRectNorm[2] * 0.5f
            val coverHalfV = coverRectNorm[3] * 0.5f

            GLES30.glViewport(0, 0, width, height)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glClearColor(0.05f, 0.05f, 0.05f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

            // 1. Фон: кастомное видео / кастомное фото / Liquid Mesh
            val videoDec = bgVideoDecoder
            when {
                videoDec != null && videoBgProgram != 0 -> {
                    videoDec.advanceToTimeUs(ptsNs / 1000L)
                    GLES30.glUseProgram(videoBgProgram)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, videoDec.oesTextureId)
                    GLES30.glUniform1i(GLES30.glGetUniformLocation(videoBgProgram, "uVideoTex"), 0)
                    GLES30.glUniformMatrix4fv(
                        GLES30.glGetUniformLocation(videoBgProgram, "uStMatrix"),
                        1,
                        false,
                        videoDec.stMatrix,
                        0
                    )
                    GLES30.glUniform2f(
                        GLES30.glGetUniformLocation(videoBgProgram, "uCropScale"),
                        videoDec.cropScaleX,
                        videoDec.cropScaleY
                    )
                    drawQuad()
                }
                bgImageTexture != 0 -> {
                    GLES30.glUseProgram(imageBgProgram)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bgImageTexture)
                    GLES30.glUniform1i(GLES30.glGetUniformLocation(imageBgProgram, "uTexture"), 0)
                    drawQuad()
                }
                else -> {
                    GLES30.glUseProgram(meshProgram)
                    GLES30.glUniform2f(GLES30.glGetUniformLocation(meshProgram, "uResolution"), width.toFloat(), height.toFloat())
                    GLES30.glUniform2f(GLES30.glGetUniformLocation(meshProgram, "uCoverCenter"), coverCenterU, coverCenterV)
                    GLES30.glUniform2f(GLES30.glGetUniformLocation(meshProgram, "uCoverHalfUv"), coverHalfU, coverHalfV)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(meshProgram, "uPhase"), meshPhase)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(meshProgram, "uSeed"), seed)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(meshProgram, "uBeat"), beatEnergy)
                    GLES30.glUniform1f(GLES30.glGetUniformLocation(meshProgram, "uIsWhite"), if (palette.isNeutralWhite) 1f else 0f)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(meshProgram, "uColor0"), c0.red, c0.green, c0.blue)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(meshProgram, "uColor1"), c1.red, c1.green, c1.blue)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(meshProgram, "uColor2"), c2.red, c2.green, c2.blue)
                    GLES30.glUniform3f(GLES30.glGetUniformLocation(meshProgram, "uColor3"), c3.red, c3.green, c3.blue)
                    drawQuad()
                }
            }

            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

            // 2. Частицы
            if (showParticles) {
                updateParticles(dt, beat)
                GLES30.glUseProgram(particleProgram)
                GLES30.glUniform3f(GLES30.glGetUniformLocation(particleProgram, "uColorA"), c0.red, c0.green, c0.blue)
                GLES30.glUniform3f(GLES30.glGetUniformLocation(particleProgram, "uColorB"), c3.red, c3.green, c3.blue)

                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, particleVbo)
                GLES30.glBufferSubData(
                    GLES30.GL_ARRAY_BUFFER,
                    0,
                    PARTICLE_COUNT * FLOATS_PER_PARTICLE * 4,
                    particleBuffer
                )
                val stride = FLOATS_PER_PARTICLE * 4
                GLES30.glEnableVertexAttribArray(0)
                GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, stride, 0)
                GLES30.glEnableVertexAttribArray(1)
                GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, stride, 8)
                GLES30.glEnableVertexAttribArray(2)
                GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, stride, 12)
                GLES30.glEnableVertexAttribArray(3)
                GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, stride, 16)
                GLES30.glDrawArrays(GLES30.GL_POINTS, 0, PARTICLE_COUNT)
                GLES30.glDisableVertexAttribArray(1)
                GLES30.glDisableVertexAttribArray(2)
                GLES30.glDisableVertexAttribArray(3)
            }

            // 3. Обложка, вертикальные логотипы FVKLI, текст и теги
            GLES30.glUseProgram(overlayProgram)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, overlayTexture)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(overlayProgram, "uTexture"), 0)
            drawQuad()

            // 5. Бегущая строка названия трека (Apple Music style)
            val tRect = titleRectNorm
            if (titleTexture != 0 && marqueeProgram != 0 && tRect != null && titleCyclePx > 1f) {
                val timeSec = ptsNs / 1_000_000_000f
                val scrollSpeedPx = (titleWindowPx * MARQUEE_SPEED_FRAC).coerceAtLeast(1f)
                val scrollDurationSec = titleCyclePx / scrollSpeedPx
                val periodSec = MARQUEE_HOLD_SEC + scrollDurationSec
                val phaseSec = timeSec % periodSec
                val scrollPx = if (phaseSec <= MARQUEE_HOLD_SEC) {
                    0f
                } else {
                    (phaseSec - MARQUEE_HOLD_SEC) * scrollSpeedPx
                }
                val fadePx = (titleWindowPx * MARQUEE_FADE_FRAC).coerceAtLeast(1f)
                val leftFade = ((scrollPx / fadePx).coerceIn(0f, 1f)) *
                        (((titleCyclePx - scrollPx) / fadePx).coerceIn(0f, 1f))

                GLES30.glUseProgram(marqueeProgram)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, titleTexture)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(marqueeProgram, "uTitleTex"), 0)
                GLES30.glUniform4f(
                    GLES30.glGetUniformLocation(marqueeProgram, "uTitleRect"),
                    tRect[0], tRect[1], tRect[2], tRect[3]
                )
                GLES30.glUniform1f(GLES30.glGetUniformLocation(marqueeProgram, "uScrollCycle"), scrollPx / titleCyclePx)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(marqueeProgram, "uWindowOverCycle"), titleWindowPx / titleCyclePx)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(marqueeProgram, "uFadeFrac"), MARQUEE_FADE_FRAC)
                GLES30.glUniform1f(GLES30.glGetUniformLocation(marqueeProgram, "uLeftFade"), leftFade)
                drawQuad()
            }

            // 4. Белый векторный эквалайзер поверх обложки
            if (showEqualizer) {
                GLES30.glUseProgram(eqProgram)
                GLES30.glUniform2f(GLES30.glGetUniformLocation(eqProgram, "uResolution"), width.toFloat(), height.toFloat())
                GLES30.glUniform4f(
                    GLES30.glGetUniformLocation(eqProgram, "uCoverRect"),
                    coverRectNorm[0],
                    coverRectNorm[1],
                    coverRectNorm[2],
                    coverRectNorm[3]
                )
                GLES30.glUniform1fv(GLES30.glGetUniformLocation(eqProgram, "uBars"), bars.size, bars, 0)
                drawQuad()
            }

            GLES30.glDisable(GLES30.GL_BLEND)
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)

        }

        private fun updateParticles(dt: Float, beat: Float) {
            val minDim = min(width, height).toFloat()
            val cellW = 2f / GRID_COLS
            val surgeBoost = 1f + beatSurge * 2.3f + beat * 0.60f

            var idx = 0
            for (p in particles) {
                val driftX = sin(particleClock * 0.72f + p.phase) * 0.020f * p.depth
                p.x += (p.vx + driftX) * dt * (1f + beatSurge * 0.75f)
                p.y += p.vy * dt * surgeBoost

                if (p.y > 1.08f) {
                    p.y = -1.06f - random.nextFloat() * 0.08f
                    p.x = (-1f + (p.colIndex + 0.08f + random.nextFloat() * 0.84f) * cellW)
                        .coerceIn(-0.98f, 0.98f)
                }
                if (p.x < -1.06f) p.x = 1.04f
                if (p.x > 1.06f) p.x = -1.04f

                val fadeY = smoothstep(-1.05f, -0.78f, p.y) * (1f - smoothstep(0.78f, 1.05f, p.y))
                val fadeX = smoothstep(-1.05f, -0.88f, p.x) * (1f - smoothstep(0.88f, 1.05f, p.x))
                val twinkle = 0.68f + 0.32f * sin(particleClock * 1.55f + p.phase)
                val beatSparkle = 1f + (beatSurge * 0.55f + beat * 0.22f) * p.depth
                val alpha = (p.baseAlpha * fadeX * fadeY * twinkle * beatSparkle).coerceIn(0f, 0.82f)
                val sizePx = (p.sizeNorm * minDim * (1f + beatSurge * 0.22f * p.depth)).coerceIn(3.5f, 32f)

                particleFloats[idx++] = p.x
                particleFloats[idx++] = p.y
                particleFloats[idx++] = sizePx
                particleFloats[idx++] = alpha
                particleFloats[idx++] = p.tint
            }

            particleBuffer.clear()
            particleBuffer.put(particleFloats)
            particleBuffer.flip()
        }

        private fun drawQuad() {
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, quadEbo)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, 6, GLES30.GL_UNSIGNED_SHORT, 0)
        }

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun linkProgram(vertSrc: String, fragSrc: String, bindPosAtZero: Boolean = false): Int {
            val vert = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
            val frag = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
            val prog = GLES30.glCreateProgram()
            GLES30.glAttachShader(prog, vert)
            GLES30.glAttachShader(prog, frag)
            if (bindPosAtZero) {
                GLES30.glBindAttribLocation(prog, 0, "aPosition")
            }
            GLES30.glLinkProgram(prog)
            GLES30.glDeleteShader(vert)
            GLES30.glDeleteShader(frag)
            val status = IntArray(1)
            GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
            if (status[0] == 0) {
                val log = GLES30.glGetProgramInfoLog(prog)
                GLES30.glDeleteProgram(prog)
                error("Shader link failed: $log")
            }
            return prog
        }

        private fun compileShader(type: Int, src: String): Int {
            val shader = GLES30.glCreateShader(type)
            GLES30.glShaderSource(shader, src)
            GLES30.glCompileShader(shader)
            val status = IntArray(1)
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                val log = GLES30.glGetShaderInfoLog(shader)
                GLES30.glDeleteShader(shader)
                error("Shader compile failed: $log")
            }
            return shader
        }

        fun release() {
            runCatching { bgVideoDecoder?.release() }
            bgVideoDecoder = null
            runCatching {
                GLES30.glDeleteBuffers(3, intArrayOf(quadVbo, quadEbo, particleVbo), 0)
                GLES30.glDeleteTextures(1, intArrayOf(overlayTexture), 0)
                if (bgImageTexture != 0) GLES30.glDeleteTextures(1, intArrayOf(bgImageTexture), 0)
                GLES30.glDeleteProgram(meshProgram)
                GLES30.glDeleteProgram(particleProgram)
                GLES30.glDeleteProgram(overlayProgram)
                GLES30.glDeleteProgram(eqProgram)
                GLES30.glDeleteProgram(imageBgProgram)
                if (videoBgProgram != 0) GLES30.glDeleteProgram(videoBgProgram)
                if (titleTexture != 0) GLES30.glDeleteTextures(1, intArrayOf(titleTexture), 0)
                if (marqueeProgram != 0) GLES30.glDeleteProgram(marqueeProgram)
            }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
        }
    }
    private const val MARQUEE_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uTitleTex;
uniform vec4 uTitleRect;
uniform float uScrollCycle;
uniform float uWindowOverCycle;
uniform float uFadeFrac;
uniform float uLeftFade;

void main() {
    vec2 screenUv = vec2(vUv.x, 1.0 - vUv.y);
    vec2 local = (screenUv - uTitleRect.xy) / max(uTitleRect.zw, vec2(0.0001));
    if (local.x < 0.0 || local.x > 1.0 || local.y < 0.0 || local.y > 1.0) discard;

    float texU = local.x * uWindowOverCycle + uScrollCycle;
    vec4 texCol = texture(uTitleTex, vec2(texU, local.y));

    float leftMask = mix(1.0, smoothstep(0.0, uFadeFrac, local.x), uLeftFade);
    float rightMask = smoothstep(1.0, 1.0 - uFadeFrac, local.x);
    float mask = leftMask * rightMask;

    fragColor = texCol * mask;
}
"""
    // endregion

    // region Shaders

    private const val QUAD_VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPosition;
out vec2 vUv;
void main() {
    vUv = aPosition * 0.5 + 0.5;
    gl_Position = vec4(aPosition, 0.0, 1.0);
}
"""

    private const val MESH_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;

uniform vec2 uResolution;
uniform vec2 uCoverCenter;
uniform vec2 uCoverHalfUv;
uniform float uPhase;
uniform float uSeed;
uniform float uBeat;
uniform float uIsWhite;
uniform vec3 uColor0;
uniform vec3 uColor1;
uniform vec3 uColor2;
uniform vec3 uColor3;

void main() {
    float aspectY = uResolution.y / max(uResolution.x, 1.0);
    vec2 p = (vUv - 0.5) * vec2(1.0, aspectY);

    float t = uPhase;
    float s = uSeed;

    vec2 w = p;
    w.x += 0.17 * sin(p.y * 2.2 + t * 0.52 + s) + 0.09 * cos(p.x * 3.0 - t * 0.39 + s * 1.7);
    w.y += 0.19 * cos(p.x * 2.4 - t * 0.45 + s * 1.3) + 0.10 * sin(p.y * 2.6 + t * 0.34 - s);

    vec2 q = w;
    q.x += 0.09 * sin(w.y * 3.1 - t * 0.31 + s * 0.6);
    q.y += 0.10 * cos(w.x * 2.9 + t * 0.28 - s * 0.9);

    vec2 c0 = vec2( 0.34 * sin(t * 0.41 + s),         0.52 * cos(t * 0.33 + s * 1.2) + 0.14);
    vec2 c1 = vec2( 0.38 * cos(t * 0.36 - s * 0.8),  -0.58 * sin(t * 0.28 + s * 0.5) - 0.18);
    vec2 c2 = vec2(-0.36 * sin(t * 0.46 + s * 2.1),   0.54 * sin(t * 0.34 - s * 1.4) + 0.04);
    vec2 c3 = vec2( 0.30 * cos(t * 0.30 + s * 2.7),  -0.46 * cos(t * 0.42 + s * 0.9) + 0.26);

    float beatSpread = 1.0 + 0.16 * uBeat;
    float w0 = exp(-dot(q - c0, q - c0) / (0.34 * beatSpread));
    float w1 = exp(-dot(q - c1, q - c1) / 0.52);
    float w2 = exp(-dot(q - c2, q - c2) / (0.36 * beatSpread));
    float w3 = exp(-dot(q - c3, q - c3) / (0.28 * beatSpread));

    float wDark = 0.82;
    vec3 deepBase = uColor1 * 0.26;

    float wSum = w0 + w1 + w2 + w3 + wDark;
    vec3 col = (uColor0 * w0 + uColor1 * w1 + uColor2 * w2 + uColor3 * w3 + deepBase * wDark) / wSum;

    float ribbon = smoothstep(0.35, 0.92, (w0 + w3) / max(wSum, 0.001));
    col += uColor3 * ribbon * (0.07 + 0.13 * uBeat) * mix(1.0, 0.45, uIsWhite);

    vec2 coverDelta = (vUv - uCoverCenter) / max(uCoverHalfUv, vec2(0.001));
    float coverDist = length(coverDelta * vec2(0.84, 0.72));
    float aura = exp(-coverDist * coverDist * 0.50);
    col += mix(uColor0, uColor3, 0.36) * aura * (0.04 + 0.22 * uBeat) * mix(1.0, 0.50, uIsWhite);

    float vig = 1.0 - smoothstep(0.42, 1.32, length((vUv - vec2(0.5, 0.56)) * vec2(1.0, 0.86))) * 0.34;
    float bottomShade = mix(0.32, 1.0, smoothstep(0.0, 0.46, vUv.y));
    float topShade = mix(0.60, 1.0, smoothstep(1.0, 0.80, vUv.y));
    col *= vig * bottomShade * topShade;

    col = (col / (col + vec3(0.86))) * 1.18;
    col = mix(vec3(0.047), col, 0.96);

    float r1 = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    float r2 = fract(sin(dot(gl_FragCoord.xy + vec2(1.7, 3.1), vec2(39.346, 11.135))) * 43758.5453);
    col += (r1 - r2) / 255.0;

    fragColor = vec4(clamp(col, vec3(0.0), vec3(1.0)), 1.0);
}
"""

    private const val IMAGE_BG_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTexture;
void main() {
    vec3 col = texture(uTexture, vec2(vUv.x, 1.0 - vUv.y)).rgb;
    float vig = 1.0 - smoothstep(0.45, 1.25, length((vUv - vec2(0.5)) * vec2(1.0, 0.88))) * 0.28;
    col *= 0.66 * vig;
    fragColor = vec4(col, 1.0);
}
"""

    private const val OES_VERTEX_SHADER = """#version 100
precision highp float;
attribute vec2 aPosition;
varying vec2 vUv;
void main() {
    vUv = aPosition * 0.5 + 0.5;
    gl_Position = vec4(aPosition, 0.0, 1.0);
}
"""

    private const val OES_VIDEO_BG_FRAGMENT_SHADER = """#version 100
#extension GL_OES_EGL_image_external : require
precision highp float;
varying vec2 vUv;
uniform samplerExternalOES uVideoTex;
uniform mat4 uStMatrix;
uniform vec2 uCropScale;
void main() {
    vec2 cropped = (vUv - vec2(0.5)) * uCropScale + vec2(0.5);
    vec2 texUv = (uStMatrix * vec4(cropped, 0.0, 1.0)).xy;
    vec3 col = texture2D(uVideoTex, texUv).rgb;
    float vig = 1.0 - smoothstep(0.45, 1.25, length((vUv - vec2(0.5)) * vec2(1.0, 0.88))) * 0.28;
    col *= 0.66 * vig;
    gl_FragColor = vec4(col, 1.0);
}
"""

    private const val PARTICLE_VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPos;
layout(location = 1) in float aSize;
layout(location = 2) in float aAlpha;
layout(location = 3) in float aTint;
out float vAlpha;
out float vTint;
out float vSoft;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
    gl_PointSize = aSize;
    vAlpha = aAlpha;
    vTint = aTint;
    vSoft = smoothstep(7.0, 17.0, aSize);
}
"""

    private const val PARTICLE_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in float vAlpha;
in float vTint;
in float vSoft;
out vec4 fragColor;
uniform vec3 uColorA;
uniform vec3 uColorB;
void main() {
    vec2 d = gl_PointCoord - vec2(0.5);
    float r2 = dot(d, d) * 4.0;
    if (r2 >= 1.0) discard;

    float speck = exp(-r2 * 4.8) * 0.82 + pow(1.0 - r2, 2.2) * 0.35;
    float bokeh = pow(1.0 - r2, 1.8) * 0.78;
    float falloff = clamp(mix(speck, bokeh, vSoft), 0.0, 1.0);

    vec3 tint = mix(uColorA, uColorB, vTint);
    vec3 rgb = mix(tint, vec3(1.0), mix(0.80, 0.56, vSoft));
    float a = clamp(falloff * vAlpha, 0.0, 1.0);
    fragColor = vec4(rgb * a, a);
}
"""

    private const val OVERLAY_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTexture;
void main() {
    fragColor = texture(uTexture, vec2(vUv.x, 1.0 - vUv.y));
}
"""

    private const val EQ_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform vec2 uResolution;
uniform vec4 uCoverRect;
uniform float uBars[39];

void main() {
    vec2 screenUv = vec2(vUv.x, 1.0 - vUv.y);
    vec2 local = (screenUv - uCoverRect.xy) / max(uCoverRect.zw, vec2(0.0001));
    if (local.x < 0.0 || local.x > 1.0 || local.y < 0.0 || local.y > 1.0) discard;

    vec2 cornerD = abs(local - vec2(0.5)) - vec2(0.5 - 0.062);
    if (length(max(cornerD, vec2(0.0))) > 0.062) discard;

    float distGlow = length(local - vec2(0.5, 0.75)) / 0.38;
    float glowA = 0.0;
    if (distGlow < 1.0) {
        glowA = distGlow < 0.65
            ? mix(0.22, 0.08, distGlow / 0.65)
            : mix(0.08, 0.0, (distGlow - 0.65) / 0.35);
    }

    float margin = 0.165;
    float stepX = (1.0 - 2.0 * margin) / 38.0;
    float barW = clamp(stepX * 0.42, 0.0038, 0.0066);
    float halfW = barW * 0.5;
    float shadowHalfW = halfW + 0.0028;
    float aa = 1.4 / max(uResolution.x * uCoverRect.z, 1.0);

    int centerIdx = clamp(int(floor((local.x - margin) / stepX + 0.5)), 0, 38);
    float shadowA = 0.0;
    float whiteA = 0.0;

    for (int offset = -1; offset <= 1; offset++) {
        int idx = centerIdx + offset;
        if (idx < 0 || idx > 38) continue;
        float bx = margin + float(idx) * stepX;
        float v = clamp(uBars[idx], 0.0, 1.0);
        float minHalfH = barW * 0.55;
        float halfH = minHalfH + (0.095 - minHalfH) * v;
        float dy = max(abs(local.y - 0.75) - halfH, 0.0);
        float dist = length(vec2(local.x - bx, dy));

        shadowA = max(shadowA, smoothstep(shadowHalfW + aa, shadowHalfW - aa, dist) * 0.28);
        whiteA = max(whiteA, smoothstep(halfW + aa, halfW - aa, dist) * (0.74 + 0.24 * v));
    }

    float a = glowA;
    a = shadowA + a * (1.0 - shadowA);
    vec3 rgb = vec3(whiteA);
    a = whiteA + a * (1.0 - whiteA);
    if (a <= 0.002) discard;

    fragColor = vec4(rgb, a);
}
"""

    // endregion
}