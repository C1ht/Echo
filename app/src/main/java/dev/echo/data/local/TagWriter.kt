package dev.echo.data.local

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

val editableFields =
    linkedMapOf(
        "TITLE" to "Title",
        "ARTIST" to "Artist",
        "ALBUM" to "Album",
        "ALBUMARTIST" to "Album artist",
        "TRACKNUMBER" to "Track number",
        "DISCNUMBER" to "Disc number",
        "DATE" to "Year",
        "GENRE" to "Genre",
        "LYRICS" to "Embedded lyrics",
    )
val id3Names =
    mapOf(
        "TITLE" to "TIT2",
        "ARTIST" to "TPE1",
        "ALBUM" to "TALB",
        "ALBUMARTIST" to "TPE2",
        "TRACKNUMBER" to "TRCK",
        "DISCNUMBER" to "TPOS",
        "DATE" to "TDRC",
        "GENRE" to "TCON",
        "LYRICS" to "USLT",
    )

val writableFormats = setOf("mp3", "flac", "ogg", "oga", "opus", "m4a", "m4b")

fun writable(path: String) = path.substringAfterLast('.').lowercase() in writableFormats

/**
 * Center square of a [width] x [height] image, scaled to at most [max] pixels: left, top, side and
 * output size. [sample] is the largest power of two that keeps the square at or above [max].
 */
data class SquareCrop(val left: Int, val top: Int, val side: Int, val size: Int) {
    companion object {
        fun of(width: Int, height: Int, max: Int = 1200): SquareCrop {
            require(width > 0 && height > 0)
            val side = minOf(width, height)
            return SquareCrop((width - side) / 2, (height - side) / 2, side, minOf(side, max))
        }

        fun sample(width: Int, height: Int, max: Int = 1200): Int {
            var n = 1
            while (minOf(width, height) / (n * 2) >= max) n *= 2
            return n
        }
    }
}

data class Cover(val jpeg: ByteArray, val width: Int, val height: Int) {
    fun picture() =
        ByteArrayOutputStream()
            .also {
                DataOutputStream(it).apply {
                    writeInt(3)
                    writeInt(10)
                    writeBytes("image/jpeg")
                    writeInt(0)
                    writeInt(width)
                    writeInt(height)
                    writeInt(24)
                    writeInt(0)
                    writeInt(jpeg.size)
                    write(jpeg)
                }
            }
            .toByteArray()
}

// Only replace fields changed by the editor. Audio is streamed, including on large books.
class TagWriter(private val changes: Map<String, String>, private val cover: Cover?) {
    fun rewrite(extension: String, input: InputStream, output: OutputStream) {
        val src = input.buffered()
        when (extension.lowercase()) {
            "mp3" -> id3(src, output)
            "flac" -> flac(src, output)
            "ogg",
            "oga",
            "opus" -> ogg(src, output)
            "m4a",
            "m4b" -> Mp4Tags.rewrite(src, output, changes, cover)
            else -> error("Editing supports MP3, FLAC, Ogg Vorbis, Opus and M4A")
        }
    }

    private fun size(n: Int, sync: Boolean = true) =
        ByteArray(4) { i ->
            ((n ushr ((3 - i) * (if (sync) 7 else 8))) and (if (sync) 127 else 255)).toByte()
        }

