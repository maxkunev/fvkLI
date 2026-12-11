package io.github.maxkunev.fvkli.core.util

data class ParsedTrackMeta(
    val artist: String,
    val title: String
)

object TrackMetadataParser {

    const val UNKNOWN_ARTIST = "Unknown"

    private val HASHTAG_START_REGEX = Regex("""(?<![\p{L}\p{N}#])#+[\p{N}]*[\p{L}_]""")
    private val DASH_SEPARATOR_REGEX = Regex("""\s+[-–—]\s+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val TOPIC_SUFFIX_REGEX = Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE)

    fun parseDownloaded(
        rawTitle: String?,
        fallbackArtist: String?
    ): ParsedTrackMeta {
        return parseTitleWithFallback(
            rawTitle = rawTitle,
            fallbackArtist = cleanChannelName(fallbackArtist)
        )
    }


    fun parseLocal(
        id3Artist: String?,
        id3Title: String?,
        fileNameWithoutExt: String?
    ): ParsedTrackMeta {
        val cleanId3Artist = id3Artist?.trim().orEmpty()
        val cleanId3Title = id3Title?.trim().orEmpty()

        if (cleanId3Artist.isNotEmpty() && cleanId3Title.isNotEmpty()) {
            return ParsedTrackMeta(artist = cleanId3Artist, title = cleanId3Title)
        }

        val sourceText = cleanId3Title.ifEmpty { fileNameWithoutExt.orEmpty() }
        return parseTitleWithFallback(
            rawTitle = sourceText,
            fallbackArtist = cleanId3Artist.ifEmpty { null }
        )
    }

    fun stripHashtags(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""

        val firstHashtag = HASHTAG_START_REGEX.find(trimmed)
        if (firstHashtag == null) {
            return normalizeSpaces(trimmed)
        }

        val beforeHashtags = normalizeSpaces(trimmed.substring(0, firstHashtag.range.first))
        if (beforeHashtags.isNotEmpty()) {
            return beforeHashtags
        }

        // Строка начиналась с хэштегов — убираем символы '#' и оставляем слова через пробел
        return normalizeSpaces(trimmed.replace("#", " "))
    }

    private fun parseTitleWithFallback(
        rawTitle: String?,
        fallbackArtist: String?
    ): ParsedTrackMeta {
        val cleaned = stripHashtags(rawTitle.orEmpty())
        if (cleaned.isEmpty()) {
            return ParsedTrackMeta(
                artist = fallbackArtist?.takeIf { it.isNotBlank() } ?: UNKNOWN_ARTIST,
                title = "Untitled"
            )
        }

        val dashMatch = DASH_SEPARATOR_REGEX.find(cleaned)
        if (dashMatch != null) {
            val left = cleaned.substring(0, dashMatch.range.first).trim()
            val right = cleaned.substring(dashMatch.range.last + 1).trim()
            if (left.isNotEmpty() && right.isNotEmpty()) {
                return ParsedTrackMeta(artist = left, title = right)
            }
        }

        return ParsedTrackMeta(
            artist = fallbackArtist?.takeIf { it.isNotBlank() } ?: UNKNOWN_ARTIST,
            title = cleaned
        )
    }

    private fun cleanChannelName(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val cleaned = TOPIC_SUFFIX_REGEX.replace(trimmed, "").trim()
        return cleaned.ifEmpty { trimmed }
    }

    private fun normalizeSpaces(text: String): String =
        MULTI_SPACE_REGEX.replace(text.trim(), " ")
}