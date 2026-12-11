package io.github.maxkunev.fvkli.models

import java.io.File
import kotlin.math.abs

data class TrackAudioEffects(
    val speed: Float = 1f,
    val isPitchLinked: Boolean = false,
    val reverbEnabled: Boolean = false,
    val bassEnabled: Boolean = false
) {
    val isCustomSpeed: Boolean
        get() = abs(speed - 1f) > 0.01f

    val hasActiveEffects: Boolean
        get() = (isPitchLinked && isCustomSpeed) || reverbEnabled || bassEnabled

    val isModified: Boolean
        get() = isCustomSpeed || isPitchLinked || reverbEnabled || bassEnabled

    val effectivePitch: Float
        get() = if (isPitchLinked) speed else 1f
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val file: File,
    val coverFile: File? = null,
    val playlistId: String? = null,
    val sourceUrl: String? = null,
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
    val audioEffects: TrackAudioEffects
        get() = TrackAudioEffects(
            speed = playbackSpeed,
            isPitchLinked = isPitchLinked,
            reverbEnabled = reverbEnabled,
            bassEnabled = bassEnabled
        )
}