package dev.echo.data.local

import java.io.*
import java.security.MessageDigest

/**
 * iTunes-style tags in moov/udta/meta/ilst. Only moov is buffered: media data is streamed through
 * unchanged. When moov grows or shrinks ahead of mdat, every stco/co64 chunk offset that points
 * past the old moov start moves by the same amount.
 */
object Mp4Tags {
    private val names =
        linkedMapOf(
            "TITLE" to "\u00a9nam",
            "ARTIST" to "\u00a9ART",
            "ALBUM" to "\u00a9alb",
            "ALBUMARTIST" to "aART",
            "DATE" to "\u00a9day",
            "GENRE" to "\u00a9gen",
            "TRACKNUMBER" to "trkn",
            "DISCNUMBER" to "disk",
            "LYRICS" to "\u00a9lyr",
        )
    private val containers = setOf("moov", "trak", "mdia", "minf", "stbl", "udta", "ilst", "meta")

    class Atom(
        val type: String,
        var data: ByteArray = ByteArray(0),
        var children: MutableList<Atom>? = null,
        var prefix: ByteArray = ByteArray(0),
        var tail: ByteArray = ByteArray(0),
    ) {
        fun child(name: String) = children?.firstOrNull { it.type == name }

        fun size(): Long =
            8L + prefix.size + tail.size + (children?.sumOf { it.size() } ?: data.size.toLong())

        fun write(out: DataOutputStream) {
            val n = size()
            require(n <= 0xffffffffL) { "Metadata box is too large" }
            out.writeInt(n.toInt())
            out.write(type.toByteArray(Charsets.ISO_8859_1))
            out.write(prefix)
            children?.forEach { it.write(out) } ?: out.write(data)
            out.write(tail)
        }

        fun bytes(): ByteArray =
            ByteArrayOutputStream().also { write(DataOutputStream(it)) }.toByteArray()
    }

    private fun ByteArray.uint(at: Int, width: Int) =
        (0 until width).fold(0L) { a, k -> (a shl 8) or (this[at + k].toLong() and 255) }

    class Info(
        val tags: Map<String, String>,
        val cover: ByteArray?,
        val offsets: List<LongArray>,
        val media: List<LongRange>,
    )

    // Fewer than 8 bytes left over inside a container (QuickTime ends udta with a zero word) are
    // passed to [rest] so they can be written back unchanged.
    fun parse(
        b: ByteArray,
        from: Int = 0,
        to: Int = b.size,
        depth: Int = 0,
        rest: (ByteArray) -> Unit = { require(it.isEmpty()) { "Truncated MP4 box" } },
    ): MutableList<Atom> {
        require(depth <= 12) { "MP4 boxes nest too deeply" }
        val list = mutableListOf<Atom>()
        var i = from
        while (i + 8 <= to) {
            var size = b.intAt(i, 4).toLong() and 0xffffffffL
            val type = b.ascii(i + 4, 4)
            var head = 8
            if (size == 1L) {
                require(i + 16 <= to)
                size = b.uint(i + 8, 8)
                head = 16
            } else if (size == 0L) size = (to - i).toLong()
            require(size >= head && size <= to - i) { "Invalid MP4 box $type" }
            val start = i + head
            val end = (i + size).toInt()
            val atom = Atom(type)
            if (type in containers) {
                var at = start
                if (type == "meta" && !(end - start >= 8 && b.ascii(start + 4, 4) == "hdlr")) {
                    require(end - start >= 4)
                    atom.prefix = b.copyOfRange(start, start + 4)
                    at += 4
                }
                atom.children = parse(b, at, end, depth + 1) { atom.tail = it }
            } else atom.data = b.copyOfRange(start, end)
            list += atom
            i = end
        }
        rest(b.copyOfRange(i, to))
        return list
    }

    private fun Atom.walk(visit: (Atom) -> Unit) {
        visit(this)
        children?.forEach { it.walk(visit) }
    }

