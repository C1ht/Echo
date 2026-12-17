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

    private fun lines(source: String) = LyricsParser.parse(source)

    private fun rebuild(source: String, times: List<Long?>, texts: List<String>? = null): String {
        val old = lines(source)
        val now = texts ?: old.map { it.text }
        return Lrc.buildWithWords(
            times.zip(now),
            now.mapIndexed { i, text -> old.getOrNull(i)?.takeIf { it.text == text } },
        )
    }

    @Test
    fun untouchedLinesKeepWordTagsExactly() {
        val source = enhanced.lines()[1]
        val old = lines(source)
        assertEquals(source, rebuild(source, old.map { it.time }))
        val ms = "[00:01.00]<00:01.005>a <00:01.255>b"
        assertEquals(ms, rebuild(ms, listOf(1000L)))
        // Same instants, normalised text: whole-centisecond stamps drop the third digit, and an
        // untagged lead-in gains a tag at the line start.
        assertEquals("[00:01.00]<00:01.25>b", rebuild("[00:01.00]<00:01.250>b", listOf(1000L)))
        assertEquals(
            "[00:01.00]<00:01.00>Hey <00:01.50>you",
            rebuild("[00:01.00]Hey <00:01.50>you", listOf(1000L)),
        )
        val again = lines(rebuild(enhanced, lines(enhanced).map { it.time }))
        assertEquals(lines(enhanced).map { it.words }, again.map { it.words })
    }

    @Test
    fun restampedLineMovesItsWords() {
        val text = rebuild(enhanced, listOf(12500L, 14000L))
        assertEquals(
            "[00:12.50]<00:12.50>Word <00:12.90>by <00:13.40>word<00:14.00>\n" +
                "[00:14.00]Plain line",
            text,
        )
        // A nudge back of 0.1 s moves every word of that line.
        val nudged = lines(rebuild(enhanced, listOf(11900L, 14000L))).first()
        assertEquals(listOf(11900L, 12300L, 12800L, 13400L), nudged.words.map { it.time })
        // A millisecond stamp keeps millisecond word tags.
        val stamped = rebuild(enhanced, listOf(12345L, 14000L))
        assertTrue(stamped, stamped.startsWith("[00:12.34]<00:12.345>Word <00:12.745>by "))
    }

    @Test
    fun storedOffsetMovesWordsToo() {
        // The editor bakes the stored offset into every line time before saving.
        val moved = lines(rebuild(enhanced, lines(enhanced).map { it.time!! - 300 }))
        assertEquals(listOf(11700L, 12100L, 12600L, 13200L), moved.first().words.map { it.time })
        assertEquals(listOf(11700L, 13700L), moved.map { it.time })
    }

    @Test
    fun changedOrNewLinesDropWordTags() {
        val texts = listOf("Word by", "Plain line", "New")
        val text = rebuild(enhanced, listOf(12000L, 14000L, 15000L), texts)
        assertEquals("[00:12.00]Word by\n[00:14.00]Plain line\n[00:15.00]New", text)
        assertEquals("Word by word\nPlain line", rebuild(enhanced, listOf(null, null)))
    }

    @Test
    fun retimeStaysMonotonicAndAfterTheLine() {
        val words = listOf(Word(1000, "a "), Word(900, "b "), Word(1500, "c"))
        assertSame(words, Lrc.retime(words, 1000, 1000))
        assertEquals(listOf(500L, 500L, 1000L), Lrc.retime(words, 1000, 500).map { it.time })
        // A prefix word stamped before the line is pulled up to the line start.
        val early = listOf(Word(800, "x "), Word(1200, "y"))
        assertEquals(listOf(1100L, 1300L), Lrc.retime(early, 1000, 1100).map { it.time })
        assertEquals(listOf(0L, 0L, 300L), Lrc.retime(words, 1000, -200).map { it.time })
    }

    @Test
    fun lrcFolderPickerStartsAtTheSongsFolder() {
        val id = { path: String -> dev.echo.ui.storageFolderId(path) }
        assertEquals("primary:Music/Album", id("/storage/emulated/0/Music/Album/a.mp3"))
        assertEquals("primary:", id("/storage/emulated/10/a.mp3"))
        assertEquals("1A2B-3C4D:Podcasts", id("/storage/1A2B-3C4D/Podcasts/b.m4a"))
        assertEquals("1A2B-3C4D:", id("/storage/1A2B-3C4D/b.m4a"))
        assertNull(id("/storage/emulated/a.mp3"))
        assertNull(id("/Documents/com.example/x/a.mp3"))
        assertNull(id("a.mp3"))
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
