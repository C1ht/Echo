package dev.echo.domain.usecase

data class Word(val time: Long, val text: String)

data class Line(
    val time: Long?,
    val text: String,
    val words: List<Word>,
    val translation: String? = null,
    val gap: Boolean = false,
)

/** Group bilingual rows for display only. Preserve the editable text. */
fun focusLines(raw: List<Line>): List<Line> {
    if (raw.firstOrNull()?.time == null) return raw
    return buildList {
        var lastEnd = 0L
        for ((time, group) in raw.groupBy { it.time!! }) {
            val lines = group.filter { it.text.isNotBlank() }
            if (lines.isEmpty()) {
                if (isNotEmpty()) lastEnd = time
                continue
            }
            if ((isEmpty() && time > 0) || time - lastEnd >= 3000)
                add(Line(lastEnd.coerceAtLeast(0), "", emptyList(), gap = true))
            val first = lines.first()
            add(
                first.copy(
                    translation = lines.drop(1).joinToString("\n") { it.text }.ifBlank { null }
                )
            )
            lastEnd = maxOf(time + 5000, (first.words.lastOrNull()?.time ?: time) + 1500)
        }
    }
}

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

/** Pure helpers for writing and timing LRC text. */
object Lrc {
    private val tag = Regex("""([\[<])(\d+):(\d{1,2})(?:([.:])(\d{1,3}))?([\]>])""")

    /** Formats a timestamp body such as `01:02.34`, with 2 or 3 fraction digits. */
    fun stamp(ms: Long, digits: Int = 2): String {
        val n = ms.coerceAtLeast(0)
        val fraction =
            if (digits == 3) String.format(java.util.Locale.ROOT, ".%03d", n % 1000)
            else String.format(java.util.Locale.ROOT, ".%02d", n % 1000 / 10)
        return String.format(java.util.Locale.ROOT, "%02d:%02d", n / 60000, n / 1000 % 60) +
            fraction
    }

    /**
     * Moves every line and word timestamp by [delta] ms, clamping at zero. Metadata tags and
     * untimed lines stay as they were; millisecond stamps keep three digits.
     */
    fun shift(source: String, delta: Long): String =
        if (delta == 0L) source
        else
            tag.replace(source) { m ->
                val g = m.groupValues
                if ((g[1] == "[") != (g[6] == "]")) return@replace m.value
                val ms =
                    (g[2].toLongOrNull() ?: 0) * 60000 +
                        g[3].toLong() * 1000 +
                        g[5].padEnd(3, '0').toLong()
                g[1] + stamp(ms + delta, if (g[5].length == 3) 3 else 2) + g[6]
            }

    /** Builds LRC text; lines without a time are written without a tag. */
    fun build(lines: List<Pair<Long?, String>>): String =
        lines.joinToString("\n") { (time, text) ->
            if (time == null) text.trim() else "[${stamp(time)}]${text.trim()}"
        }

    /**
     * Moves a line's word timings with the line, from [from] to [to] ms. Unmoved words come back
     * as they were; moved ones never start before the line or before the word ahead of them.
     */
    fun retime(words: List<Word>, from: Long, to: Long): List<Word> {
        if (from == to) return words
        var floor = to.coerceAtLeast(0)
        return words.map { w ->
            floor = maxOf(floor, w.time + to - from)
            w.copy(time = floor)
        }
    }

    /** Writes words as enhanced LRC (`<00:12.00>Word <00:12.40>word`), keeping milliseconds. */
    fun words(words: List<Word>): String =
        words.joinToString("") { "<${stamp(it.time, if (it.time % 10 == 0L) 2 else 3)}>${it.text}" }

    /**
     * Builds LRC text like [build], carrying word timings over from [kept], the original parsed
     * line at each index (or null). A line keeps its words only while it is timed and its text is
     * unchanged; they move by however far the line moved.
     */
    fun buildWithWords(lines: List<Pair<Long?, String>>, kept: List<Line?>): String =
        lines
            .mapIndexed { i, (time, text) ->
                val old = kept.getOrNull(i)
                if (
                    time == null ||
                        old?.time == null ||
                        old.words.isEmpty() ||
                        old.text != text.trim()
                )
                    build(listOf(time to text))
                else "[${stamp(time)}]" + words(retime(old.words, old.time, time))
            }
            .joinToString("\n")

    /** Splits pasted lyrics into lines, dropping LRC tags and blank lines. */
    fun plain(source: String): List<String> =
        LyricsParser.parse(source).map { it.text }.filter { it.isNotBlank() }

    /** How far each word has been sung, from 0 to 1. A word lasts until the next one starts. */
    fun fill(words: List<Word>, time: Long, end: Long?): List<Float> =
        words.mapIndexed { i, w ->
            val until = words.getOrNull(i + 1)?.time ?: end ?: (w.time + 600)
            when {
                time < w.time -> 0f
                until <= w.time || time >= until -> 1f
                else -> (time - w.time).toFloat() / (until - w.time)
            }
        }

    /**
     * Estimates the playback position between player updates, which arrive every few hundred ms.
     * [rate] is media ms per real ms. The guess never runs more than [limit] real ms past the last
     * update.
     */
    fun extrapolate(
        position: Long,
        updatedAt: Long,
        now: Long,
        playing: Boolean,
        rate: Float = 1f,
        limit: Long = 400,
    ) =
        if (!playing) position
        else position + ((now - updatedAt).coerceIn(0, limit) * rate).toLong()

    /**
     * Playback rate seen between two updates, or [fallback] when the gap is too short or the jump
     * looks like a seek.
     */
    fun rate(from: Long, to: Long, elapsed: Long, fallback: Float = 1f): Float {
        if (elapsed < 60) return fallback
        val r = (to - from).toFloat() / elapsed
        return if (r in .2f..4.5f) r else fallback
    }
}
