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
 * walked by seeking, because moov often sits after a large mdat. Without chpl, [Chapters.read]
 * falls back to a QuickTime chapter track ([quickTimeChapters]).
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

/**
 * A QuickTime chapter sample: a 2-byte big-endian length, then the title in UTF-8, or UTF-16 when
 * it starts with a byte order mark. Anything after the title (such as an `encd` box) is ignored.
 */
fun quickTimeTitle(sample: ByteArray): String {
    if (sample.size < 2) return ""
    val length = sample.intAt(0, 2).coerceAtMost(sample.size - 2)
    val text = sample.copyOfRange(2, 2 + length)
    return when {
        text.size >= 2 && text[0] == 0xFE.toByte() && text[1] == 0xFF.toByte() ->
            String(text, 2, text.size - 2, Charsets.UTF_16BE)
        text.size >= 2 && text[0] == 0xFF.toByte() && text[1] == 0xFE.toByte() ->
            String(text, 2, text.size - 2, Charsets.UTF_16LE)
        else -> String(text, Charsets.UTF_8)
    }.trim()
}

/**
 * File offsets of each sample, from the chunk offsets (stco/co64), the sample-to-chunk runs
 * (stsc: first chunk, 1-based, and samples per chunk) and the sample sizes (stsz).
 */
fun sampleOffsets(chunks: LongArray, runs: List<Pair<Long, Long>>, sizes: LongArray): LongArray {
    val out = LongArray(sizes.size)
    var sample = 0
    var run = -1
    for (chunk in chunks.indices) {
        while (run + 1 < runs.size && runs[run + 1].first <= chunk + 1) run++
        if (run < 0) continue
        var offset = chunks[chunk]
        for (i in 0L until runs[run].second) {
            if (sample >= sizes.size) return out
            out[sample] = offset
            offset += sizes[sample++]
        }
    }
    return out.copyOf(sample)
}

/** Start of each sample in ms, from the time-to-sample runs (stts: count, delta) in [scale]. */
fun sampleStarts(runs: List<Pair<Long, Long>>, scale: Long, count: Int): LongArray {
    val out = LongArray(count)
    var ticks = 0L
    var sample = 0
    for ((n, delta) in runs) for (i in 0L until n) {
        if (sample >= count) return out
        out[sample++] = ticks * 1000 / scale
        ticks += delta
    }
    return out.copyOf(sample)
}

private const val MAX_TABLE = 1 shl 20
private const val MAX_CHAPTERS = 4096

private class Box(val type: String, val start: Long, val size: Long)

private fun SeekableByteChannel.bytes(at: Long, length: Long): ByteArray {
    require(length in 0..MAX_TABLE && at >= 0 && at + length <= size()) { "Bad box" }
    val buffer = ByteBuffer.allocate(length.toInt())
    position(at)
    while (buffer.hasRemaining() && read(buffer) > 0) Unit
    require(!buffer.hasRemaining()) { "Short read" }
    return buffer.array()
}

/** The boxes directly inside the payload from [from] to [to]. */
private fun SeekableByteChannel.boxes(from: Long, to: Long): List<Box> = buildList {
    var pos = from
    while (pos + 8 <= to && size < MAX_CHAPTERS) {
        val head = bytes(pos, minOf(16, to - pos))
        var length = head.intAt(0, 4).toLong() and 0xffffffffL
        var header = 8L
        if (length == 1L && head.size >= 16) {
            length = ByteBuffer.wrap(head, 8, 8).long
            header = 16
        } else if (length == 0L) length = to - pos
        if (length < header || pos + length > to) break
        add(Box(head.ascii(4, 4), pos + header, length - header))
        pos += length
    }
}

private fun SeekableByteChannel.child(parent: Box?, vararg path: String): Box? =
    path.fold(parent) { box, type ->
        box?.let { boxes(it.start, it.start + it.size).firstOrNull { b -> b.type == type } }
    }

private fun SeekableByteChannel.payload(box: Box?): ByteArray? =
    box?.let { bytes(it.start, it.size) }

