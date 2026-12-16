package dev.echo.data.local

import java.io.*
import java.nio.ByteBuffer
import java.util.Base64

/**
 * Read attached pictures without decoding the music. Walk only metadata, never scan audio for
 * signatures.
 */
internal object CoverTags {
    fun read(stream: InputStream): ByteArray? {
        val input = stream.buffered(32768)
        input.mark(12)
        val head = input.bytes(8)
        input.reset()
        return when {
            head.ascii(0, 4) == "OggS" -> ogg(input)
            head.ascii(0, 4) == "fLaC" -> flac(input)
            head.ascii(0, 3) == "ID3" -> id3(input)
            head.ascii(4, 4) in listOf("ftyp", "free", "moov", "wide") ->
                atoms(DataInputStream(input), Long.MAX_VALUE, 0)
            else -> null
        }
    }

    private fun InputStream.advance(length: Long) {
        require(length >= 0)
        var left = length
        while (left > 0) {
            val n = skip(left)
            if (n > 0) left -= n
            else {
                if (read() < 0) throw EOFException()
                left--
            }
        }
    }

    // M4A covr is often after a large mdat. Skip the audio and respect 64-bit box sizes.
    private fun atoms(src: DataInputStream, length: Long, depth: Int): ByteArray? {
        require(depth <= 8)
        var remaining = length
        repeat(4096) {
            if (remaining < 8) return null
            val size = src.readInt().toLong() and 0xffffffffL
            val name = src.bytes(4).ascii(0, 4)
            val bytes =
                when (size) {
                    0L -> remaining
                    1L -> src.readLong()
                    else -> size
                }
            val header = if (size == 1L) 16 else 8
            require(bytes in header.toLong()..remaining)
            val payload = bytes - header
            remaining -= bytes
            when (name) {
                "moov",
                "udta",
                "meta",
                "ilst",
                "covr" -> {
                    val prefix = if (name == "meta") 4L else 0L
                    require(payload >= prefix)
                    src.advance(prefix)
                    atoms(src, payload - prefix, depth + 1)?.let {
                        return it
                    }
                }
                "data" -> {
                    if (depth >= 4 && payload in 9L..LIMIT.toLong()) {
                        val type = src.readInt()
                        src.readInt()
                        if (type in listOf(0, 13, 14, 27)) return src.bytes(payload.toInt() - 8)
                        src.advance(payload - 8)
                    } else src.advance(payload)
                }
                else -> src.advance(payload)
            }
        }
        throw IOException("Too many metadata boxes")
    }

    private fun picture(bytes: ByteArray): ByteArray {
        val b = ByteBuffer.wrap(bytes)
        b.int
        repeat(2) {
            val length = b.int
            require(length in 0..b.remaining())
            b.position(b.position() + length)
        }
        b.position(b.position() + 16)
        return b.block()
    }

    private fun flac(input: InputStream): ByteArray? {
        input.advance(4)
        var other: ByteArray? = null
        repeat(256) {
            val header = input.bytes(4)
            val n = header.intAt(1, 3)
            if (header[0].toInt() and 127 == 6) {
                val data = input.bytes(n)
                val image = runCatching { picture(data) }.getOrNull()
                if (image != null) {
                    if (data.intAt(0, 4) == 3) return image
                    if (other == null) other = image
                }
            } else input.advance(n.toLong())
            if (header[0] < 0) return other
        }
        return other
    }

    private fun ogg(input: InputStream): ByteArray? {
        val partial = ByteArrayOutputStream()
        var tags: ByteArray? = null
        var packets = 0
        while (tags == null && packets < 4) {
            val page = input.page() ?: break
            page.packets(partial) { packet ->
                packets++
                if (
                    (packet.size >= 8 && packet.ascii(0, 8) == "OpusTags") ||
                        (packet.size >= 7 && packet.ascii(0, 7) == "\u0003vorbis")
                )
                    tags = packet
            }
        }
        val data = tags ?: return null
        var other: ByteArray? = null
        for (field in comments(data, if (data[0].toInt() == 3) 7 else 8)) {
            val name = field.substringBefore('=').uppercase()
            if (name != "METADATA_BLOCK_PICTURE" && name != "COVERART") continue
            val blob =
                runCatching { Base64.getMimeDecoder().decode(field.substringAfter('=')) }
                    .getOrNull() ?: continue
            if (name == "COVERART") other = blob
            else {
                val image = runCatching { picture(blob) }.getOrNull() ?: continue
                if (blob.intAt(0, 4) == 3) return image
                if (other == null) other = image
            }
        }
        return other
    }

    private fun id3(input: InputStream): ByteArray? {
        val header = input.bytes(10)
        val version = header[3].toInt()
        val flags = header[5].toInt()
        val data = input.bytes(header.intAt(6, 4, 7))
        var other: ByteArray? = null
        for (frame in frames(data, version, flags)) {
            if (frame.id != "APIC") continue
            val b = frame.body
            val type = ((1 until b.size).firstOrNull { b[it].toInt() == 0 } ?: continue) + 1
            if (type !in 2 until b.size) continue
            val step = if (b[0].toInt() in 1..2) 2 else 1
            var p = type + 1
            while (p + step <= b.size && b.intAt(p, step) != 0) p += step
            if (p + step >= b.size) continue
            val image = b.copyOfRange(p + step, b.size)
            if (b[type].toInt() == 3) return image
            if (other == null) other = image
        }
        return other
    }
}
