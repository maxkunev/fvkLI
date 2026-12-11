package io.github.maxkunev.fvkli.data

import android.content.Context
import android.net.Uri
import io.github.maxkunev.fvkli.core.util.FileUtils
import io.github.maxkunev.fvkli.core.util.UrlUtils
import io.github.maxkunev.fvkli.data.db.FvkDatabase
import io.github.maxkunev.fvkli.data.db.LegacyJsonMigrator
import io.github.maxkunev.fvkli.data.db.LibraryDao
import io.github.maxkunev.fvkli.data.db.PlaylistEntity
import io.github.maxkunev.fvkli.data.db.TrackEntity
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.models.TrackAudioEffects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.abs

data class LibrarySnapshot(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList()
)

object LibraryRepository {

    private fun db(context: Context): FvkDatabase {
        val appContext = context.applicationContext
        LegacyJsonMigrator.migrateIfNeededSync(appContext)
        return FvkDatabase.getInstance(appContext)
    }

    private fun dao(context: Context): LibraryDao = db(context).libraryDao()

    fun observeLibrary(context: Context): Flow<LibrarySnapshot> {
        val appContext = context.applicationContext
        val tracksDir = TrackStorage.getTracksDir(appContext)
        val coversDir = PlaylistStorage.coversDir(appContext)

        return flow {
            withContext(Dispatchers.IO) {
                reconcileOnStartupSync(appContext)
            }
            val libraryDao = FvkDatabase.getInstance(appContext).libraryDao()
            emitAll(
                combine(
                    libraryDao.observeAllTracks(),
                    libraryDao.observeAllPlaylists()
                ) { trackEntities, playlistEntities ->
                    LibrarySnapshot(
                        tracks = trackEntities.map { it.toModel(tracksDir) },
                        playlists = playlistEntities.map { it.toModel(coversDir) }
                    )
                }.flowOn(Dispatchers.IO)
            )
        }
    }

    private fun reconcileOnStartupSync(context: Context) {
        val database = db(context)
        val libraryDao = database.libraryDao()
        val tracksDir = TrackStorage.getTracksDir(context)

        val missingIds = libraryDao.getAllTracksSync()
            .filterNot { File(tracksDir, it.audioFileName).exists() }
            .map { it.id }

        if (missingIds.isNotEmpty()) {
            missingIds.chunked(500).forEach { chunk ->
                libraryDao.deleteTracksByIdsSync(chunk)
            }
        }
        pruneEmptyPlaylistsAndHealSync(context)
    }

    private fun pruneEmptyPlaylistsAndHealSync(context: Context) {
        val database = db(context)
        val libraryDao = database.libraryDao()
        var validPlaylistIds: Set<String> = emptySet()
        var emptyCoverNames: List<String> = emptyList()

        database.runInTransaction {
            val nonEmpty = libraryDao.getNonEmptyPlaylistIdsSync().toHashSet()
            val allPlaylists = libraryDao.getAllPlaylistsSync()
            val emptyPlaylists = allPlaylists.filter { it.id !in nonEmpty }
            if (emptyPlaylists.isNotEmpty()) {
                libraryDao.deletePlaylistsByIdsSync(emptyPlaylists.map { it.id })
                emptyCoverNames = emptyPlaylists.mapNotNull { it.coverFileName }
            }
            libraryDao.healOrphanTracksSync()
            validPlaylistIds = allPlaylists
                .asSequence()
                .filter { it.id in nonEmpty }
                .map { it.id }
                .toSet()
        }

        emptyCoverNames.forEach { PlaylistStorage.deleteCoverFile(context, it) }
        DownloadQueueManager.detachMissingPlaylistsSync(context, validPlaylistIds)
    }

    // --- Быстрые синхронные запросы для загрузчика, импорта и DSP ---

    fun existsByNormalizedUrlSync(context: Context, normalizedUrl: String): Boolean {
        return dao(context).existsByNormalizedUrlSync(normalizedUrl)
    }

    fun getAllNormalizedUrlsSync(context: Context): Set<String> {
        return dao(context).getAllNormalizedUrlsSync().toHashSet()
    }

