package dev.echo.data.local

import java.util.Locale

// ID3 SYLT stores a terminated descriptor followed by text/time pairs.
fun sylt(data: ByteArray, sampleRate: Int): String {
    val encoding =
        listOf(Charsets.ISO_8859_1, Charsets.UTF_16, Charsets.UTF_16BE, Charsets.UTF_8)[
            data[0].toInt()]
    val unit = if (data[0].toInt() in 1..2) 2 else 1
    val scale =
        if (data[4].toInt() == 1)
            (if (sampleRate in 1..24000) 576000.0 else 1152000.0) / sampleRate.coerceAtLeast(1)
        else 1.0
    var i = 6
    fun part(): String {
        val start = i
        while (i + unit <= data.size && data.intAt(i, unit) != 0) i += unit
        val value = String(data, start, i - start, encoding)
        i += unit
        return value
    }
    part()
    return buildString {
            while (i < data.size) {
                val text = part()
                val ms = (data.intAt(i, 4) * scale).toLong()
                i += 4
                if (text.isNotBlank())
                    appendLine(
                        String.format(
                            Locale.ROOT,
                            "[%02d:%02d.%03d]%s",
                            ms / 60000,
                            ms / 1000 % 60,
                            ms % 1000,
                            text.trim(),
                        )
                    )
            }
        }
        .trim()
}

fun Headers.embedded(rate: Int): String =
    synced
        ?.let { runCatching { sylt(it, rate.takeIf { it > 0 } ?: 44100) }.getOrNull() }
        ?.takeIf { it.isNotBlank() } ?: tags["LYRICS"] ?: tags["UNSYNCEDLYRICS"].orEmpty()
