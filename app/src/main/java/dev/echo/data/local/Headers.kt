package dev.echo.data.local

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

const val LIMIT = 32 * 1024 * 1024

fun InputStream.bytes(n: Int): ByteArray =
    ByteArray(n.also { require(it in 0..LIMIT) }).also { DataInputStream(this).readFully(it) }

fun ByteArray.ascii(start: Int, n: Int) = String(this, start, n, Charsets.ISO_8859_1)

fun ByteArray.intAt(start: Int, n: Int, shift: Int = 8): Int =
    (start until start + n).fold(0) { a, i -> (a shl shift) or (this[i].toInt() and 255) }

fun ByteBuffer.block() = ByteArray(int.also { require(it in 0..remaining()) }).also { get(it) }

fun comments(data: ByteArray, offset: Int = 0): List<String> {
    val src = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).apply { position(offset) }
    src.block()
    return List(src.int.also { require(it in 0..100000) }) { src.block().toString(Charsets.UTF_8) }
}

data class Page(val header: ByteArray, val table: ByteArray, val payload: ByteArray) {
    fun packets(pending: ByteArrayOutputStream, receive: (ByteArray) -> Unit) {
        var index = 0
        for (byte in table) {
            val size = byte.toInt() and 255
            require(pending.size() + size <= LIMIT)
            pending.write(payload, index, size)
            index += size
            if (size < 255) {
                receive(pending.toByteArray())
                pending.reset()
            }
        }
    }
}

fun InputStream.page(): Page? {
    val first = read()
    if (first < 0) return null
    val h = byteArrayOf(first.toByte()) + bytes(26)
    require(h.ascii(0, 4) == "OggS")
    val t = bytes(h[26].toInt() and 255)
    return Page(h, t, bytes(t.sumOf { it.toInt() and 255 }))
}

data class Frame(val id: String, val body: ByteArray, val flags: Int = 0)

fun frames(data: ByteArray, version: Int, flags: Int): List<Frame> = buildList {
    require(version in 3..4)
    var index =
        if (flags and 64 == 0) 0
        else if (version == 4) data.intAt(0, 4, 7) else 4 + data.intAt(0, 4)
    while (index + 10 <= data.size && data[index] != 0.toByte()) {
        val n = data.intAt(index + 4, 4, if (version == 4) 7 else 8)
        require(n in 0..data.size - index - 10)
        add(
            Frame(
                data.ascii(index, 4),
                data.copyOfRange(index + 10, index + 10 + n),
                data.intAt(index + 8, 2),
            )
        )
        index += 10 + n
    }
}

fun Frame.strings(from: Int): List<String> {
    val encoding =
        listOf(Charsets.ISO_8859_1, Charsets.UTF_16, Charsets.UTF_16BE, Charsets.UTF_8)[
            body[0].toInt()]
    return String(body, from, body.size - from, encoding).trimEnd('\u0000').split('\u0000').map {
        it.trimStart('\uFEFF')
    }
}

class Headers {
    val tags = mutableMapOf<String, String>()
    var bits = 0
    var rate = 0
    var codec = ""
    var synced: ByteArray? = null
    val chapters = mutableListOf<Chapter>()

    fun gain(key: String) =
        tags["REPLAYGAIN_${key}_GAIN"]?.trim()?.substringBefore(' ')?.toFloatOrNull()?.takeIf {
            it.isFinite()
        }

    private fun collect(values: List<String>) {
        for (line in values) {
            val name = line.substringBefore('=').uppercase()
            if (name !in listOf("METADATA_BLOCK_PICTURE", "COVERART"))
                tags[name] = line.substringAfter('=')
        }
    }

    fun read(input: InputStream) {
        val s = input.buffered()
        s.mark(16)
        val magic = s.bytes(4).ascii(0, 4)
        when {
            magic == "fLaC" -> {
                codec = "FLAC"
                do {
                    val flag = s.read()
                    val size = s.bytes(3).intAt(0, 3)
                    when (flag and 127) {
                        0 -> {
                            val info = s.bytes(size)
                            rate = info.intAt(10, 3) ushr 4
                            bits = ((info.intAt(12, 2) ushr 4) and 31) + 1
                        }
                        4 -> collect(comments(s.bytes(size)))
                        else -> DataInputStream(s).skipBytes(size)
                    }
                } while (flag and 128 == 0)
            }
            magic == "OggS" -> {
                s.reset()
                val packet = ByteArrayOutputStream()
                var count = 0
                while (count < 2) (s.page() ?: break).packets(packet) {
                    if (count++ == 1) {
                        val opus = it.ascii(0, 8) == "OpusTags"
                        codec = if (opus) "OPUS" else "VORBIS"
                        collect(comments(it, if (opus) 8 else 7))
                    }
                }
            }
            magic.startsWith("ID3") -> {
                val rest = s.bytes(6)
                for (f in frames(s.bytes(rest.intAt(2, 4, 7)), magic[3].code, rest[1].toInt())) {
                    runCatching {
                        when (f.id) {
                            "TXXX" -> f.strings(1).let { tags[it.first().uppercase()] = it.last() }
                            "USLT" -> tags["LYRICS"] = f.strings(4).last()
                            "SYLT" -> synced = f.body
                            "CHAP" -> id3Chapter(f.body, magic[3].code)?.let(chapters::add)
                            else ->
                                id3Names.entries
                                    .firstOrNull { it.value == f.id }
                                    ?.let { tags[it.key] = f.strings(1).first() }
                        }
                    }
                }
            }
        }
    }
}
