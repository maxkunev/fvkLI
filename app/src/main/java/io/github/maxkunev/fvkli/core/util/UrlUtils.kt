package io.github.maxkunev.fvkli.core.util

import android.net.Uri
import java.util.Locale

object UrlUtils {

    private val urlRegex = Regex("""https?://[^\s"'<>]+""")

    private val trackingParams = setOf(
        "si", "feature", "pp", "t", "fbclid", "igshid",
        "is_from_webapp", "sender_device", "_r", "_t", "share_id", "list", "index"
    )

    fun extractUrlFromText(text: String): String {
        return urlRegex.find(text)?.value ?: text.trim()
    }

    fun isValidHttpUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        return trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
    }

    fun isLikelyPlaylistUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val path = uri.path?.lowercase(Locale.ROOT).orEmpty()

        if ((host.contains("youtube.com") || host.contains("youtu.be")) &&
            !uri.getQueryParameter("list").isNullOrBlank()
        ) {
            return true
        }
        return path.contains("/playlist") || path.contains("/sets/") || path.contains("/album/")
    }

    fun queueDedupeKey(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return null

        if (isLikelyPlaylistUrl(trimmed)) {
            val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
            val listParam = uri?.getQueryParameter("list")?.takeIf { it.isNotBlank() }
            if (listParam != null) return "pl:$listParam"
            return "pl:${trimmed.lowercase(Locale.ROOT)}"
        }
        return normalizeSourceUrl(trimmed)
    }

    fun normalizeSourceUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return null

        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed.lowercase()
        val rawHost = uri.host
            ?.lowercase(Locale.ROOT)
            ?.removePrefix("www.")
            ?.removePrefix("m.")
            ?.removePrefix("mobile.")
            ?: return trimmed.lowercase()

        // YouTube / YouTube Music / Shorts
        if (rawHost == "youtu.be") {
            val id = uri.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
            if (id != null) return "yt:$id"
        } else if (rawHost == "youtube.com" || rawHost == "music.youtube.com") {
            val vParam = uri.getQueryParameter("v")?.takeIf { it.isNotBlank() }
            if (vParam != null) return "yt:$vParam"

            val segments = uri.pathSegments
            if (segments.size >= 2 && segments[0] in setOf("shorts", "embed", "live", "v")) {
                val id = segments[1].takeIf { it.isNotBlank() }
                if (id != null) return "yt:$id"
            }
        }

        // TikTok
        if (rawHost.endsWith("tiktok.com")) {
            val segments = uri.pathSegments
            val mediaIdx = segments.indexOfFirst { it == "video" || it == "photo" }
            if (mediaIdx >= 0 && mediaIdx + 1 < segments.size) {
                val id = segments[mediaIdx + 1].takeIf { it.isNotBlank() }
                if (id != null) return "tt:$id"
            }
            val cleanPath = uri.path?.trimEnd('/').orEmpty()
            return "tt:$rawHost$cleanPath"
        }

        val cleanPath = uri.path?.trimEnd('/').orEmpty()
        val keptParams = runCatching {
            uri.queryParameterNames
                .filterNot { key ->
                    val lower = key.lowercase(Locale.ROOT)
                    lower in trackingParams || lower.startsWith("utm_")
                }
                .sorted()
                .mapNotNull { key ->
                    val value = uri.getQueryParameter(key) ?: return@mapNotNull null
                    "$key=$value"
                }
                .joinToString("&")
        }.getOrDefault("")

        return if (keptParams.isNotEmpty()) {
            "$rawHost$cleanPath?$keptParams"
        } else {
            "$rawHost$cleanPath"
        }
    }
}