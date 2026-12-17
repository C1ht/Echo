package dev.echo.data.local

import android.content.Context
import android.media.*
import android.net.Uri
import android.util.LruCache
import java.nio.*
import kotlin.math.*
import kotlinx.coroutines.*

/** Reduce decoded PCM to time-aligned peaks without retaining decoded audio. */
internal class Peaks(private val durationUs: Long, count: Int = 192) {
    private val bins = FloatArray(count)

    fun accept(buffer: ByteBuffer, startUs: Long, rate: Int, channels: Int, encoding: Int) {
        buffer.order(ByteOrder.nativeOrder())
        val bytes =
            when (encoding) {
                AudioFormat.ENCODING_PCM_FLOAT,
                AudioFormat.ENCODING_PCM_32BIT -> 4
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
                AudioFormat.ENCODING_PCM_8BIT -> 1
                else -> 2
            }
        val step = bytes * channels
        require(step > 0 && rate > 0 && durationUs > 0)
        var frame = 0
        while (buffer.remaining() >= step) {
            val us = startUs + frame * 1000000L / rate
            val index = (us * bins.size / durationUs).toInt().coerceIn(bins.indices)
            var peak = bins[index]
            repeat(channels) {
                val sample =
                    when (encoding) {
                        AudioFormat.ENCODING_PCM_FLOAT -> buffer.float
                        AudioFormat.ENCODING_PCM_32BIT -> buffer.int / 2147483648f
                        AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                            buffer.get()
                            buffer.short / 32768f
                        }
                        AudioFormat.ENCODING_PCM_8BIT ->
                            ((buffer.get().toInt() and 255) - 128) / 128f
                        else -> buffer.short / 32768f
                    }
                peak = max(peak, abs(sample))
            }
            bins[index] = peak
            frame++
        }
    }

    fun normalized(): FloatArray {
        val max = (bins.maxOrNull() ?: 0f).coerceAtLeast(.001f)
        return FloatArray(bins.size) { sqrt(bins[it] / max) }
    }
}

internal fun encodePeaks(peaks: FloatArray): ByteArray =
    ByteBuffer.allocate(peaks.size * 4)
        .order(ByteOrder.LITTLE_ENDIAN)
        .apply { peaks.forEach(::putFloat) }
        .array()

internal fun decodePeaks(bytes: ByteArray): FloatArray? {
    if (bytes.isEmpty() || bytes.size % 4 != 0) return null
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    return FloatArray(bytes.size / 4) { buffer.float }
}

object Waveform {
    fun clear() {
        cache.evictAll()
    }

    private val cache = LruCache<String, FloatArray>(48)
    private val pool = Dispatchers.IO.limitedParallelism(1)

    suspend fun load(context: Context, track: Track, store: LibraryDao? = null): FloatArray? =
        withContext(pool) {
            val key = track.uri + "|" + track.stamp
            cache.get(key)?.let {
                return@withContext it
            }
            store?.let { dao ->
                runCatching { dao.peaks(key) }
                    .getOrNull()
                    ?.let(::decodePeaks)
                    ?.let {
                        cache.put(key, it)
                        return@withContext it
                    }
            }
            val source = MediaExtractor()
            try {
                source.setDataSource(context, Uri.parse(track.uri), null)
                val index =
                    (0 until source.trackCount).first {
                        source
                            .getTrackFormat(it)
                            .getString(MediaFormat.KEY_MIME)
                            ?.startsWith("audio/") == true
                    }
                source.selectTrack(index)
                val format = source.getTrackFormat(index)
                val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
                val baseUs = (track.cueStart ?: 0) * 1000
                if (baseUs > 0) source.seekTo(baseUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val duration =
                    if (track.cueStart != null) track.duration * 1000
                    else if (format.containsKey(MediaFormat.KEY_DURATION))
                        format.getLong(MediaFormat.KEY_DURATION)
                    else track.duration * 1000
                require(duration > 0)
                val peaks = Peaks(duration)
                val codec = if (mime == "audio/raw") null else MediaCodec.createDecoderByType(mime)
                try {
                    codec?.configure(format, null, null, 0)
                    codec?.start()
                    val raw = if (codec == null) ByteBuffer.allocateDirect(1024 * 1024) else null
                    val info = MediaCodec.BufferInfo()
                    var output = format
                    var ended = false
                    var received = false
                    var stalled = 0
                    // Bound work for long-form recordings by decoding one short window per bin.
                    val sparse = duration > 600_000_000L
                    var window = 0
                    while (true) {
                        ensureActive()
                        check(stalled++ < 500)
                        if (!ended) {
                            val i = codec?.dequeueInputBuffer(5000) ?: 0
                            if (i >= 0) {
                                val input = raw ?: requireNotNull(codec?.getInputBuffer(i))
                                input.clear()
                                val time = source.sampleTime
                                val n = source.readSampleData(input, 0)
                                ended = n < 0
                                if (codec != null)
                                    codec.queueInputBuffer(
                                        i,
                                        0,
                                        max(0, n),
                                        time.coerceAtLeast(0),
                                        if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0,
                                    )
                                else if (ended) break else info.set(0, n, time, 0)
                                if (!ended) source.advance()
                                stalled = 0
                            }
                        }
                        val i = codec?.dequeueOutputBuffer(info, 5000) ?: 0
                        if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)
                            output = requireNotNull(codec).outputFormat
                        if (i < 0) continue
                        stalled = 0
                        val pts = info.presentationTimeUs - baseUs
                        if (pts >= duration) {
                            codec?.releaseOutputBuffer(i, false)
                            break
                        }
                        if (info.size > 0 && pts >= 0) {
                            val data = raw ?: requireNotNull(codec?.getOutputBuffer(i))
                            data.position(info.offset)
                            data.limit(info.offset + info.size)
                            peaks.accept(
                                data,
                                pts,
                                output.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                                output.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                                if (output.containsKey(MediaFormat.KEY_PCM_ENCODING))
                                    output.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                else AudioFormat.ENCODING_PCM_16BIT,
                            )
                            received = true
                        }
                        codec?.releaseOutputBuffer(i, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        if (sparse && pts >= duration * window / 192 + 180000L) {
                            if (++window >= 192) break
                            source.seekTo(
                                baseUs + duration * window / 192,
                                MediaExtractor.SEEK_TO_PREVIOUS_SYNC,
                            )
                            codec?.flush()
                            ended = false
                        }
                    }
                    check(received)
                    peaks.normalized().also {
                        cache.put(key, it)
                        store?.let { dao ->
                            runCatching { dao.savePeaks(WaveformCache(key, encodePeaks(it))) }
                        }
                    }
                } finally {
                    codec?.release()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } finally {
                source.release()
            }
        }
}