/** Full-box tables: a version and flags word, a count, then fixed-width entries. */
private fun ByteArray.entries(width: Int, at: Int = 4): List<ByteArray> {
    val n = (intAt(at, 4).toLong() and 0xffffffffL).coerceAtMost((size - at - 4L) / width)
    return List(n.toInt()) { copyOfRange(at + 4 + it * width, at + 4 + (it + 1) * width) }
}

private fun ByteArray.u32(at: Int) = intAt(at, 4).toLong() and 0xffffffffL

/**
 * QuickTime chapter track, which Apple and podcast tools write instead of (or as well as) Nero
 * chapters: a text track named in another track's `tref/chap`, one title sample per chapter.
 * Only the tables and the title samples are read, never the audio.
 */
fun quickTimeChapters(channel: SeekableByteChannel): List<Chapter> {
    val moov =
        channel.boxes(0, channel.size()).firstOrNull { it.type == "moov" }
            ?: return emptyList()
    val traks = channel.boxes(moov.start, moov.start + moov.size).filter { it.type == "trak" }
    fun id(trak: Box): Long? {
        val tkhd = channel.payload(channel.child(trak, "tkhd")) ?: return null
        val at = if (tkhd[0].toInt() == 1) 20 else 12
        return if (tkhd.size >= at + 4) tkhd.u32(at) else null
    }
    val wanted =
        traks.flatMap { trak ->
            channel.child(trak, "tref")?.let { tref ->
                channel.boxes(tref.start, tref.start + tref.size)
                    .filter { it.type == "chap" }
                    .flatMap { chap ->
                        val ids = channel.bytes(chap.start, chap.size)
                        List(ids.size / 4) { ids.u32(it * 4) }
                    }
            }.orEmpty()
        }
    if (wanted.isEmpty()) return emptyList()
    val trak =
        traks.firstOrNull { trak ->
            id(trak) in wanted &&
                channel.payload(channel.child(trak, "mdia", "hdlr"))
                    ?.takeIf { it.size >= 12 }
                    ?.ascii(8, 4) in listOf("text", "sbtl")
        } ?: return emptyList()
    val mdhd = channel.payload(channel.child(trak, "mdia", "mdhd")) ?: return emptyList()
    val scale =
        mdhd.u32(if (mdhd[0].toInt() == 1) 20 else 12).takeIf { it > 0 } ?: return emptyList()
    val stbl = channel.child(trak, "mdia", "minf", "stbl") ?: return emptyList()
    fun table(type: String) = channel.payload(channel.child(stbl, type))
    val stsz = table("stsz") ?: return emptyList()
    val count = stsz.u32(8).coerceAtMost(MAX_CHAPTERS.toLong()).toInt()
    val fixed = stsz.u32(4)
    val sizes =
        if (fixed != 0L) LongArray(count) { fixed }
        else stsz.entries(4, 8).take(count).map { it.u32(0) }.toLongArray()
    val chunks =
        table("stco")?.entries(4)?.map { it.u32(0) }
            ?: table("co64")?.entries(8)?.map { ByteBuffer.wrap(it).long }
            ?: return emptyList()
    val runs = (table("stsc") ?: return emptyList()).entries(12).map { it.u32(0) to it.u32(4) }
    val stts = (table("stts") ?: return emptyList()).entries(8).map { it.u32(0) to it.u32(4) }
    val offsets = sampleOffsets(chunks.toLongArray(), runs, sizes)
    val starts = sampleStarts(stts, scale, offsets.size)
    return starts.indices
        .mapNotNull { i ->
            // The title is short: read its length prefix and at most a few hundred bytes.
            val length = minOf(sizes[i], 1026)
            if (length < 2 || offsets[i] + length > channel.size()) return@mapNotNull null
            val title = quickTimeTitle(channel.bytes(offsets[i], length))
            Chapter(starts[i], title.ifBlank { "Chapter ${i + 1}" })
        }
        .sortedBy { it.start }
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
            return seekable()
                ?.use { channel ->
                    mp4Chapters(channel).ifEmpty {
                        runCatching { quickTimeChapters(channel) }.getOrNull()
                    }
                }
                .orEmpty()
        val headers = Headers()
        open().use(headers::read)
        return headers.chapters.sortedBy { it.start }.ifEmpty { vorbisChapters(headers.tags) }
    }
}