    fun getAllFileHashesSync(context: Context): Set<String> {
        return dao(context).getAllFileHashesSync().toHashSet()
    }

    fun getLegacyTracksWithoutHashSync(context: Context): List<Track> {
        val tracksDir = TrackStorage.getTracksDir(context)
        return dao(context).getTracksWithoutHashSync().map { it.toModel(tracksDir) }
    }

    fun updateTrackFileHashSync(context: Context, id: String, fileHash: String) {
        dao(context).updateTrackFileHashSync(id, fileHash)
    }

    fun playlistExistsSync(context: Context, playlistId: String): Boolean {
        return dao(context).playlistExistsSync(playlistId)
    }

    fun findPlaylistIdByNameSync(context: Context, name: String): String? {
        return dao(context).findPlaylistByNameSync(name)?.id
    }

    fun getOrCreatePlaylistByNameSync(context: Context, name: String): String {
        val trimmed = name.trim()
        val database = db(context)
        val libraryDao = database.libraryDao()
        var resolvedId = ""
        database.runInTransaction {
            val existing = libraryDao.findPlaylistByNameSync(trimmed)
            if (existing != null) {
                resolvedId = existing.id
            } else {
                val id = UUID.randomUUID().toString()
                val nextOrder = libraryDao.getMaxPlaylistSortOrderSync() + 1
                libraryDao.insertPlaylistSync(
                    PlaylistEntity(
                        id = id,
                        name = trimmed,
                        coverFileName = null,
                        hideAutoCover = false,
                        createdAt = System.currentTimeMillis(),
                        sortOrder = nextOrder
                    )
                )
                resolvedId = id
            }
        }
        return resolvedId
    }

    fun insertTrackSync(
        context: Context,
        id: String,
        artist: String,
        title: String,
        audioFileName: String,
        coverFileName: String? = null,
        playlistId: String? = null,
        sourceUrl: String? = null,
        fileHash: String? = null,
        createdAt: Long = System.currentTimeMillis()
    ) {
        val libraryDao = dao(context)
        val validPlaylistId = playlistId
            ?.takeIf { it.isNotBlank() && libraryDao.playlistExistsSync(it) }
        libraryDao.insertTrackSync(
            TrackEntity(
                id = id,
                title = title.trim().ifBlank { id },
                artist = artist.trim().ifBlank { "Unknown" },
                audioFileName = audioFileName,
                coverFileName = coverFileName?.takeIf { it.isNotBlank() },
                playlistId = validPlaylistId,
                sourceUrl = sourceUrl?.takeIf { it.isNotBlank() },
                normalizedSourceUrl = UrlUtils.normalizeSourceUrl(sourceUrl),
                fileHash = fileHash?.takeIf { it.isNotBlank() },
                createdAt = createdAt
            )
        )
    }

    fun assignTracksToPlaylistSync(
        context: Context,
        trackIds: Collection<String>,
        playlistId: String?
    ) {
        if (trackIds.isEmpty()) return
        val libraryDao = dao(context)
        val cleanId = playlistId?.takeIf { it.isNotBlank() }
        trackIds.toList().chunked(500).forEach { chunk ->
            libraryDao.assignTracksToPlaylistSync(chunk, cleanId)
        }
        pruneEmptyPlaylistsAndHealSync(context)
    }

    fun updateTrackGainDbSync(context: Context, id: String, gainDb: Float) {
        if (!gainDb.isFinite()) return
        dao(context).updateTrackGainDbSync(id, gainDb.coerceIn(-12f, 12f))
    }

    // --- Suspend-операции для UI / ViewModel ---

