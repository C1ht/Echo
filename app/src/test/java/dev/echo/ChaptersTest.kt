package dev.echo

import dev.echo.data.local.*
import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Fixtures were made with ffmpeg and checked against `ffprobe -show_chapters`. */
@RunWith(RobolectricTestRunner::class)
class ChaptersTest {
    private fun read(name: String): List<Chapter> {
        val file = File(javaClass.classLoader!!.getResource("chapters/$name")!!.toURI())
        return Chapters.read({ file.inputStream() }, { RandomAccessFile(file, "r").channel })
    }

    private val expected =
        listOf(Chapter(0, "Cold open"), Chapter(1500, "Listener mail"), Chapter(3250, "Outro ✓"))

    @Test fun mp3Id3Chap() = assertEquals(expected, read("chapters.mp3"))

    @Test fun m4aChplWithMoovFirst() = assertEquals(expected, read("chapters.m4a"))

    @Test fun m4aChplWithMoovAfterMdat() = assertEquals(expected, read("chapters-tail.m4a"))

    // The -qt fixtures are the m4a ones with chpl renamed to free by
    // scripts/make-chap-track-fixtures.sh, so only the QuickTime chapter track is left.
    @Test fun m4aQuickTimeChapterTrack() = assertEquals(expected, read("chapters-qt.m4a"))

    @Test
    fun m4aQuickTimeChapterTrackAfterMdat() =
        assertEquals(expected, read("chapters-tail-qt.m4a"))

    @Test
    fun chapterTrackAgreesWithChpl() {
        val file = File(javaClass.classLoader!!.getResource("chapters/chapters.m4a")!!.toURI())
        val track = RandomAccessFile(file, "r").channel.use(::quickTimeChapters)
        assertEquals(expected, track)
    }

    @Test
    fun quickTimeTitles() {
        val encd = byteArrayOf(0, 0, 0, 12) + "encd".toByteArray() + byteArrayOf(0, 0, 1, 0)
        val plain = byteArrayOf(0, 9) + "Cold open".toByteArray() + encd
        assertEquals("Cold open", quickTimeTitle(plain))
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "Ü ✓".toByteArray(Charsets.UTF_16BE)
        assertEquals("Ü ✓", quickTimeTitle(byteArrayOf(0, be.size.toByte()) + be))
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hi".toByteArray(Charsets.UTF_16LE)
        assertEquals("Hi", quickTimeTitle(byteArrayOf(0, le.size.toByte()) + le))
        // A length past the sample is cut to what is there.
        assertEquals("ab", quickTimeTitle(byteArrayOf(0, 40) + "ab".toByteArray()))
        assertEquals("", quickTimeTitle(byteArrayOf(0)))
    }

    @Test
    fun sampleTables() {
        // Chunks 1-2 hold two samples each, chunk 3 onwards one each.
        val offsets =
            sampleOffsets(
                longArrayOf(100, 200, 300, 400),
                listOf(1L to 2L, 3L to 1L),
                longArrayOf(10, 20, 30, 40, 50, 60),
            )
        assertArrayEquals(longArrayOf(100, 110, 200, 230, 300, 400), offsets)
        // Fewer chunks than samples stops early instead of guessing.
        assertArrayEquals(
            longArrayOf(100, 110),
            sampleOffsets(longArrayOf(100), listOf(1L to 2L), longArrayOf(10, 10, 10)),
        )
        assertArrayEquals(
            longArrayOf(0, 1500, 3250),
            sampleStarts(listOf(1L to 12000L, 1L to 14000L, 1L to 6000L), 8000, 3),
        )
        assertArrayEquals(
            longArrayOf(0, 2000, 4000),
            sampleStarts(listOf(5L to 2000L), 1000, 3),
        )
    }

    @Test
    fun opusChapterComments() {
        // ffmpeg writes the second start as 00:00:02.500 in this file; ffprobe reads the same.
        val chapters = read("chapters.opus")
        assertEquals(listOf(0L, 2500L, 3250L), chapters.map { it.start })
        assertEquals("Cold open", chapters.first().title)
    }

    @Test
    fun vorbisCommentParsing() {
        val tags =
            mapOf(
                "CHAPTER002" to "01:02:03.250",
                "CHAPTER002NAME" to "Late",
                "CHAPTER001" to "00:00:10.000",
                "CHAPTER003" to "garbage",
            )
        assertEquals(
            listOf(Chapter(10_000, "Chapter 1"), Chapter(3_723_250, "Late")),
            vorbisChapters(tags),
        )
    }

    @Test
    fun tapsNearATickSnapToTheChapter() {
        val chapters = listOf(Chapter(0, "a"), Chapter(600_000, "b"))
        // 1.5 % of a 20-minute episode is 18 seconds.
        assertEquals(600_000L, dev.echo.ui.snapToChapter(615_000, chapters, 1_200_000))
        assertEquals(620_000L, dev.echo.ui.snapToChapter(620_000, chapters, 1_200_000))
        // On a ten-hour book the reach stops at 20 seconds, not 9 minutes.
        assertEquals(600_000L, dev.echo.ui.snapToChapter(619_000, chapters, 36_000_000))
        assertEquals(700_000L, dev.echo.ui.snapToChapter(700_000, chapters, 36_000_000))
        assertEquals(5_000L, dev.echo.ui.snapToChapter(5_000, emptyList(), 1_800_000))
    }

    @Test
    fun filesWithoutChaptersGiveNone() {
        val file = File.createTempFile("plain", ".bin").apply { writeBytes(ByteArray(64)) }
        assertTrue(Chapters.read({ file.inputStream() }, { null }).isEmpty())
        file.delete()
    }
}
