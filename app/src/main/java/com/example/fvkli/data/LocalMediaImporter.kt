package com.example.fvkli.data

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import com.example.fvkli.core.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

object LocalMediaImporter {

    private val videoExtensions = setOf("mp4", "mov", "mkv", "avi", "3gp")

    suspend fun importLocalFile(
        context: Context,
        uri: Uri,
        targetPlaylistId: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val audioDir = TrackStorage.getTracksDir(context)
            val trackId = TrackStorage.generateTrackId()

            val displayName = FileUtils.getDisplayFileName(context, uri)
            val ext = displayName.substringAfterLast('.', "m4a").lowercase()
            val rawName = displayName.substringBeforeLast('.')

            val targetFile = if (ext in videoExtensions) {
                val m4aFile = File(audioDir, "$trackId.m4a")
                if (extractAudioFromVideo(context, uri, m4aFile)) {
                    m4aFile
                } else {
                    FileUtils.copyUriToFile(context, uri, File(audioDir, "$trackId.$ext"))
                }
            } else {
                val safeExt = if (ext in TrackStorage.audioExtensions) ext else "m4a"
                FileUtils.copyUriToFile(context, uri, File(audioDir, "$trackId.$safeExt"))
            }

            extractEmbeddedCover(context, uri, File(audioDir, "$trackId.jpg"))

            val (artist, title) = TrackStorage.parseArtistAndTitle(rawName, "Unknown")
            TrackStorage.saveTrackMetaSync(
                dir = audioDir,
                id = trackId,
                artist = artist,
                title = title,
                playlistId = targetPlaylistId
            )

            targetFile
        }
    }

    private fun extractAudioFromVideo(context: Context, uri: Uri, outFile: File): Boolean {
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        return runCatching {
            val activeExtractor = MediaExtractor().also {
                it.setDataSource(context, uri, null)
                extractor = it
            }

            var audioIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until activeExtractor.trackCount) {
                val format = activeExtractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioIndex < 0 || audioFormat == null) {
                return@runCatching false
            }

            activeExtractor.selectTrack(audioIndex)
            val activeMuxer = MediaMuxer(
                outFile.absolutePath,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            ).also { muxer = it }

            val muxerTrack = activeMuxer.addTrack(audioFormat)
            activeMuxer.start()
            muxerStarted = true

            val buffer = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val sampleSize = activeExtractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = activeExtractor.sampleTime
                info.flags = activeExtractor.sampleFlags
                activeMuxer.writeSampleData(muxerTrack, buffer, info)
                activeExtractor.advance()
            }
            true
        }.also {
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor?.release() }
        }.getOrElse {
            outFile.delete()
            false
        }
    }

    private fun extractEmbeddedCover(context: Context, uri: Uri, targetCover: File) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture
            if (bytes != null && BitmapFactory.decodeByteArray(bytes, 0, bytes.size) != null) {
                targetCover.writeBytes(bytes)
            }
        } catch (_: Exception) {

        } finally {
            runCatching { retriever.release() }
        }
    }
}