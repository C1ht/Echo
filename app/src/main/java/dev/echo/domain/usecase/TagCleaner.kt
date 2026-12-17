package dev.echo.domain.usecase

import dev.echo.data.local.Track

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

    /** "Left - Right" split at the first spaced dash, or null. "Jay-Z" never splits. */
    private fun halves(name: String): List<String>? =
        separator.split(name, 2).takeIf { it.size == 2 && it.all(String::isNotBlank) }

    // "01 - Intro", "CD 2 - Song": a number on the left is not an artist.
    private val numbered = Regex("""^((track|cd|disc|disk|part|vol\.?|volume)\s*)?\d+$""", options)
    // "Song - Live at Wembley", "Song - 2011 Remaster": the right side describes a version.
    private val versioned =
        Regex(
            """\b(remaster(ed)?|live|remix|mix|edit|version|acoustic|demo|mono|stereo|""" +
                """instrumental|bonus|extended|radio)\b""",
            options,
        )

    private fun guess(name: String, expected: String?): String? {
        val (left, right) = halves(title(name)) ?: return null
        if (left.length > 60 || numbered.matches(left.trim())) return null
        if (versioned.containsMatchIn(bracket.replace(right, ""))) return null
        if (expected != null && squash(title(right)) != squash(title(expected))) return null
        return artist(left).takeIf { it.isNotBlank() }
    }

    /**
     * A display-only artist for a track without an artist tag: the left side of an "Artist -
     * Title" title (spaced hyphen, en or em dash), or of the file name when its right side is the
     * title. Null when neither looks like that; numbered and version suffixes don't count.
     */
    fun guessArtist(title: String, fileName: String): String? =
        guess(title, null) ?: if (fileName != title) guess(fileName, title) else null

    /**
     * Clean [title] and [artist]. "Artist - Title" is split when the artist is empty, matches the
     * [uploader] channel, ends in " - Topic", or is the same name as the part before the dash.
     */
    fun clean(title: String, artist: String, uploader: String? = null): Result {
        val name = title(title)
        val current = artist.trim()
        val parts = halves(name) ?: emptyList()
        val split =
            parts.size == 2 &&
                (current.isEmpty() ||
                    (uploader != null && current.equals(uploader.trim(), true)) ||
                    current.endsWith(" - Topic", true) ||
                    squash(artist(current)) == squash(parts[0]))
        if (!split) return Result(name, if (current.isEmpty()) "" else artist(current))
        val song = quoted.matchEntire(parts[1].trim())?.groupValues?.get(1) ?: parts[1]
        return Result(title(song), artist(parts[0]))
    }
}

/** The artist the library shows for a track without an artist tag. */
const val UNKNOWN_ARTIST = "Unknown artist"

private const val TOPIC = " - Topic"

/**
 * [t] with an artist guessed from an "Artist - Title" title or file name when it has none, and
 * without a " - Topic" suffix on the artist or album artist. For display and grouping only: the
 * database keeps the scanned tags and nothing is written.
 */
fun withGuessedArtist(t: Track): Track {
    val artist = shownArtist(t.artist, t.title, t.path)
    val albumArtist = withoutTopic(t.albumArtist)
    return if (artist == t.artist && albumArtist == t.albumArtist) t
    else t.copy(artist = artist, albumArtist = albumArtist)
}

private fun withoutTopic(name: String) =
    if (name.endsWith(TOPIC, true) && name.length > TOPIC.length) name.dropLast(TOPIC.length).trim()
    else name

/**
 * [artist], or for "Unknown artist" a guess from [title] or the file name in [path]. YouTube's
 * auto-generated "Name - Topic" channels show as "Name".
 */
fun shownArtist(artist: String, title: String, path: String): String {
    if (artist != UNKNOWN_ARTIST) return withoutTopic(artist)
    val name = path.substringAfterLast('/').substringBeforeLast('.')
    return TagCleaner.guessArtist(title, name) ?: artist
}
