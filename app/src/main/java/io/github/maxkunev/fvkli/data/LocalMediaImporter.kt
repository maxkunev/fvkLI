package io.github.maxkunev.fvkli.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import io.github.maxkunev.fvkli.core.util.FileHashUtils
import io.github.maxkunev.fvkli.core.util.FileUtils
import io.github.maxkunev.fvkli.core.util.TrackMetadataParser
import io.github.maxkunev.fvkli.models.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.nio.ByteBuffer

data class LocalImportBatchResult(
    val addedCount: Int,
    val duplicateCount: Int,
    val failedCount: Int,
    val firstError: String? = null
)

object LocalMediaImporter {

    private val videoExtensions = setOf("mp4", "mov", "mkv", "avi", "3gp")

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        var bytesRead: Long = 0L
            private set

        override fun read(): Int {
            val b = super.read()
            if (b != -1) bytesRead++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = super.read(b, off, len)
            if (count > 0) bytesRead += count
            return count
        }
    }

    private data class EmbeddedMediaInfo(
        val artist: String?,
        val title: String?,
        val coverFileName: String?
    )

    suspend fun importLocalFiles(
        context: Context,
        uris: List<Uri>,
        targetPlaylistId: String? = null
    ): LocalImportBatchResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) {
            return@withContext LocalImportBatchResult(0, 0, 0)
        }

        val knownHashes = LibraryRepository.getAllFileHashesSync(context).toMutableSet()
        val legacyBySize: MutableMap<Long, MutableList<Track>> = LibraryRepository
            .getLegacyTracksWithoutHashSync(context)
            .filter { it.file.exists() }
            .groupBy { it.file.length() }
            .mapValues { it.value.toMutableList() }
            .toMutableMap()

        var added = 0
        var duplicates = 0
        var failed = 0
        var firstError: String? = null

        for (uri in uris) {
            val outcome = runCatching {
                importSingleInternal(
                    context = context,
                    uri = uri,
                    targetPlaylistId = targetPlaylistId,
                    knownHashes = knownHashes,
                    legacyBySize = legacyBySize
                )
            }

            outcome.onSuccess { wasAdded ->
                if (wasAdded) added++ else duplicates++
            }.onFailure { err ->
                failed++
                if (firstError == null) {
                    firstError = err.message ?: err.javaClass.simpleName
                }
            }
        }

        LocalImportBatchResult(
            addedCount = added,
            duplicateCount = duplicates,
            failedCount = failed,
            firstError = firstError
        )
    }

    suspend fun importLocalFile(
        context: Context,
        uri: Uri,
        targetPlaylistId: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val result = importLocalFiles(context, listOf(uri), targetPlaylistId)
        if (result.failedCount > 0) {
            Result.failure(IllegalStateException(result.firstError ?: "Failed to import file"))
        } else {
            Result.success(result.addedCount > 0)
        }
    }

    private fun importSingleInternal(
        context: Context,
        uri: Uri,
        targetPlaylistId: String?,
        knownHashes: MutableSet<String>,
        legacyBySize: MutableMap<Long, MutableList<Track>>
    ): Boolean {
        val (sourceHash, sourceSize) = computeUriHashAndSize(context, uri)
            ?: error("Cannot read selected file")

        if (isDuplicate(context, sourceHash, sourceSize, knownHashes, legacyBySize)) {
            return false
        }

        val audioDir = TrackStorage.getTracksDir(context)
        val trackId = TrackStorage.generateTrackId()

        val displayName = FileUtils.getDisplayFileName(context, uri)
        val ext = displayName.substringAfterLast('.', "m4a").lowercase()
        val rawName = displayName.substringBeforeLast('.')

        val finalAudioFile: File = if (ext in videoExtensions) {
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

        val embedded = extractEmbeddedMetadataAndCover(
            context = context,
            uri = uri,
            targetCover = File(audioDir, "$trackId.jpg")
        )

        val parsed = TrackMetadataParser.parseLocal(
            id3Artist = embedded.artist,
            id3Title = embedded.title,
            fileNameWithoutExt = rawName
        )

        val effectivePlaylistId = targetPlaylistId?.takeIf { pId ->
            LibraryRepository.playlistExistsSync(context, pId)
        }

        LibraryRepository.insertTrackSync(
            context = context,
            id = trackId,
            artist = parsed.artist,
            title = parsed.title,
            audioFileName = finalAudioFile.name,
            coverFileName = embedded.coverFileName,
            playlistId = effectivePlaylistId,
            fileHash = sourceHash
        )

        knownHashes.add(sourceHash)
        return true
    }

    private fun computeUriHashAndSize(context: Context, uri: Uri): Pair<String, Long>? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { raw ->
                val counting = CountingInputStream(raw)
                val hash = FileHashUtils.sha256(counting)
                hash to counting.bytesRead
            }
        }.getOrNull()
    }

    private fun isDuplicate(
        context: Context,
        sourceHash: String,
        sourceSize: Long,
        knownHashes: MutableSet<String>,
        legacyBySize: MutableMap<Long, MutableList<Track>>
    ): Boolean {
        if (sourceHash in knownHashes) return true

        val candidates = legacyBySize.remove(sourceSize) ?: return false
        for (track in candidates) {
            val hash = FileHashUtils.sha256(track.file) ?: continue
            knownHashes.add(hash)
            LibraryRepository.updateTrackFileHashSync(context, track.id, hash)
        }
        return sourceHash in knownHashes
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

    private fun extractEmbeddedMetadataAndCover(
        context: Context,
        uri: Uri,
        targetCover: File
    ): EmbeddedMediaInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture
            val savedCover = if (bytes != null) {
                FileUtils.saveResizedCoverFromBytes(bytes, targetCover)
            } else {
                null
            }
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?.takeIf { it.isNotBlank() }
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }
            EmbeddedMediaInfo(artist = artist, title = title, coverFileName = savedCover?.name)
        } catch (_: Exception) {
            EmbeddedMediaInfo(artist = null, title = null, coverFileName = null)
        } finally {
            runCatching { retriever.release() }
        }
    }
}