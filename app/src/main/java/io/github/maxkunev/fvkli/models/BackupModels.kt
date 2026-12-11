package io.github.maxkunev.fvkli.models

data class BackupTrackItem(
    val url: String,
    val artist: String,
    val title: String
)

data class ExportPreviewPlaylist(
    val playlist: Playlist,
    val exportableTracks: List<Track>,
    val localSkippedCount: Int
)

data class ExportPreview(
    val playlists: List<ExportPreviewPlaylist>,
    val standaloneExportable: List<Track>,
    val standaloneLocalSkipped: Int
) {
    val totalExportable: Int
        get() = playlists.sumOf { it.exportableTracks.size } + standaloneExportable.size

    val totalLocalSkipped: Int
        get() = playlists.sumOf { it.localSkippedCount } + standaloneLocalSkipped
}

data class ImportPreviewPlaylist(
    val name: String,
    val totalCount: Int,
    val duplicateCount: Int,
    val newTracks: List<BackupTrackItem>,
    val mergesIntoExisting: Boolean
)

data class ImportPreview(
    val playlists: List<ImportPreviewPlaylist>,
    val standaloneTotal: Int,
    val standaloneDuplicates: Int,
    val standaloneNewTracks: List<BackupTrackItem>,
    val invalidEntriesSkipped: Int
) {
    val totalNewTracks: Int
        get() = playlists.sumOf { it.newTracks.size } + standaloneNewTracks.size

    val totalDuplicates: Int
        get() = playlists.sumOf { it.duplicateCount } + standaloneDuplicates
}

data class ImportTrackRequest(
    val url: String,
    val artist: String,
    val title: String,
    val playlistName: String?
)