    private fun value(item: Atom): Pair<Int, ByteArray>? {
        val data = parse(item.data, depth = 8) {}.firstOrNull { it.type == "data" } ?: return null
        if (data.data.size < 8) return null
        return (data.data.intAt(0, 4) and 0xffffff) to data.data.copyOfRange(8, data.data.size)
    }

    private fun ilst(moov: Atom) =
        moov.child("udta")?.children?.firstOrNull { it.type == "meta" && it.child("ilst") != null }
            ?.child("ilst")

    private fun tags(moov: Atom): Pair<Map<String, String>, ByteArray?> {
        val tags = mutableMapOf<String, String>()
        var cover: ByteArray? = null
        ilst(moov)?.children?.forEach { item ->
            val (type, bytes) = value(item) ?: return@forEach
            if (item.type == "covr") cover = cover ?: bytes
            val key = names.entries.firstOrNull { it.value == item.type }?.key ?: return@forEach
            if (item.type == "trkn" || item.type == "disk") {
                if (bytes.size >= 4) bytes.intAt(2, 2).takeIf { it > 0 }?.let {
                    tags[key] = it.toString()
                }
            } else if (type == 1) tags[key] = bytes.toString(Charsets.UTF_8)
        }
        return tags to cover
    }

    private fun offsets(moov: Atom): List<LongArray> =
        moov.children.orEmpty().filter { it.type == "trak" }.map { trak ->
            val stbl = trak.child("mdia")?.child("minf")?.child("stbl")
            val table = stbl?.children?.firstOrNull { it.type == "stco" || it.type == "co64" }
            if (table == null) LongArray(0)
            else {
                val wide = table.type == "co64"
                val n = table.data.intAt(4, 4)
                val width = if (wide) 8 else 4
                require(n in 0..(table.data.size - 8) / width) { "Invalid chunk offsets" }
                LongArray(n) { k -> table.data.uint(8 + k * width, width) }
            }
        }

    private fun item(name: String, type: Int, payload: ByteArray): Atom {
        val data =
            Atom(
                "data",
                ByteArrayOutputStream()
                    .also {
                        DataOutputStream(it).apply {
                            writeInt(type)
                            writeInt(0)
                            write(payload)
                        }
                    }
                    .toByteArray(),
            )
        return Atom(name, data.bytes())
    }

    private fun edit(moov: Atom, changes: Map<String, String>, cover: Cover?) {
        val udta = moov.child("udta") ?: Atom("udta", children = mutableListOf()).also {
            moov.children!! += it
        }
        val meta =
            udta.children!!.firstOrNull { it.type == "meta" && it.child("ilst") != null }
                ?: udta.children!!.firstOrNull { it.type == "meta" }
                ?: Atom("meta", prefix = ByteArray(4), children = mutableListOf()).also {
                    udta.children!! += it
                }
        if (meta.child("hdlr") == null) {
            val hdlr = ByteArray(25)
            "mdirappl".toByteArray().copyInto(hdlr, 8)
            meta.children!!.add(0, Atom("hdlr", hdlr))
        }
        val ilst = meta.child("ilst") ?: Atom("ilst", children = mutableListOf()).also {
            meta.children!! += it
        }
        val items = ilst.children!!
        fun put(name: String, atom: Atom?, also: Set<String> = emptySet()) {
            val index = items.indexOfFirst { it.type == name || it.type in also }
            items.removeAll { it.type == name || it.type in also }
            if (atom != null) items.add(if (index < 0) items.size else index, atom)
        }
        for ((key, raw) in changes) {
            val name = names[key] ?: error("Unsupported MP4 field $key")
            val text = raw.trim()
            when (name) {
                "trkn",
                "disk" -> {
                    val n = text.ifEmpty { "0" }.toIntOrNull()
                    require(n != null && n in 0..65535) { "Enter a number between 0 and 9999" }
                    val total =
                        items.firstOrNull { it.type == name }?.let(::value)?.second?.let {
                            if (it.size >= 6) it.intAt(4, 2) else 0
                        } ?: 0
                    val payload = ByteArray(if (name == "trkn") 8 else 6)
                    payload[2] = (n shr 8).toByte()
                    payload[3] = n.toByte()
                    payload[4] = (total shr 8).toByte()
                    payload[5] = total.toByte()
                    put(name, if (n == 0) null else item(name, 0, payload))
                }
                else ->
                    put(
                        name,
                        if (raw.isBlank()) null else item(name, 1, raw.toByteArray()),
                        if (name == "\u00a9gen") setOf("gnre") else emptySet(),
                    )
            }
        }
        cover?.let { put("covr", item("covr", 13, it.jpeg)) }
    }

