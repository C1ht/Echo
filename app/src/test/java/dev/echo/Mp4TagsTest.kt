package dev.echo

import dev.echo.data.local.*
import java.io.*
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class Mp4TagsTest {
    private val all =
        mapOf(
            "TITLE" to "Écho 東京",
            "ARTIST" to "Artist",
            "ALBUM" to "Album",
            "ALBUMARTIST" to "Various",
            "DATE" to "2024",
            "GENRE" to "Jazz",
            "TRACKNUMBER" to "7",
            "DISCNUMBER" to "2",
            "LYRICS" to "[00:01.00]Word",
        )
    private val cover = Cover(ByteArray(3000) { (it * 7).toByte() }, 1200, 1200)

    private fun fixture(name: String) =
        requireNotNull(javaClass.getResourceAsStream("/mp4/$name")) { name }.use { it.readBytes() }

    private fun file(bytes: ByteArray) =
        File.createTempFile("mp4", ".m4a").apply {
            deleteOnExit()
            writeBytes(bytes)
        }

    private fun rewrite(bytes: ByteArray, changes: Map<String, String>, art: Cover? = null) =
        ByteArrayOutputStream()
            .also { TagWriter(changes, art).rewrite("m4a", bytes.inputStream(), it) }
            .toByteArray()

    private class Box(val type: String, val start: Int, val head: Int, val end: Int)

    private fun boxes(b: ByteArray, from: Int = 0, to: Int = b.size): List<Box> = buildList {
        var i = from
        while (i + 8 <= to) {
            var size = ByteBuffer.wrap(b, i, 4).int.toLong() and 0xffffffffL
            var head = 8
            if (size == 1L) {
                size = ByteBuffer.wrap(b, i + 8, 8).long
                head = 16
            } else if (size == 0L) size = (to - i).toLong()
            add(Box(String(b, i + 4, 4, Charsets.ISO_8859_1), i, head, i + size.toInt()))
            i += size.toInt()
        }
    }

    private fun find(b: ByteArray, vararg path: String): Box {
        var range = 0 to b.size
        var found: Box? = null
        for (name in path) {
            found = boxes(b, range.first, range.second).first { it.type == name }
            range = (found.start + found.head + if (name == "meta") 4 else 0) to found.end
        }
        return found!!
    }

    private fun item(b: ByteArray, name: String) =
        find(b, "moov", "udta", "meta", "ilst").let { ilst ->
            boxes(b, ilst.start + 8, ilst.end).firstOrNull { it.type == name }?.let {
                b.copyOfRange(it.start, it.end)
            }
        }

    private fun box(type: String, payload: ByteArray) =
        ByteBuffer.allocate(8 + payload.size)
            .putInt(8 + payload.size)
            .put(type.toByteArray(Charsets.ISO_8859_1))
            .put(payload)
            .array()

    private fun check(source: ByteArray, changes: Map<String, String>, art: Cover? = null) {
        val edited = rewrite(source, changes, art)
        Mp4Tags.verify(file(source), file(edited), changes, art)
        val info = Mp4Tags.read(edited.inputStream())
        changes.forEach { (k, v) -> assertEquals(k, v.ifBlank { null }, info.tags[k]) }
        if (art != null) assertArrayEquals(art.jpeg, info.cover)
        assertArrayEquals("unknown atom kept", item(source, "\u00a9cmt"), item(edited, "\u00a9cmt"))
        // Tags written again in the same file stay stable.
        val again = rewrite(edited, changes, art)
        assertArrayEquals(edited, again)
    }

    @Test
    fun moovFirst() {
        val source = fixture("fast.m4a")
        assertEquals("Initial", Mp4Tags.read(source.inputStream()).tags["TITLE"])
        check(source, all, cover)
        val edited = rewrite(source, all, cover)
        // The 9 in "3/9" survives a new track number.
        val trkn = item(edited, "trkn")!!
        assertEquals(7, ByteBuffer.wrap(trkn, 8 + 16 + 2, 2).short.toInt())
        assertEquals(9, ByteBuffer.wrap(trkn, 8 + 16 + 4, 2).short.toInt())
        assertTrue(find(edited, "moov").end < find(edited, "mdat").start)
        assertNotEquals(find(source, "mdat").start, find(edited, "mdat").start)
    }

    @Test
    fun moovLastAndAlac() {
        for (name in listOf("last.m4a", "alac.m4a")) {
            val source = fixture(name)
            check(source, all, cover)
            val edited = rewrite(source, all)
            assertEquals(name, find(source, "mdat").start, find(edited, "mdat").start)
        }
    }

    @Test
    fun emptyIlstAndMediaToEndOfFile() {
        check(fixture("bare.m4a"), all, cover)
        // fast.m4a ends with mdat. Size 0 means "to the end of the file".
        val source = fixture("fast.m4a")
        val mdat = find(source, "mdat")
        assertEquals(source.size, mdat.end)
        val open = source.copyOf().also { ByteBuffer.wrap(it, mdat.start, 4).putInt(0) }
        check(open, all, cover)
        val edited = rewrite(open, all, cover)
        assertEquals(0, ByteBuffer.wrap(edited, find(edited, "mdat").start, 4).int)
    }

    @Test
    fun blankFieldsRemoveAtoms() {
        val source = fixture("fast.m4a")
        check(source, mapOf("TITLE" to "", "TRACKNUMBER" to "", "GENRE" to " "))
        val edited = rewrite(source, mapOf("TITLE" to "", "TRACKNUMBER" to ""))
        assertNull(item(edited, "\u00a9nam"))
        assertNull(item(edited, "trkn"))
        assertNotNull(item(edited, "covr"))
    }

    @Test
    fun createsMetadataWhenMissing() {
        val source = fixture("last.m4a")
        val moov = find(source, "moov")
        val udta = find(source, "moov", "udta")
        val body =
            source.copyOfRange(moov.start + 8, udta.start) + source.copyOfRange(udta.end, moov.end)
        val stripped = source.copyOf(moov.start) + box("moov", body)
        assertTrue(Mp4Tags.read(stripped.inputStream()).tags.isEmpty())
        val edited = rewrite(stripped, all, cover)
        Mp4Tags.verify(file(stripped), file(edited), all, cover)
        assertEquals(all, Mp4Tags.read(edited.inputStream()).tags)
    }

    // A co64 table and a 64-bit mdat header, with moov before mdat.
    @Test
    fun wideOffsetsAndLargeBoxes() {
        val source = fixture("fast.m4a")
        val moov = find(source, "moov")
        val stco = find(source, "moov", "trak", "mdia", "minf", "stbl", "stco")
        val mdat = find(source, "mdat")
        val count = ByteBuffer.wrap(source, stco.start + 12, 4).int
        val shift = 4L * count + 8
        val table = ByteBuffer.allocate(8 + 8 * count).putInt(0).putInt(count)
        repeat(count) {
            val old = ByteBuffer.wrap(source, stco.start + 16 + 4 * it, 4).int
            table.putLong((old.toLong() and 0xffffffffL) + shift)
        }
        val co64 = box("co64", table.array())
        val grow = co64.size - (stco.end - stco.start)
        val parents = listOf("moov", "trak", "mdia", "minf", "stbl")
        val out = source.copyOf()
        for (i in parents.indices) {
            val p = find(source, *parents.take(i + 1).toTypedArray())
            ByteBuffer.wrap(out, p.start, 4).putInt(p.end - p.start + grow)
        }
        val largeHeader =
            ByteBuffer.allocate(16).putInt(1).put("mdat".toByteArray()).putLong(
                (mdat.end - mdat.start + 8).toLong()
            ).array()
        val converted =
            out.copyOfRange(0, stco.start) +
                co64 +
                out.copyOfRange(stco.end, mdat.start) +
                largeHeader +
                out.copyOfRange(mdat.start + 8, out.size)
        assertEquals(moov.end + grow, find(converted, "free").start)
        assertEquals(
            Mp4Tags.read(source.inputStream()).offsets.single().map { it + shift },
            Mp4Tags.read(converted.inputStream()).offsets.single().toList(),
        )
        Mp4Tags.verify(file(source), file(converted), emptyMap(), null)
        val edited = rewrite(converted, all, cover)
        Mp4Tags.verify(file(converted), file(edited), all, cover)
        assertEquals(16, find(edited, "mdat").head)
    }

    @Test
    fun verifyCatchesDamage() {
        val source = fixture("last.m4a")
        val edited = rewrite(source, mapOf("TITLE" to "New"))
        val mdat = find(edited, "mdat")
        val broken = edited.copyOf()
        broken[mdat.start + 20] = (broken[mdat.start + 20] + 1).toByte()
        assertThrows(IllegalStateException::class.java) {
            Mp4Tags.verify(file(source), file(broken), mapOf("TITLE" to "New"), null)
        }
        assertThrows(IllegalStateException::class.java) {
            Mp4Tags.verify(file(source), file(edited), mapOf("TITLE" to "Other"), null)
        }
    }

    @Test
    fun rejectsFragmentedAndInvalid() {
        val ftyp = box("ftyp", "M4A ".toByteArray() + ByteArray(4))
        val fragmented = ftyp + box("moov", box("mvhd", ByteArray(100)) + box("mvex", ByteArray(0)))
        assertThrows(IllegalArgumentException::class.java) {
            rewrite(fragmented, mapOf("TITLE" to "x"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            rewrite(box("free", ByteArray(4)), mapOf("TITLE" to "x"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            rewrite(ftyp + box("mdat", ByteArray(10)), mapOf("TITLE" to "x"))
        }
    }

    @Test
    fun squareCrop() {
        assertEquals(SquareCrop(280, 0, 720, 720), SquareCrop.of(1280, 720))
        assertEquals(SquareCrop(0, 500, 2000, 1200), SquareCrop.of(2000, 3000))
        assertEquals(SquareCrop(0, 0, 500, 500), SquareCrop.of(500, 500))
        assertEquals(SquareCrop(0, 0, 1, 1), SquareCrop.of(1, 1))
        assertEquals(1, SquareCrop.sample(2000, 3000))
        assertEquals(2, SquareCrop.sample(2400, 4000))
        assertEquals(4, SquareCrop.sample(6000, 4800))
        assertEquals(1, SquareCrop.sample(300, 9000))
    }

    @Test
    fun writableFormats() {
        assertTrue(writable("/music/a.M4A"))
        assertTrue(writable("/music/a.m4b"))
        assertTrue(writable("/music/a.flac"))
        assertFalse(writable("/music/a.wav"))
        assertFalse(writable("/music/a.aac"))
    }

    @Test
    fun ffmpegRoundTrip() {
        val dir = System.getenv("ECHO_TEST_AUDIO") ?: return
        val cover = Cover(File(dir, "cover.jpg").readBytes(), 320, 180)
        for (name in listOf("m4a-fast", "m4a-last", "apple")) {
            val source = File(dir, "$name.m4a")
            val result = File(dir, "edited-$name.m4a")
            source.inputStream().use { src ->
                result.outputStream().use { TagWriter(all, cover).rewrite("m4a", src, it) }
            }
            Mp4Tags.verify(source, result, all, cover)
            assertEquals(name, all, Mp4Tags.read(result.inputStream()).tags)
        }
    }
}
