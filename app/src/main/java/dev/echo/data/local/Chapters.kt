package dev.echo.data.local

import android.content.Context
import android.net.Uri
import android.util.LruCache
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A chapter start inside one file, in milliseconds. */
data class Chapter(val start: Long, val title: String)

/** ID3v2 CHAP frame body: element id, start and end in ms, byte offsets, then sub-frames (TIT2). */
fun id3Chapter(body: ByteArray, version: Int): Chapter? {
    val idEnd = body.indexOf(0.toByte())
    if (idEnd < 0 || idEnd + 17 > body.size) return null
    val start = body.intAt(idEnd + 1, 4).toLong() and 0xffffffffL
    val sub = body.copyOfRange(idEnd + 17, body.size)
    val title =
        runCatching { frames(sub, version, 0).firstOrNull { it.id == "TIT2" }?.strings(1)?.first() }
            .getOrNull()
            .orEmpty()
    return Chapter(start, title.ifBlank { body.ascii(0, idEnd) })
}

/** Vorbis comment chapters: CHAPTER001=00:01:30.500 and CHAPTER001NAME=Title. */
fun vorbisChapters(tags: Map<String, String>): List<Chapter> =
    tags.keys
        .mapNotNull { Regex("CHAPTER(\\d+)").matchEntire(it)?.groupValues?.get(1) }
        .mapNotNull { n ->
            val time = tags["CHAPTER$n"]?.trim() ?: return@mapNotNull null
            val parts = time.split(':')
            if (parts.size != 3) return@mapNotNull null
            val ms =
                runCatching {
                        (parts[0].toLong() * 3600 + parts[1].toLong() * 60) * 1000 +
                            (parts[2].toDouble() * 1000).toLong()
                    }
                    .getOrNull() ?: return@mapNotNull null
            Chapter(ms, tags["CHAPTER${n}NAME"].orEmpty().ifBlank { "Chapter ${n.toInt()}" })
        }
        .sortedBy { it.start }

/**
 * MP4 / M4A / M4B Nero chapters (moov/udta/chpl), which ffmpeg and so YTDLnis write. Boxes are
 * walked by seeking, because moov often sits after a large mdat.
 */
fun mp4Chapters(channel: SeekableByteChannel): List<Chapter> {
    val chpl = findBox(channel, 0, channel.size(), listOf("moov", "udta", "chpl")) ?: return emptyList()
    val data = ByteArray(chpl.second.toInt().coerceIn(0, 1 shl 20))
    val buffer = ByteBuffer.wrap(data)
    channel.position(chpl.first)
    while (buffer.hasRemaining() && channel.read(buffer) > 0) Unit
    var i = 0
    val version = data[i].toInt()
    i += 4
    if (version != 0) i += 4
    val count = data[i++].toInt() and 255
    return buildList {
        repeat(count) {
            if (i + 9 > data.size) return@buildList
            var units = 0L
            repeat(8) { units = (units shl 8) or (data[i++].toLong() and 255) }
            val length = data[i++].toInt() and 255
            if (i + length > data.size) return@buildList
            add(Chapter(units / 10_000, String(data, i, length, Charsets.UTF_8)))
            i += length
        }
    }.sortedBy { it.start }
}

/** Returns the payload start and length of the box at [path], or null. */
private fun findBox(
    channel: SeekableByteChannel,
    from: Long,
    to: Long,
    path: List<String>,
): Pair<Long, Long>? {
    var pos = from
    val header = ByteBuffer.allocate(16)
    while (pos + 8 <= to) {
        header.clear().limit(8)
        channel.position(pos)
        if (channel.read(header) < 8) return null
        var size = header.getInt(0).toLong() and 0xffffffffL
        val type = String(header.array(), 4, 4, Charsets.ISO_8859_1)
        var headerSize = 8L
        if (size == 1L) {
            header.clear().limit(8)
            if (channel.read(header) < 8) return null
            size = header.getLong(0)
            headerSize = 16
        } else if (size == 0L) size = to - pos
        if (size < headerSize || pos + size > to) return null
        if (type == path.first())
            return if (path.size == 1) (pos + headerSize) to (size - headerSize)
            else findBox(channel, pos + headerSize, pos + size, path.drop(1))
        pos += size
    }
    return null
}

/** Chapters for a file, read on demand when it plays (not during the library scan). */
object Chapters {
    private val cache = LruCache<String, List<Chapter>>(32)

    suspend fun load(context: Context, track: Track): List<Chapter> =
        withContext(Dispatchers.IO) {
            val key = track.uri + "|" + track.stamp
            cache.get(key)?.let {
                return@withContext it
            }
            val uri = Uri.parse(track.uri)
            val found =
                try {
                    read(
                        { requireNotNull(context.contentResolver.openInputStream(uri)) },
                        {
                            context.contentResolver.openFileDescriptor(uri, "r")?.let {
                                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).channel
                            }
                        },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            // Drop markers past the end and duplicates, and a lone chapter at 0 says nothing.
            val clean =
                found
                    .filter { track.duration <= 0 || it.start < track.duration }
                    .distinctBy { it.start }
                    .takeIf { it.size > 1 }
                    .orEmpty()
            cache.put(key, clean)
            clean
        }

    fun read(open: () -> InputStream, seekable: () -> SeekableByteChannel?): List<Chapter> {
        val magic =
            open().use { input ->
                val head = ByteArray(12)
                var n = 0
                while (n < head.size) {
                    val read = input.read(head, n, head.size - n)
                    if (read < 0) break
                    n += read
                }
                head.copyOf(n)
            }
        if (magic.size >= 8 && magic.ascii(4, 4) == "ftyp")
            return seekable()?.use(::mp4Chapters).orEmpty()
        val headers = Headers()
        open().use(headers::read)
        return headers.chapters.sortedBy { it.start }.ifEmpty { vorbisChapters(headers.tags) }
    }
}
