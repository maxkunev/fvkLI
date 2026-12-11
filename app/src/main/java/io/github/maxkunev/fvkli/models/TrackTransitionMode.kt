package io.github.maxkunev.fvkli.models

enum class TrackTransitionMode(
    val label: String,
    val description: String,
    val durationMs: Long
) {
    OFF(
        label = "Off",
        description = "Standard switch without fade",
        durationMs = 0L
    ),
    SOFT_FADE(
        label = "Soft fade",
        description = "Gentle 1s fade out and fade in between tracks",
        durationMs = 1_000L
    ),
    CROSSFADE_3S(
        label = "Crossfade 3s",
        description = "Blend the last 3 seconds into the next track",
        durationMs = 3_000L
    ),
    CROSSFADE_6S(
        label = "Crossfade 6s",
        description = "Longer 6-second smooth mix between tracks",
        durationMs = 6_000L
    )
}