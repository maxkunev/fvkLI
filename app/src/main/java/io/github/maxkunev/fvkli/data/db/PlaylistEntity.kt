package io.github.maxkunev.fvkli.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.maxkunev.fvkli.models.Playlist
import java.io.File

@Entity(
    tableName = "playlists",
    indices = [
        Index(value = ["sortOrder"])
    ]
)
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val coverFileName: String? = null,
    val hideAutoCover: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0
) {
    fun toModel(coversDir: File): Playlist = Playlist(
        id = id,
        name = name,
        coverFile = coverFileName?.let { File(coversDir, it) }?.takeIf { it.exists() },
        hideAutoCover = hideAutoCover,
        createdAt = createdAt
    )
}