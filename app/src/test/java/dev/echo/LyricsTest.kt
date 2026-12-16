package dev.echo

import dev.echo.domain.usecase.*
import org.junit.Assert.*
import org.junit.Test

class LyricsTest {
    private val enhanced =
        "[ar:Someone]\n[00:12.00]<00:12.00>Word <00:12.40>by <00:12.90>word<00:13.50>\n" +
            "[00:14.000]Plain line\nUntimed note"

    @Test
    fun enhancedLinesHideWordTags() {
        val lines = LyricsParser.parse(enhanced)
        assertEquals(listOf("Word by word", "Plain line"), lines.map { it.text })
        val words = lines.first().words
        assertEquals(listOf(12000L, 12400L, 12900L, 13500L), words.map { it.time })
        assertEquals(listOf("Word ", "by ", "word", ""), words.map { it.text })
        assertTrue(lines.last().words.isEmpty())
    }

    @Test
    fun plainLrcHasNoWords() {
        val lines = LyricsParser.parse("[00:01.00]One\n[00:03.50]Two")
        assertEquals(listOf(1000L, 3500L), lines.map { it.time })
        assertTrue(lines.all { it.words.isEmpty() })
    }

    @Test
    fun stampFormats() {
        assertEquals("00:00.00", Lrc.stamp(0))
        assertEquals("01:02.34", Lrc.stamp(62345))
        assertEquals("01:02.345", Lrc.stamp(62345, 3))
        assertEquals("00:00.00", Lrc.stamp(-50))
        assertEquals("100:00.00", Lrc.stamp(6000000))
    }

    @Test
    fun shiftMovesLineAndWordTags() {
        val shifted = Lrc.shift(enhanced, 500)
        assertEquals(
            "[ar:Someone]\n[00:12.50]<00:12.50>Word <00:12.90>by <00:13.40>word<00:14.00>\n" +
                "[00:14.500]Plain line\nUntimed note",
            shifted,
        )
        val before = LyricsParser.parse(enhanced)
        val after = LyricsParser.parse(shifted)
        assertEquals(before.map { it.time!! + 500 }, after.map { it.time })
        assertEquals(
            before.first().words.map { it.time + 500 },
            after.first().words.map { it.time },
        )
    }

    @Test
    fun shiftNeverGoesNegative() {
        assertEquals("[00:00.00]A\n[00:00.20]B", Lrc.shift("[00:00.30]A\n[00:00.70]B", -500))
        assertEquals("[00:00.00]A", Lrc.shift("[00:00.30]A", -5000))
    }

    @Test
    fun shiftKeepsOffsetTagAndRollsMinutes() {
        assertEquals("[offset:200]\n[01:00.25]A", Lrc.shift("[offset:200]\n[00:59.75]A", 500))
        assertEquals("[00:12.50]A", Lrc.shift("[00:12]A", 500))
        assertEquals("x", Lrc.shift("x", 0))
    }

    @Test
    fun buildRoundTrips() {
        val text = Lrc.build(listOf(1234L to " First ", null to "Note", 65000L to "Second"))
        assertEquals("[00:01.23]First\nNote\n[01:05.00]Second", text)
        assertEquals(listOf(1230L, 65000L), LyricsParser.parse(text).map { it.time })
    }

    @Test
    fun plainDropsTags() {
        assertEquals(listOf("Word by word", "Plain line"), Lrc.plain(enhanced))
        assertEquals(listOf("a", "b"), Lrc.plain("a\n\n b \n"))
    }

    @Test
    fun wordFill() {
        val words = listOf(Word(1000, "a "), Word(2000, "b"))
        assertEquals(listOf(0f, 0f), Lrc.fill(words, 500, 3000))
        assertEquals(listOf(.5f, 0f), Lrc.fill(words, 1500, 3000))
        assertEquals(listOf(1f, .25f), Lrc.fill(words, 2250, 3000))
        assertEquals(listOf(1f, 1f), Lrc.fill(words, 3000, 3000))
        assertEquals(listOf(1f, .5f), Lrc.fill(words, 2300, null))
    }

    @Test
    fun extrapolateCapsTheGuess() {
        assertEquals(1000L, Lrc.extrapolate(1000, 0, 300, playing = false))
        assertEquals(1300L, Lrc.extrapolate(1000, 0, 300, playing = true))
        assertEquals(1400L, Lrc.extrapolate(1000, 0, 5000, playing = true))
        assertEquals(1000L, Lrc.extrapolate(1000, 500, 300, playing = true))
        assertEquals(1150L, Lrc.extrapolate(1000, 0, 300, playing = true, rate = .5f))
    }

    @Test
    fun rateFromUpdates() {
        assertEquals(1f, Lrc.rate(1000, 1180, 180), .01f)
        assertEquals(.5f, Lrc.rate(1000, 1090, 180), .01f)
        assertEquals(1f, Lrc.rate(1000, 1500, 20), 0f)
        assertEquals(.75f, Lrc.rate(1000, 60000, 180, fallback = .75f), 0f)
        assertEquals(1f, Lrc.rate(5000, 1000, 180), 0f)
    }
}