    private fun shift(moov: Atom, from: Long, delta: Long) {
        if (delta == 0L) return
        moov.walk { atom ->
            if (atom.type != "stco" && atom.type != "co64") return@walk
            val wide = atom.type == "co64"
            val width = if (wide) 8 else 4
            val d = atom.data.copyOf()
            val n = d.intAt(4, 4)
            require(n in 0..(d.size - 8) / width) { "Invalid chunk offsets" }
            for (k in 0 until n) {
                val at = 8 + k * width
                var v = d.uint(at, width)
                if (v < from) continue
                v += delta
                require(v >= 0 && (wide || v <= 0xffffffffL)) {
                    "Chunk offsets do not fit after retagging"
                }
                for (j in 0 until width) d[at + j] = (v ushr ((width - 1 - j) * 8)).toByte()
            }
            atom.data = d
        }
    }

    private class Box(val type: String, val size: Long, val head: Int, val raw: ByteArray) {
        /** Body length, or Long.MAX_VALUE for a box that runs to the end of the file. */
        val body
            get() = if (size == Long.MAX_VALUE) Long.MAX_VALUE else size - head
    }

    // Size 0 means the box runs to the end of the file; it is reported as Long.MAX_VALUE.
    private fun DataInputStream.box(): Box? {
        val first = read()
        if (first < 0) return null
        val h = byteArrayOf(first.toByte()) + bytes(7)
        var size = h.intAt(0, 4).toLong() and 0xffffffffL
        var raw = h
        var head = 8
        if (size == 1L) {
            val ext = bytes(8)
            raw += ext
            size = ext.uint(0, 8)
            head = 16
            require(size >= 16) { "Invalid MP4 box" }
        } else if (size == 0L) size = Long.MAX_VALUE
        else require(size >= 8) { "Invalid MP4 box" }
        return Box(h.ascii(4, 4), size, head, raw)
    }

    // Copy [length] bytes to [out], or skip them when [out] is null. Returns the bytes moved. A
    // box running to the end of the file is read, since skip() may report bytes past the end.
    private fun InputStream.pass(length: Long, out: OutputStream?): Long {
        val buffer = ByteArray(65536)
        var left = length
        var moved = 0L
        while (left > 0) {
            if (out == null && length != Long.MAX_VALUE) {
                val skipped = skip(left)
                if (skipped > 0) {
                    left -= skipped
                    moved += skipped
                    continue
                }
            }
            val n = read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (n < 0) {
                require(length == Long.MAX_VALUE) { "Truncated MP4 file" }
                break
            }
            out?.write(buffer, 0, n)
            left -= n
            moved += n
        }
        return moved
    }

    private fun movie(src: DataInputStream, box: Box): Atom {
        require(box.size != Long.MAX_VALUE && box.size - box.head <= LIMIT) {
            "Movie box is too large"
        }
        val body = src.bytes((box.size - box.head).toInt())
        return Atom("moov").apply { children = parse(body, depth = 1) { tail = it } }
    }

