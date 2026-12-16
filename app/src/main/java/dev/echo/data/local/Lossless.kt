package dev.echo.data.local

import java.io.DataInputStream
import java.io.InputStream

// MP4 media data may precede the movie atom. Skip it without buffering the audio.
fun Headers.probeContainer(input: InputStream) {
    val s = DataInputStream(input.buffered())
    val start = s.bytes(8)
    if (start.ascii(0, 4) == "RIFF") {
        if (s.bytes(4).ascii(0, 4) != "WAVE") return
        while (true) {
            val type = s.bytes(4).ascii(0, 4)
            val length = Integer.reverseBytes(s.readInt())
            if (type == "fmt " && length >= 16) {
                val fmt = s.bytes(16)
                rate = Integer.reverseBytes(fmt.intAt(4, 4))
                bits = fmt[14].toInt() and 255
                codec = "WAV"
                return
            }
            if (length < 0 || length > LIMIT) return
            s.skipBytes(length + length % 2)
        }
    }
    if (start.ascii(4, 4) != "ftyp") return
    var count = start.intAt(0, 4).toLong() - 8
    while (count >= 0) {
        while (count > 0) {
            val skipped = s.skip(count)
            if (skipped <= 0) return
            count -= skipped
        }
        val size = s.readInt().toLong() and 0xffffffffL
        val type = s.bytes(4).ascii(0, 4)
        count = if (size == 1L) s.readLong() - 16 else size - 8
        if (type == "moov") {
            if (count !in 0L..LIMIT.toLong()) return
            val movie = s.bytes(count.toInt())
            for (i in 4 until movie.size - 31) {
                if (
                    movie[i] != 97.toByte() ||
                        movie.ascii(i, 4) != "alac" ||
                        movie.intAt(i - 4, 4) != 36
                )
                    continue
                val depth = movie[i + 13].toInt() and 255
                val frequency = movie.intAt(i + 28, 4)
                if (depth in 8..32 && frequency in 8000..768000) {
                    bits = depth
                    rate = frequency
                    codec = "ALAC"
                    return
                }
            }
            return
        }
    }
}
