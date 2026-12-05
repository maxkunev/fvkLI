package com.example.fvkli.models

import java.io.File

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
    val trimStartMs: Long = 0L,
    val trimEndMs: Long? = null
)