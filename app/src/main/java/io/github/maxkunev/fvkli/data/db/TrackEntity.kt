package io.github.maxkunev.fvkli.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.maxkunev.fvkli.models.Track
import java.io.File

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["normalizedSourceUrl"]),
        Index(value = ["fileHash"]),
        Index(value = ["createdAt"])
    ]
)
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val audioFileName: String,
    val coverFileName: String? = null,
    val playlistId: String? = null,
    val sourceUrl: String? = null,
    val normalizedSourceUrl: String? = null,
    val fileHash: String? = null,
    val createdAt: Long = 0L,
    val playbackSpeed: Float = 1f,
    val isPitchLinked: Boolean = false,
    val reverbEnabled: Boolean = false,
    val bassEnabled: Boolean = false,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long? = null,
    val gainDb: Float? = null
) {
    fun toModel(tracksDir: File): Track = Track(
        id = id,
        title = title,
        artist = artist,
        file = File(tracksDir, audioFileName),
        coverFile = coverFileName?.let { File(tracksDir, it) }?.takeIf { it.exists() },
        playlistId = playlistId,
        sourceUrl = sourceUrl,
        fileHash = fileHash,
        createdAt = createdAt,
        playbackSpeed = playbackSpeed,
        isPitchLinked = isPitchLinked,
        reverbEnabled = reverbEnabled,
        bassEnabled = bassEnabled,
        trimStartMs = trimStartMs,
        trimEndMs = trimEndMs,
        gainDb = gainDb
    )
}