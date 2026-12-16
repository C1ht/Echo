package dev.echo

import dev.echo.data.local.*
import dev.echo.domain.usecase.LyricsParser
import java.io.*
import org.junit.Assert.*
import org.junit.Test

class TagsTest {
    @Test
    fun linesAndWords() {
        val lines =
            LyricsParser.parse("[offset:100]\n[00:02.30][1:01.400]<00:02.30>Here <00:02.750>now")
        assertEquals(2200L, lines.first().time)
        assertEquals("Here now", lines.first().text)
        assertEquals(2650L, lines.first().words[1].time)
        assertEquals(61750L, lines.last().words.last().time)
        assertNull(LyricsParser.parse("Plain text").single().time)
    }

    @Test
    fun syncedFrame() {
        val data = byteArrayOf(3, 101, 110, 103, 2, 1, 0, 65, 0, 0, 0, 3, -24)
        assertEquals("[00:01.000]A", sylt(data, 44100))
    }

    @Test
    fun id3PreservesPayload() {
        val audio = byteArrayOf(-1, -5) + ByteArray(30)
        val out = ByteArrayOutputStream()
        TagWriter(mapOf("TITLE" to "Música", "LYRICS" to "月"), null)
            .rewrite("mp3", audio.inputStream(), out)
        val tags = Headers().apply { read(out.toByteArray().inputStream()) }
        assertEquals("Música", tags.tags["TITLE"])
        assertEquals("月", tags.embedded(44100))
        assertArrayEquals(audio, out.toByteArray().takeLast(audio.size).toByteArray())
    }

    @Test
    fun losslessSpecs() {
        val dir = System.getenv("ECHO_TEST_AUDIO") ?: return
        for ((name, bits) in mapOf("apple.m4a" to 16, "pcm.wav" to 24)) {
            val headers = Headers().apply { File(dir, name).inputStream().use(::probeContainer) }
            assertEquals(44100, headers.rate)
            assertEquals(bits, headers.bits)
        }
    }

    @Test
    fun roundTripAudio() {
        val dir = System.getenv("ECHO_TEST_AUDIO") ?: return
        for (ext in listOf("flac", "mp3", "ogg", "opus")) {
            val result = File(dir, "edited.$ext")
            val updates =
                mapOf(
                    "TITLE" to "Écho 東京",
                    "ALBUMARTIST" to "Various",
                    "LYRICS" to "[00:01.25]Word",
                )
            val writer = TagWriter(updates, null)
            File(dir, "test.$ext").inputStream().use { src ->
                result.outputStream().use { writer.rewrite(ext, src, it) }
            }
            val h = Headers().apply { result.inputStream().use(::read) }
            updates.forEach { (key, value) -> assertEquals("$ext $key", value, h.tags[key]) }
            assertEquals(-3.5f, h.gain("TRACK"))
        }
    }
}
