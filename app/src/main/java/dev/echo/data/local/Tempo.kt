package dev.echo.data.local

import kotlin.math.*

/** Tempo and loudness of a stretch of audio. [bpm] is null when no steady pulse was found. */
data class Pulse(val bpm: Float?, val energy: Float)

/**
 * Offline tempo and energy estimation on mono PCM floats in -1..1. Everything here is pure so it
 * can be tested with synthetic signals; decoding lives in [Analyzer].
 */
object Tempo {
    /** Rate the analysis works at. Higher source rates are averaged down by an integer factor. */
    const val RATE = 11025
    private const val HOP = 64
    private const val SIZE = 256
    private const val SLOWEST = 60f
    private const val FASTEST = 200f

    fun factor(rate: Int) = max(1, (rate / RATE.toFloat()).roundToInt())

    /** Average interleaved frames to one channel. */
    fun mono(samples: FloatArray, channels: Int): FloatArray {
        if (channels <= 1) return samples
        return FloatArray(samples.size / channels) { i ->
            var sum = 0f
            for (c in 0 until channels) sum += samples[i * channels + c]
            sum / channels
        }
    }

    /** Boxcar decimation: cheap, and enough of a low-pass for onset detection. */
    fun decimate(samples: FloatArray, factor: Int): FloatArray {
        if (factor <= 1) return samples
        return FloatArray(samples.size / factor) { i ->
            var sum = 0f
            for (j in 0 until factor) sum += samples[i * factor + j]
            sum / factor
        }
    }

    /** RMS level in dBFS; -120 for silence. */
    fun loudness(samples: FloatArray): Float {
        if (samples.isEmpty()) return -120f
        var sum = 0.0
        for (s in samples) sum += s * s
        val rms = sqrt(sum / samples.size)
        return if (rms < 1e-6) -120f else (20 * log10(rms)).toFloat()
    }

    /** Fixed loudness map: -32 dBFS RMS (quiet acoustic) is 0, -8 dBFS (loud master) is 1. */
    fun energy(samples: FloatArray) = ((loudness(samples) + 32f) / 24f).coerceIn(0f, 1f)

    fun frameRate(rate: Int) = rate.toFloat() / HOP

    /** Log-compressed spectral flux, one value per [HOP] samples. */
    fun onsets(samples: FloatArray): FloatArray {
        val frames = (samples.size - SIZE) / HOP + 1
        if (frames < 2) return FloatArray(0)
        val window = FloatArray(SIZE) { (.5 - .5 * cos(2 * PI * it / SIZE)).toFloat() }
        val re = FloatArray(SIZE)
        val im = FloatArray(SIZE)
        val previous = FloatArray(SIZE / 2)
        val flux = FloatArray(frames)
        for (f in 0 until frames) {
            val start = f * HOP
            for (i in 0 until SIZE) {
                re[i] = samples[start + i] * window[i]
                im[i] = 0f
            }
            fft(re, im)
            var sum = 0f
            for (k in 1 until SIZE / 2) {
                val magnitude = ln(1f + 100f * sqrt(re[k] * re[k] + im[k] * im[k]))
                if (f > 0) sum += max(0f, magnitude - previous[k])
                previous[k] = magnitude
            }
            flux[f] = sum
        }
        // Remove the slowly varying part so the autocorrelation sees beats, not loudness.
        val half = 16
        val prefix = DoubleArray(frames + 1)
        for (i in 0 until frames) prefix[i + 1] = prefix[i] + flux[i]
        return FloatArray(frames) { i ->
            val a = max(0, i - half)
            val b = min(frames, i + half + 1)
            max(0f, flux[i] - ((prefix[b] - prefix[a]) / (b - a)).toFloat())
        }
    }

    /**
     * Strongest periodicity of an onset envelope between 60 and 200 BPM, folded into 70..180.
     * A mild preference for tempos near 120 breaks ties between a tempo and its half.
     */
    fun bpm(envelope: FloatArray, fps: Float): Float? {
        val n = envelope.size
        val shortest = floor(60f * fps / FASTEST).toInt().coerceAtLeast(2)
        val longest = ceil(60f * fps / SLOWEST).toInt()
        if (n < longest * 3) return null
        val mean = envelope.average().toFloat()
        val e = FloatArray(n) { envelope[it] - mean }
        var zero = 0.0
        for (v in e) zero += v * v
        zero /= n
        if (zero < 1e-9) return null
        val ac = DoubleArray(longest + 2)
        for (lag in shortest - 1..longest + 1) {
            var sum = 0.0
            for (i in 0 until n - lag) sum += e[i] * e[i + lag]
            ac[lag] = sum / (n - lag)
        }
        var best = -1
        var score = Double.NEGATIVE_INFINITY
        for (lag in shortest..longest) {
            val tempo = 60.0 * fps / lag
            if (tempo < SLOWEST || tempo > FASTEST) continue
            val octaves = ln(tempo / 120.0) / ln(2.0)
            val weighted = ac[lag] * exp(-.5 * octaves * octaves)
            if (weighted > score) {
                score = weighted
                best = lag
            }
        }
        if (best < 0 || ac[best] / zero < .1) return null
        val a = ac[best - 1]
        val b = ac[best]
        val c = ac[best + 1]
        val bend = a - 2 * b + c
        val shift = if (bend < 0) (.5 * (a - c) / bend).coerceIn(-.5, .5) else 0.0
        var tempo = (60.0 * fps / (best + shift)).toFloat()
        while (tempo < 70f) tempo *= 2
        while (tempo > 180f) tempo /= 2
        return tempo
    }

    /** Full estimate for mono samples at [rate] Hz. */
    fun analyze(samples: FloatArray, rate: Int): Pulse {
        val factor = factor(rate)
        val reduced = decimate(samples, factor)
        val energy = energy(reduced)
        if (loudness(reduced) < -60f) return Pulse(null, energy)
        return Pulse(bpm(onsets(reduced), frameRate(rate / factor)), energy)
    }

    /** In-place iterative radix-2 FFT; sizes must be powers of two. */
    internal fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                var t = re[i]
                re[i] = re[j]
                re[j] = t
                t = im[i]
                im[i] = im[j]
                im[j] = t
            }
        }
        var length = 2
        while (length <= n) {
            val angle = -2 * PI / length
            val wr = cos(angle).toFloat()
            val wi = sin(angle).toFloat()
            var start = 0
            while (start < n) {
                var cr = 1f
                var ci = 0f
                for (k in 0 until length / 2) {
                    val a = start + k
                    val b = a + length / 2
                    val xr = re[b] * cr - im[b] * ci
                    val xi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                    val next = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = next
                }
                start += length
            }
            length = length shl 1
        }
    }
}
