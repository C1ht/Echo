package dev.echo.data.local

data class CuePart(val number: Int, val title: String, val artist: String, val start: Long)

object CueSheet {
    private val index = Regex("""(?i)INDEX\s+01\s+(\d{1,5}):([0-5]\d):(\d\d)""")

    fun read(text: String, file: String): List<CuePart> {
        var number = 0
        var title = ""
        var artist = ""
        var albumArtist = ""
        var matched = true
        val parts = mutableListOf<CuePart>()
        for (row in text.trimStart('\uFEFF').lineSequence()) {
            val s = row.trim()
            val value = s.substringAfter(' ', "").trim().trim('"')
            when (s.substringBefore(' ').uppercase()) {
                "FILE" -> {
                    matched =
                        s.substringAfter(' ')
                            .substringBeforeLast(' ')
                            .trim()
                            .trim('"')
                            .substringAfterLast('/')
                            .substringAfterLast('\\')
                            .equals(file, true)
                    number = 0
                }
                "TRACK" -> {
                    number = value.substringBefore(' ').toIntOrNull() ?: 0
                    title = ""
                    artist = albumArtist
                }
                "TITLE" -> if (number > 0) title = value
                "PERFORMER" -> if (number > 0) artist = value else albumArtist = value
                "INDEX" ->
                    if (matched && number > 0) {
                        val match = index.matchEntire(s) ?: continue
                        val (m, sec, frame) = match.destructured
                        if (frame.toLong() >= 75) return emptyList()
                        val time =
                            m.toLong() * 60000 + sec.toLong() * 1000 + frame.toLong() * 1000 / 75
                        if (time <= (parts.lastOrNull()?.start ?: -1L)) return emptyList()
                        parts += CuePart(number, title.ifBlank { "Track $number" }, artist, time)
                    }
            }
        }
        return parts
    }

    fun split(base: Track, text: String): List<Track> {
        val parts = read(text, base.path.substringAfterLast('/'))
        if (parts.size < 2 || parts.last().start >= base.duration) return emptyList()
        return parts.mapIndexed { i, p ->
            val id = base.id + "#cue:" + p.start
            base.copy(
                id = id,
                title = p.title,
                artist = p.artist.ifBlank { base.artist },
                number = p.number,
                duration = (parts.getOrNull(i + 1)?.start ?: base.duration) - p.start,
                cueStart = p.start,
                sidecar = null,
                plays = 0,
                lastPlayed = 0,
                favorite = false,
                podcast = false,
                stamp = base.stamp + "#" + p.start,
            )
        }
    }
}