    fun rewrite(
        input: InputStream,
        output: OutputStream,
        changes: Map<String, String>,
        cover: Cover?,
    ) {
        val src = DataInputStream(input)
        val out = DataOutputStream(output)
        var position = 0L
        var seen = false
        var first = true
        while (true) {
            val box = src.box() ?: break
            if (first) require(box.type == "ftyp") { "Invalid MP4 file" }
            first = false
            require(box.type != "moof") { "Fragmented MP4 cannot be safely retagged" }
            if (box.type == "moov") {
                require(!seen) { "Multiple movie boxes" }
                seen = true
                val moov = movie(src, box)
                require(moov.child("mvex") == null) { "Fragmented MP4 cannot be safely retagged" }
                edit(moov, changes, cover)
                shift(moov, position, moov.size() - box.size)
                moov.write(out)
                position += box.size
            } else {
                out.write(box.raw)
                position += box.head + src.pass(box.body, out)
            }
        }
        require(seen) { "MP4 file has no movie box" }
        out.flush()
    }

    fun read(input: InputStream): Info {
        val src = DataInputStream(input.buffered(65536))
        var position = 0L
        var info: Info? = null
        val media = mutableListOf<LongRange>()
        var first = true
        while (true) {
            val box = src.box() ?: break
            if (first) require(box.type == "ftyp") { "Invalid MP4 file" }
            first = false
            if (box.type == "moov") {
                require(info == null) { "Multiple movie boxes" }
                val moov = movie(src, box)
                val (tags, cover) = tags(moov)
                info = Info(tags, cover, offsets(moov), media)
                position += box.size
            } else {
                val length = src.pass(box.body, null)
                if (box.type == "mdat")
                    media += (position + box.head) until (position + box.head + length)
                position += box.head + length
            }
        }
        return requireNotNull(info) { "MP4 file has no movie box" }
    }

    private fun digest(file: RandomAccessFile, range: LongRange): ByteArray {
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        file.seek(range.first)
        var left = range.last - range.first + 1
        while (left > 0) {
            val n = file.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            require(n > 0) { "Truncated MP4 file" }
            hash.update(buffer, 0, n)
            left -= n
        }
        return hash.digest()
    }

    /** Re-read the edited file and prove the tags landed and every audio chunk is unchanged. */
    fun verify(original: File, edited: File, changes: Map<String, String>, cover: Cover?) {
        val before = original.inputStream().use(::read)
        val after = edited.inputStream().use(::read)
        val expected = before.tags.toMutableMap()
        for ((key, raw) in changes) {
            val value =
                if (key == "TRACKNUMBER" || key == "DISCNUMBER")
                    raw.trim().toIntOrNull()?.takeIf { it > 0 }?.toString().orEmpty()
                else raw
            if (value.isBlank()) expected.remove(key) else expected[key] = value
        }
        check(after.tags == expected) { "Saved tags did not read back correctly" }
        val art = cover?.jpeg ?: before.cover
        check(art?.contentEquals(after.cover) ?: (after.cover == null)) {
            "Saved cover did not read back correctly"
        }
        check(before.media.map { it.last - it.first } == after.media.map { it.last - it.first }) {
            "Media data changed size"
        }
        check(before.offsets.map { it.size } == after.offsets.map { it.size }) {
            "Track layout changed"
        }
        before.offsets.zip(after.offsets).forEach { (old, new) ->
            old.indices.forEach { k ->
                val box = before.media.indexOfFirst { old[k] in it }
                check(box >= 0) { "Audio chunk outside media data" }
                check(new[k] - after.media[box].first == old[k] - before.media[box].first) {
                    "Audio chunk offsets are wrong"
                }
            }
        }
        RandomAccessFile(original, "r").use { a ->
            RandomAccessFile(edited, "r").use { b ->
                before.media.zip(after.media).forEach { (x, y) ->
                    check(x.isEmpty() || digest(a, x).contentEquals(digest(b, y))) {
                        "Audio data changed"
                    }
                }
            }
        }
    }
}
