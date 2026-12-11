package io.github.maxkunev.fvkli.core.util

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

object FileHashUtils {

    private const val BUFFER_SIZE = 16 * 1024

    fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        var read: Int
        while (input.read(buffer).also { read = it } != -1) {
            digest.update(buffer, 0, read)
        }
        return digest.digest().toHex()
    }

    fun sha256(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            file.inputStream().use { sha256(it) }
        }.getOrNull()
    }

    fun copyWithSha256(input: InputStream, output: OutputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        var read: Int
        while (input.read(buffer).also { read = it } != -1) {
            digest.update(buffer, 0, read)
            output.write(buffer, 0, read)
        }
        output.flush()
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (byte in this@toHex) {
            val v = byte.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }
}