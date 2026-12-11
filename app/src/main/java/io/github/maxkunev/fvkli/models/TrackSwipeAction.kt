package io.github.maxkunev.fvkli.models

enum class TrackSwipeAction(
    val label: String,
    val description: String
) {
    NONE("Off", "Swipe gesture disabled"),
    QUEUE("Add to queue", "Play track next in queue"),
    DELETE("Delete", "Delete track from device"),
    SHARE("Share", "Send audio file"),
    PLAYLIST("Add / Remove playlist", "Add to playlist, or remove if inside one"),
    EDIT("Edit", "Edit title, artist, and cover")
}