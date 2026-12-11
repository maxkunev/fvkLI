package io.github.maxkunev.fvkli.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

object FileUtils {

    const val MAX_COVER_SIDE_PX = 1080
    private const val COVER_JPEG_QUALITY = 90

    fun calculateDirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.listFiles()?.forEach { file ->
            total += if (file.isDirectory) calculateDirSize(file) else file.length()
        }
        return total
    }

    fun clearDir(dir: File?) {
        if (dir == null || !dir.exists()) return
        dir.listFiles()?.forEach { child ->
            child.deleteRecursively()
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 0.1 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }

    fun atomicWriteText(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }

    fun getDisplayFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Unknown Track.m4a"
    }

    fun copyUriToFile(context: Context, uri: Uri, dest: File): File {
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Cannot open file")
        return dest
    }

    fun saveCoverFromUri(
        context: Context,
        targetDir: File,
        fileName: String,
        uri: Uri,
        maxSidePx: Int = MAX_COVER_SIDE_PX
    ): File? {
        return runCatching {
            targetDir.mkdirs()
            val dest = File(targetDir, fileName)
            val bitmap = decodeSampledBitmapFromUri(context, uri, maxSidePx) ?: return null
            writeDownscaledJpeg(bitmap, dest, maxSidePx)
        }.getOrNull()
    }

    fun saveResizedCoverFromFile(
        source: File,
        dest: File,
        maxSidePx: Int = MAX_COVER_SIDE_PX
    ): File? {
        if (!source.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
            }
            val bitmap = BitmapFactory.decodeFile(source.absolutePath, opts) ?: return null
            writeDownscaledJpeg(bitmap, dest, maxSidePx)
        }.getOrNull()
    }

    fun saveResizedCoverFromBytes(
        bytes: ByteArray,
        dest: File,
        maxSidePx: Int = MAX_COVER_SIDE_PX
    ): File? {
        if (bytes.isEmpty()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
            }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            writeDownscaledJpeg(bitmap, dest, maxSidePx)
        }.getOrNull()
    }

    private fun decodeSampledBitmapFromUri(
        context: Context,
        uri: Uri,
        maxSidePx: Int
    ): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val srcW = info.size.width.coerceAtLeast(1)
                val srcH = info.size.height.coerceAtLeast(1)
                val longest = maxOf(srcW, srcH)
                if (longest > maxSidePx) {
                    val scale = maxSidePx.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (srcW * scale).roundToInt().coerceAtLeast(1),
                        (srcH * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
            }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }
    }

    private fun computeSampleSize(srcW: Int, srcH: Int, maxSidePx: Int): Int {
        var sample = 1
        while (maxOf(srcW / (sample * 2), srcH / (sample * 2)) >= maxSidePx) {
            sample *= 2
        }
        return sample
    }

    private fun writeDownscaledJpeg(source: Bitmap, dest: File, maxSidePx: Int): File {
        var scaled: Bitmap? = null
        return try {
            val longest = maxOf(source.width, source.height)
            val outputBitmap = if (longest > maxSidePx) {
                val ratio = maxSidePx.toFloat() / longest.toFloat()
                val targetW = (source.width * ratio).roundToInt().coerceAtLeast(1)
                val targetH = (source.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(source, targetW, targetH, true).also { scaled = it }
            } else {
                source
            }

            dest.parentFile?.mkdirs()
            val tmp = File(dest.parentFile, "${dest.name}.tmp")
            tmp.outputStream().use { out ->
                outputBitmap.compress(Bitmap.CompressFormat.JPEG, COVER_JPEG_QUALITY, out)
                out.flush()
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            dest
        } finally {
            if (scaled != null && scaled !== source) {
                scaled?.recycle()
            }
            source.recycle()
        }
    }

    fun sanitizeFileName(raw: String, fallback: String): String {
        return raw
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { fallback }
    }
}