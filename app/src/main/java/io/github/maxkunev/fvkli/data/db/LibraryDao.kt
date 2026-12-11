package io.github.maxkunev.fvkli.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {

    @Query("SELECT * FROM tracks ORDER BY createdAt DESC")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM playlists ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM tracks ORDER BY createdAt DESC")
    fun getAllTracksSync(): List<TrackEntity>

    @Query("SELECT * FROM playlists ORDER BY sortOrder ASC, createdAt ASC")
    fun getAllPlaylistsSync(): List<PlaylistEntity>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    fun getTrackByIdSync(id: String): TrackEntity?

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    fun getPlaylistByIdSync(id: String): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    fun findPlaylistByNameSync(name: String): PlaylistEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM playlists WHERE id = :id)")
    fun playlistExistsSync(id: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM tracks WHERE normalizedSourceUrl = :normUrl)")
    fun existsByNormalizedUrlSync(normUrl: String): Boolean

    @Query("SELECT normalizedSourceUrl FROM tracks WHERE normalizedSourceUrl IS NOT NULL")
    fun getAllNormalizedUrlsSync(): List<String>

    @Query("SELECT fileHash FROM tracks WHERE fileHash IS NOT NULL")
    fun getAllFileHashesSync(): List<String>

    @Query("SELECT * FROM tracks WHERE fileHash IS NULL")
    fun getTracksWithoutHashSync(): List<TrackEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM playlists")
    fun getMaxPlaylistSortOrderSync(): Int

    @Query("SELECT DISTINCT playlistId FROM tracks WHERE playlistId IS NOT NULL")
    fun getNonEmptyPlaylistIdsSync(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertTrackSync(track: TrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertTracksSync(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertPlaylistSync(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertPlaylistsSync(playlists: List<PlaylistEntity>)

    @Query(
        """
        UPDATE tracks
        SET artist = :artist,
            title = :title,
            coverFileName = :coverFileName,
            trimStartMs = :trimStartMs,
            trimEndMs = :trimEndMs
        WHERE id = :id
        """
    )
    fun updateTrackMetaSync(
        id: String,
        artist: String,
        title: String,
        coverFileName: String?,
        trimStartMs: Long,
        trimEndMs: Long?
    )

    @Query(
        """
        UPDATE tracks
        SET playbackSpeed = :speed,
            isPitchLinked = :isPitchLinked,
            reverbEnabled = :reverbEnabled,
            bassEnabled = :bassEnabled
        WHERE id = :id
        """
    )
    fun updateTrackAudioEffectsSync(
        id: String,
        speed: Float,
        isPitchLinked: Boolean,
        reverbEnabled: Boolean,
        bassEnabled: Boolean
    )

    @Query("UPDATE tracks SET gainDb = :gainDb WHERE id = :id")
    fun updateTrackGainDbSync(id: String, gainDb: Float)

    @Query("UPDATE tracks SET fileHash = :fileHash WHERE id = :id")
    fun updateTrackFileHashSync(id: String, fileHash: String)

    @Query("UPDATE tracks SET playlistId = :playlistId WHERE id IN (:trackIds)")
    fun assignTracksToPlaylistSync(trackIds: List<String>, playlistId: String?)

    @Query("UPDATE tracks SET playlistId = NULL WHERE playlistId = :playlistId")
    fun clearPlaylistFromTracksSync(playlistId: String)

    @Query("UPDATE tracks SET playlistId = NULL WHERE playlistId IS NOT NULL AND playlistId NOT IN (SELECT id FROM playlists)")
    fun healOrphanTracksSync()

    @Query(
        """
        UPDATE playlists
        SET name = :name,
            coverFileName = :coverFileName,
            hideAutoCover = :hideAutoCover
        WHERE id = :id
        """
    )
    fun updatePlaylistSync(
        id: String,
        name: String,
        coverFileName: String?,
        hideAutoCover: Boolean
    )

    @Query("UPDATE playlists SET sortOrder = :sortOrder WHERE id = :id")
    fun updatePlaylistSortOrderSync(id: String, sortOrder: Int)

    @Query("DELETE FROM tracks WHERE id IN (:trackIds)")
    fun deleteTracksByIdsSync(trackIds: List<String>)

    @Query("DELETE FROM playlists WHERE id IN (:playlistIds)")
    fun deletePlaylistsByIdsSync(playlistIds: List<String>)

    @Transaction
    fun updatePlaylistOrdersSync(orderedIds: List<String>) {
        orderedIds.forEachIndexed { idx, id ->
            updatePlaylistSortOrderSync(id, idx)
        }
    }
}