    private fun id3(src: BufferedInputStream, out: OutputStream) {
        src.mark(10)
        val head = src.bytes(10)
        var version = 4
        val frames =
            if (head.ascii(0, 3) == "ID3") {
                version = head[3].toInt()
                require(head[5].toInt() == 0 && version in 3..4) {
                    "Unsupported extended or unsynchronized ID3 tag"
                }
                frames(src.bytes(head.intAt(6, 4, 7)), version, 0)
            } else {
                src.reset()
                require(head[0].toInt() == -1 && head[1].toInt() and 224 == 224) {
                    "Invalid MP3 header"
                }
                emptyList()
            }
        val replace = changes.keys.map { id3Names.getValue(it) }.toMutableSet()
        if ("DATE" in changes) replace += "TYER"
        if ("LYRICS" in changes) replace += "SYLT"
        if (cover != null) replace += "APIC"
        val body = ByteArrayOutputStream()
        fun frame(id: String, payload: ByteArray, flags: Int = 0) {
            body.write(id.toByteArray())
            body.write(size(payload.size, version == 4))
            body.write(flags ushr 8)
            body.write(flags)
            body.write(payload)
        }
        frames.filterNot { it.id in replace }.forEach { frame(it.id, it.body, it.flags) }
        changes
            .filterValues { it.isNotBlank() }
            .forEach { (key, value) ->
                val id = if (key == "DATE" && version == 3) "TYER" else id3Names.getValue(key)
                val prefix =
                    if (id == "USLT")
                        byteArrayOf(1) + "eng".toByteArray() + byteArrayOf(-2, -1, 0, 0)
                    else byteArrayOf(1)
                frame(id, prefix + value.toByteArray(Charsets.UTF_16))
            }
        cover?.let {
            frame(
                "APIC",
                byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + it.jpeg,
            )
        }
        require(body.size() <= LIMIT)
        out.write("ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0) + size(body.size()))
        body.writeTo(out)
        src.copyTo(out)
    }

    private fun commentBody(original: List<String>, ogg: Boolean): ByteArray {
        val replace = changes.keys.toMutableSet()
        if ("LYRICS" in changes) replace.add("UNSYNCEDLYRICS")
        if ("ALBUMARTIST" in changes) replace.add("ALBUM ARTIST")
        if (cover != null)
            replace.addAll(listOf("METADATA_BLOCK_PICTURE", "COVERART", "COVERARTMIME"))
        val fields =
            original.filterNot { it.substringBefore('=').uppercase() in replace }.toMutableList()
        changes.filterValues { it.isNotBlank() }.forEach { (k, v) -> fields += "$k=$v" }
        if (ogg && cover != null)
            fields +=
                "METADATA_BLOCK_PICTURE=" + Base64.getEncoder().encodeToString(cover.picture())
        val output = ByteArrayOutputStream()
        fun le(int: Int) {
            output.write(size(int, false).reversedArray())
        }
        fun field(s: String) {
            val bytes = s.toByteArray()
            le(bytes.size)
            output.write(bytes)
        }
        field("Echo")
        le(fields.size)
        fields.forEach(::field)
        return output.toByteArray()
    }

    private fun flac(src: InputStream, out: OutputStream) {
        require(src.bytes(4).ascii(0, 4) == "fLaC") { "Invalid FLAC stream" }
        out.write("fLaC".toByteArray())
        fun block(type: Int, bytes: ByteArray, last: Boolean = false) {
            require(bytes.size <= 0xffffff)
            out.write(type or if (last) 128 else 0)
            out.write(size(bytes.size, false), 1, 3)
            out.write(bytes)
        }
        var original = emptyList<String>()
        var first = true
        do {
            val flag = src.read()
            val type = flag and 127
            require(flag >= 0 && (!first || type == 0))
            first = false
            val data = src.bytes(src.bytes(3).intAt(0, 3))
            when (type) {
                4 -> original = comments(data)
                6 -> if (cover == null || data.intAt(0, 4) != 3) block(6, data)
                1 -> Unit
                else -> block(type, data)
            }
        } while (flag and 128 == 0)
        cover?.let { block(6, it.picture()) }
        block(4, commentBody(original, false), true)
        src.copyTo(out)
    }

    private fun ogg(src: InputStream, out: OutputStream) {
        val first = requireNotNull(src.page())
        val serial = first.header.intAt(14, 4)
        val opus = first.payload.ascii(0, 8) == "OpusHead"
        require(opus || first.payload.ascii(1, 6) == "vorbis")
        var seq = 0
        fun emit(header: ByteArray, table: ByteArray, body: ByteArray) {
            require(header.intAt(14, 4) == serial) {
                "Chained Ogg streams cannot be safely retagged"
            }
            val h = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            h.putInt(18, seq++)
            h.putInt(22, 0)
            h.put(26, table.size.toByte())
            var crc = 0
            for (bytes in listOf(header, table, body)) for (b in bytes) {
                crc = (crc shl 8) xor crcTable[(crc ushr 24) xor (b.toInt() and 255)]
            }
            h.putInt(22, crc)
            out.write(header)
            out.write(table)
            out.write(body)
        }
        require(first.table.count { it.toInt() != -1 } == 1 && first.table.last().toInt() != -1)
        emit(first.header, first.table, first.payload)
        val packet = ByteArrayOutputStream()
        val headers = mutableListOf<ByteArray>()
        val count = if (opus) 1 else 2
        while (headers.size < count) {
            val page = requireNotNull(src.page())
            require(page.header.intAt(14, 4) == serial)
            page.packets(packet) { headers += it }
        }
        require(headers.size == count && packet.size() == 0) { "Audio shares the Ogg header page" }
        val old = headers.first()
        require(if (opus) old.ascii(0, 8) == "OpusTags" else old.ascii(0, 7) == "\u0003vorbis")
        val prefix = if (opus) 8 else 7
        headers[0] =
            old.copyOf(prefix) +
                commentBody(comments(old, prefix), true) +
                (if (opus) byteArrayOf() else byteArrayOf(1))
        for (data in headers) {
            require(data.size <= LIMIT)
            var cursor = 0
            do {
                val n = minOf(data.size - cursor, 255 * 255)
                val finished = n < 255 * 255
                val laces = ByteArray(n / 255 + (if (finished) 1 else 0)) { -1 }
                if (finished) laces[laces.lastIndex] = (n % 255).toByte()
                val h = first.header.copyOf()
                h[5] = if (cursor > 0) 1 else 0
                h.fill(if (finished) 0 else -1, 6, 14)
                emit(h, laces, data.copyOfRange(cursor, cursor + n))
                cursor += n
            } while (!finished)
        }
        while (true) {
            val page = src.page() ?: break
            emit(page.header, page.table, page.payload)
        }
    }

    companion object {
        private val crcTable =
            IntArray(256) {
                var n = it shl 24
                repeat(8) { n = if (n < 0) (n shl 1) xor 0x04c11db7 else n shl 1 }
                n
            }
    }
}
