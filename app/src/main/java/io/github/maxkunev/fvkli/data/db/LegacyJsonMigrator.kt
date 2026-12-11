package io.github.maxkunev.fvkli.data.db

import android.content.Context
import android.util.Log
import io.github.maxkunev.fvkli.core.util.UrlUtils
import io.github.maxkunev.fvkli.data.TrackStorage
import io.github.maxkunev.fvkli.data.UserPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

object LegacyJsonMigrator {

    private const val TAG = "LegacyJsonMigrator"
    private val migrationLock = Any()

    @Volatile
    private var migratedInProcess = false

    fun migrateIfNeededSync(context: Context) {
        if (migratedInProcess) return
        val appContext = context.applicationContext
        val prefs = UserPreferences(appContext)
        if (prefs.isRoomMigrated) {
            migratedInProcess = true
            return
        }

        synchronized(migrationLock) {
            if (migratedInProcess || prefs.isRoomMigrated) {
                migratedInProcess = true
                return
            }

            val playlistsFile = File(appContext.filesDir, "playlists.json")
            val playlistCoversDir = File(appContext.filesDir, "playlist_covers")
            val tracksDir = TrackStorage.getTracksDir(appContext)

            val playlists = readLegacyPlaylists(playlistsFile, playlistCoversDir)
            val (tracks, legacyTrackJsonFiles) = readLegacyTracks(tracksDir)

            val db = FvkDatabase.getInstance(appContext)
            val dao = db.libraryDao()

            runCatching {
                db.runInTransaction {
                    if (playlists.isNotEmpty()) {
                        dao.insertPlaylistsSync(playlists)
                    }
                    if (tracks.isNotEmpty()) {
                        dao.insertTracksSync(tracks)
                    }
                    dao.healOrphanTracksSync()
                }
                prefs.isRoomMigrated = true
                migratedInProcess = true

                // Удаляем только старые .json после успешного переноса в SQLite
                if (playlistsFile.exists()) playlistsFile.delete()
                legacyTrackJsonFiles.forEach { it.delete() }
            }.onFailure { err ->
                Log.e(TAG, "Failed to migrate legacy JSON to Room", err)
            }
        }
    }

    private fun readLegacyPlaylists(
        playlistsFile: File,
        coversDir: File
    ): List<PlaylistEntity> {
        if (!playlistsFile.exists()) return emptyList()
        return runCatching {
            val content = playlistsFile.readText()
            if (content.isBlank()) return emptyList()
            val array = JSONArray(content)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val coverName = obj.optString("coverFileName")
                        .takeIf { it.isNotBlank() && File(coversDir, it).exists() }
                    val hideAutoCover = obj.optBoolean("hideAutoCover", false)
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    add(
                        PlaylistEntity(
                            id = id,
                            name = name,
                            coverFileName = coverName,
                            hideAutoCover = hideAutoCover,
                            createdAt = createdAt,
                            sortOrder = size
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun readLegacyTracks(tracksDir: File): Pair<List<TrackEntity>, List<File>> {
        val allFiles = tracksDir.listFiles() ?: return emptyList<TrackEntity>() to emptyList()
        val coverByBaseName = HashMap<String, String>()
        val jsonFiles = ArrayList<File>()

        for (file in allFiles) {
            if (!file.isFile) continue
            val ext = file.extension.lowercase()
            if (ext in TrackStorage.imageExtensions) {
                coverByBaseName.putIfAbsent(file.nameWithoutExtension, file.name)
            } else if (ext == "json") {
                jsonFiles.add(file)
            }
        }

        val tracks = buildList {
            for (file in allFiles) {
                if (!file.isFile || file.extension.lowercase() !in TrackStorage.audioExtensions) continue
                val id = file.nameWithoutExtension
                val metaFile = File(tracksDir, "$id.json")

                var title = id
                var artist = "Unknown"
                var playlistId: String? = null
                var sourceUrl: String? = null
                var coverFileName: String? = null
                var createdAt = 0L
                var fileHash: String? = null
                var playbackSpeed = 1f
                var isPitchLinked = false
                var reverbEnabled = false
                var bassEnabled = false
                var trimStartMs = 0L
                var trimEndMs: Long? = null
                var gainDb: Float? = null

                if (metaFile.exists()) {
                    runCatching {
                        val json = JSONObject(metaFile.readText())
                        title = json.optString("title", id).ifBlank { id }
                        artist = json.optString("artist", "Unknown").ifBlank { "Unknown" }
                        playlistId = json.optNullableString("playlistId")
                        sourceUrl = json.optNullableString("sourceUrl")
                        coverFileName = json.optNullableString("coverFileName")
                        createdAt = json.optLong("createdAt", 0L)
                        fileHash = json.optNullableString("fileHash")
                        playbackSpeed = json.optDouble("playbackSpeed", 1.0)
                            .toFloat()
                            .coerceIn(0.5f, 4.0f)
                        isPitchLinked = json.optBoolean("isPitchLinked", false) &&
                                abs(playbackSpeed - 1f) > 0.01f
                        reverbEnabled = json.optBoolean("reverbEnabled", false)
                        bassEnabled = json.optBoolean("bassEnabled", false)
                        trimStartMs = json.optLong("trimStartMs", 0L).coerceAtLeast(0L)
                        trimEndMs = if (json.has("trimEndMs") && !json.isNull("trimEndMs")) {
                            json.optLong("trimEndMs", 0L).takeIf { it > trimStartMs }
                        } else {
                            null
                        }
                        gainDb = if (json.has("gainDb") && !json.isNull("gainDb")) {
                            json.optDouble("gainDb").toFloat()
                                .takeIf { it.isFinite() }
                                ?.coerceIn(-12f, 12f)
                        } else {
                            null
                        }
                    }
                }

                if (createdAt <= 0L) {
                    createdAt = id.substringBefore('_').toLongOrNull() ?: file.lastModified()
                }

                val resolvedCover = coverFileName?.takeIf { File(tracksDir, it).exists() }
                    ?: coverByBaseName[id]

                add(
                    TrackEntity(
                        id = id,
                        title = title,
                        artist = artist,
                        audioFileName = file.name,
                        coverFileName = resolvedCover,
                        playlistId = playlistId,
                        sourceUrl = sourceUrl,
                        normalizedSourceUrl = UrlUtils.normalizeSourceUrl(sourceUrl),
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
                )
            }
        }

        return tracks to jsonFiles
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }
}