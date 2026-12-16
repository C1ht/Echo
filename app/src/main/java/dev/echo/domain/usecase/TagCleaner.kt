package dev.echo.domain.usecase

/**
 * Tidy titles and artists of videos saved with YTDLnis or similar tools. Only bracketed groups made
 * entirely of video words are removed, so "(feat. X)", "(Remix)" or "(Live)" stay.
 */
object TagCleaner {
    data class Result(val title: String, val artist: String)

    private val words =
        setOf(
            "official", "music", "video", "audio", "lyric", "lyrics", "hd", "hq", "4k", "8k",
            "1080p", "720p", "60fps", "remaster", "remastered", "visualizer", "visualiser", "mv",
            "clip", "videoclip", "full", "version", "new", "with", "and", "&",
        )
    private val markers =
        setOf(
            "official", "video", "audio", "lyric", "lyrics", "hd", "hq", "4k", "8k", "1080p",
            "720p", "60fps", "visualizer", "visualiser", "mv", "videoclip",
        )
    private val options = setOf(RegexOption.IGNORE_CASE)
    private val bracket = Regex("""\s*[(\[{]([^()\[\]{}]*)[)\]}]""")
    private val pipe = Regex("""\s*\|\s*official\b.*$""", options)
    private const val VIDEO = """(\s+(music|lyrics?|audio|video|hd|4k|visuali[sz]er|mv|clip))"""
    // "Song - Official" or "Song Official Video", but not "Make It Official".
    private val official = Regex("""(\s*[-–—:|]\s*official$VIDEO*|\s+official$VIDEO+)$""", options)
    private val dashed = Regex("""\s+[-–—]\s+(lyrics?|lyric video|music video|audio)$""", options)
    private val separator = Regex("""\s+[-–—]\s+""")
    private val quoted = Regex("""^["“'‘](.+)["”'’]$""")
    private val channel =
        listOf(
            Regex("""\s*-\s*topic$""", options),
            Regex("""\s*vevo$""", options),
            Regex("""\s*official$""", options),
        )

    private fun junk(content: String): Boolean {
        val tokens = content.lowercase().split(Regex("""[\s/\-–—,.:|+]+""")).filter {
            it.isNotEmpty()
        }
        return tokens.isNotEmpty() && tokens.all { it in words } && tokens.any { it in markers }
    }

    private fun String.tidy() =
        replace(Regex("""\s{2,}"""), " ").trim().trimEnd('-', '–', '—', '|', ':', ' ').trim()

    fun title(raw: String): String {
        var s = raw
        do {
            val before = s
            s = bracket.replace(s) { if (junk(it.groupValues[1])) "" else it.value }
            s = pipe.replace(s, "")
            s = dashed.replace(s, "")
            s = official.replace(s, "")
            s = s.tidy()
        } while (s != before)
        return s.ifBlank { raw.trim() }
    }

    fun artist(raw: String): String {
        var s = raw.trim()
        channel.forEach { s = it.replace(s, "") }
        return s.tidy().ifBlank { raw.trim() }
    }

    private fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Clean [title] and [artist]. "Artist - Title" is split when the artist is empty, matches the
     * [uploader] channel, ends in " - Topic", or is the same name as the part before the dash.
     */
    fun clean(title: String, artist: String, uploader: String? = null): Result {
        val name = title(title)
        val current = artist.trim()
        val parts = separator.split(name, 2)
        val split =
            parts.size == 2 &&
                parts.all { it.isNotBlank() } &&
                (current.isEmpty() ||
                    (uploader != null && current.equals(uploader.trim(), true)) ||
                    current.endsWith(" - Topic", true) ||
                    squash(artist(current)) == squash(parts[0]))
        if (!split) return Result(name, if (current.isEmpty()) "" else artist(current))
        val song = quoted.matchEntire(parts[1].trim())?.groupValues?.get(1) ?: parts[1]
        return Result(title(song), artist(parts[0]))
    }
}
