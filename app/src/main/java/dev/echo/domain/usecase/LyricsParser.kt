package dev.echo.domain.usecase

data class Word(val time: Long, val text: String)

data class Line(val time: Long?, val text: String, val words: List<Word>)

object LyricsParser {
    private val stamp = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val word = Regex("""<(\d+):(\d{1,2})(?:[.:](\d{1,3}))?>""")
    private val meta =
        Regex("""^\[(ar|ti|al|by|offset|re|ve|length):.*]$""", RegexOption.IGNORE_CASE)

    private fun millis(match: MatchResult): Long {
        val (_, minutes, seconds, fraction) = match.groupValues
        return (minutes.toLongOrNull() ?: 0) * 60000 +
            seconds.toLong() * 1000 +
            fraction.padEnd(3, '0').toLong()
    }

    fun parse(source: String): List<Line> {
        val offset =
            Regex("""(?i)\[offset:([+-]?\d+)]""").find(source)?.groupValues?.get(1)?.toLongOrNull()
                ?: 0
        val lines =
            source
                .trimStart('\uFEFF')
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() && !meta.matches(it) }
                .flatMap { raw ->
                    val starts = stamp.findAll(raw).map { millis(it) - offset }.toList()
                    val body = stamp.replace(raw, "").trim()
                    val tags = word.findAll(body).toList()
                    val text = word.replace(body, "").trim()
                    if (starts.isEmpty()) listOf(Line(null, raw, emptyList()))
                    else
                        starts.map { start ->
                            val words =
                                tags.mapIndexed { i, m ->
                                    Word(
                                        millis(m) - offset + start - starts.first(),
                                        body.substring(
                                            m.range.last + 1,
                                            tags.getOrNull(i + 1)?.range?.first ?: body.length,
                                        ),
                                    )
                                }
                            val prefix =
                                tags.firstOrNull()?.let { body.take(it.range.first) }.orEmpty()
                            Line(
                                start,
                                text,
                                if (prefix.isEmpty()) words else listOf(Word(start, prefix)) + words,
                            )
                        }
                }
                .toList()
        return if (lines.none { it.time != null }) lines
        else lines.filter { it.time != null }.sortedBy { it.time }
    }
}