    suspend fun updateTrackMeta(
        context: Context,
        id: String,
        newArtist: String,
        newTitle: String,
        newCoverUri: Uri? = null,
        removeCover: Boolean = false,
        trimStartMs: Long = 0L,
        trimEndMs: Long? = null
    ): Track? = withContext(Dispatchers.IO) {
        val libraryDao = dao(context)
        val existing = libraryDao.getTrackByIdSync(id) ?: return@withContext null
        val tracksDir = TrackStorage.getTracksDir(context)

        val finalCoverName = when {
            removeCover -> {
                TrackStorage.deleteTrackCovers(tracksDir, id)
                null
            }
            newCoverUri != null -> {
                TrackStorage.saveTrackCoverFromUri(context, id, newCoverUri) ?: existing.coverFileName
            }
            else -> existing.coverFileName
        }

        val safeStart = trimStartMs.coerceAtLeast(0L)
        val safeEnd = trimEndMs?.takeIf { it > safeStart }

        libraryDao.updateTrackMetaSync(
            id = id,
            artist = newArtist.trim().ifBlank { "Unknown" },
            title = newTitle.trim().ifBlank { id },
            coverFileName = finalCoverName,
            trimStartMs = safeStart,
            trimEndMs = safeEnd
        )
        libraryDao.getTrackByIdSync(id)?.toModel(tracksDir)
    }

    suspend fun updateTrackAudioEffects(
        context: Context,
        id: String,
        effects: TrackAudioEffects
    ) = withContext(Dispatchers.IO) {
        val clampedSpeed = effects.speed.coerceIn(0.5f, 4.0f)
        val hasCustomSpeed = abs(clampedSpeed - 1f) > 0.01f
        val safePitchLinked = effects.isPitchLinked && hasCustomSpeed
        dao(context).updateTrackAudioEffectsSync(
            id = id,
            speed = if (hasCustomSpeed) clampedSpeed else 1f,
            isPitchLinked = safePitchLinked,
            reverbEnabled = effects.reverbEnabled,
            bassEnabled = effects.bassEnabled
        )
    }

    suspend fun assignTracksToPlaylist(
        context: Context,
        trackIds: Collection<String>,
        playlistId: String?
    ) = withContext(Dispatchers.IO) {
        assignTracksToPlaylistSync(context, trackIds, playlistId)
    }

    suspend fun createPlaylistAndAssignTracks(
        context: Context,
        name: String,
        coverUri: Uri? = null,
        hideAutoCover: Boolean = false,
        trackIds: Collection<String>
    ): Playlist = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val coverFile = coverUri?.let { PlaylistStorage.saveCover(context, id, it) }
        val database = db(context)
        val libraryDao = database.libraryDao()

        val entity = PlaylistEntity(
            id = id,
            name = name.trim(),
            coverFileName = coverFile?.name,
            hideAutoCover = hideAutoCover && coverFile == null,
            createdAt = System.currentTimeMillis(),
            sortOrder = 0
        )

        database.runInTransaction {
            val nextOrder = libraryDao.getMaxPlaylistSortOrderSync() + 1
            libraryDao.insertPlaylistSync(entity.copy(sortOrder = nextOrder))
            trackIds.toList().chunked(500).forEach { chunk ->
                libraryDao.assignTracksToPlaylistSync(chunk, id)
            }
        }
        pruneEmptyPlaylistsAndHealSync(context)
        entity.toModel(PlaylistStorage.coversDir(context))
    }

    suspend fun updatePlaylist(
        context: Context,
        playlistId: String,
        newName: String,
        newCoverUri: Uri? = null,
        removeCover: Boolean = false,
        restoreAutoCover: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val libraryDao = dao(context)
        val existing = libraryDao.getPlaylistByIdSync(playlistId) ?: return@withContext

        val (updatedCoverName, updatedHideAuto) = when {
            removeCover -> {
                PlaylistStorage.deleteCoverFile(context, existing.coverFileName)
                null to true
            }
            restoreAutoCover -> {
                PlaylistStorage.deleteCoverFile(context, existing.coverFileName)
                null to false
            }
            newCoverUri != null -> {
                val saved = PlaylistStorage.saveCover(context, playlistId, newCoverUri)
                if (saved != null) {
                    PlaylistStorage.deleteCoverFile(context, existing.coverFileName)
                    saved.name to false
                } else {
                    existing.coverFileName to existing.hideAutoCover
                }
            }
            else -> existing.coverFileName to existing.hideAutoCover
        }

        libraryDao.updatePlaylistSync(
            id = playlistId,
            name = newName.trim(),
            coverFileName = updatedCoverName,
            hideAutoCover = updatedHideAuto
        )
    }

    suspend fun reorderPlaylists(context: Context, reordered: List<Playlist>) = withContext(Dispatchers.IO) {
        dao(context).updatePlaylistOrdersSync(reordered.map { it.id })
    }

    suspend fun disbandPlaylist(
        context: Context,
        playlistId: String
    ) = withContext(Dispatchers.IO) {
        val database = db(context)
        val libraryDao = database.libraryDao()
        var coverToDelete: String? = null
        database.runInTransaction {
            coverToDelete = libraryDao.getPlaylistByIdSync(playlistId)?.coverFileName
            libraryDao.clearPlaylistFromTracksSync(playlistId)
            libraryDao.deletePlaylistsByIdsSync(listOf(playlistId))
        }
        PlaylistStorage.deleteCoverFile(context, coverToDelete)
        pruneEmptyPlaylistsAndHealSync(context)
    }

    suspend fun deleteTracks(
        context: Context,
        tracksToDelete: List<Track>
    ) = withContext(Dispatchers.IO) {
        if (tracksToDelete.isEmpty()) return@withContext
        val libraryDao = dao(context)
        tracksToDelete.map { it.id }.chunked(500).forEach { chunk ->
            libraryDao.deleteTracksByIdsSync(chunk)
        }
        tracksToDelete.forEach { TrackStorage.deleteTrackFiles(context, it) }
        pruneEmptyPlaylistsAndHealSync(context)
    }

    suspend fun deletePlaylistsWithTracks(
        context: Context,
        playlistIds: Set<String>,
        tracksInPlaylists: List<Track>
    ) = withContext(Dispatchers.IO) {
        if (playlistIds.isEmpty()) return@withContext
        val database = db(context)
        val libraryDao = database.libraryDao()
        val coversToDelete = mutableListOf<String>()

        database.runInTransaction {
            playlistIds.forEach { pId ->
                libraryDao.getPlaylistByIdSync(pId)?.coverFileName?.let { coversToDelete.add(it) }
            }
            tracksInPlaylists.map { it.id }.chunked(500).forEach { chunk ->
                libraryDao.deleteTracksByIdsSync(chunk)
            }
            libraryDao.deletePlaylistsByIdsSync(playlistIds.toList())
        }
        tracksInPlaylists.forEach { TrackStorage.deleteTrackFiles(context, it) }
        coversToDelete.forEach { PlaylistStorage.deleteCoverFile(context, it) }
        pruneEmptyPlaylistsAndHealSync(context)
    }

    // --- Размеры и безопасный кэш ---

    suspend fun calculateLibraryBytes(tracks: List<Track>): Long = withContext(Dispatchers.IO) {
        tracks.sumOf { track ->
            val audioSize = if (track.file.exists()) track.file.length() else 0L
            val coverSize = if (track.coverFile?.exists() == true) track.coverFile.length() else 0L
            audioSize + coverSize
        }
    }

    private fun isProtectedCacheEntry(file: File): Boolean {
        return DownloadQueueManager.state.value.isDownloading &&
                file.name.startsWith("dl_tmp_")
    }

    suspend fun calculateCacheBytes(context: Context): Long = withContext(Dispatchers.IO) {
        val children = context.cacheDir.listFiles() ?: return@withContext 0L
        children.sumOf { child ->
            if (isProtectedCacheEntry(child)) {
                0L
            } else if (child.isDirectory) {
                FileUtils.calculateDirSize(child)
            } else {
                child.length()
            }
        }
    }

    suspend fun clearCache(context: Context): Long = withContext(Dispatchers.IO) {
        context.cacheDir.listFiles()?.forEach { child ->
            if (!isProtectedCacheEntry(child)) {
                child.deleteRecursively()
            }
        }
        calculateCacheBytes(context)
    }
}