package dev.echo.playback

import androidx.datastore.preferences.core.Preferences
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import dev.echo.data.local.*
import java.nio.ByteBuffer
import kotlin.math.*
import kotlinx.coroutines.flow.MutableStateFlow

data class Band(val hz: Double, val gain: Double, val q: Double, val type: String = "PK") {
    init {
        require(
            hz in 10.0..24000.0 &&
                gain in -30.0..30.0 &&
                q in .05..30.0 &&
                type in listOf("PK", "LS", "HS")
        ) {
            "Band values out of range"
        }
    }
}

data class Calibration(val bands: List<Band>, val preamp: Float? = null)

object Apo {
    private val filter =
        Regex(
            """(?i)^filter\s*\d*\s*:\s*on\s+(PK|PEQ|LSC?|HSC?)\s+fc\s+([\d.]+)\s*hz\s+gain\s+([+\-.\d]+)\s*db(?:\s+q\s+([\d.]+))?"""
        )

    fun read(text: String): Calibration {
        var preamp: Float? = null
        val bands = mutableListOf<Band>()
        for (line in text.lineSequence()) {
            val raw = line.substringBefore('#').trim().trimStart('\uFEFF')
            if (raw.startsWith("preamp:", true))
                preamp =
                    raw.substringAfter(':').trim().substringBefore(' ').toFloat().also {
                        require(it in -12f..12f) { "Preamp must be within ±12 dB" }
                    }
            if (
                raw.startsWith("filter", true) &&
                    !raw.substringAfter(':').trim().startsWith("OFF", true)
            ) {
                val (type, hz, g, q) =
                    requireNotNull(filter.find(raw)) {
                            "Unsupported filter. Use PK, LS or HS filters."
                        }
                        .destructured
                bands +=
                    Band(
                        hz.toDouble(),
                        g.toDouble(),
                        q.toDoubleOrNull() ?: .707,
                        type.uppercase().take(2).replace("PE", "PK"),
                    )
            }
            if (raw.startsWith("GraphicEQ:", true)) {
                val points =
                    raw.substringAfter(':')
                        .split(';')
                        .filter { it.isNotBlank() }
                        .map {
                            val pair = it.trim().split(Regex("""\s+"""))
                            pair.first().toDouble() to pair.last().toDouble()
                        }
                require(points.size in 2..512)
                points.forEachIndexed { i, p ->
                    val ratio =
                        points[min(i + 1, points.lastIndex)].first / points[max(0, i - 1)].first
                    val width = ln(ratio) / (if (i == 0 || i == points.lastIndex) 1 else 2)
                    bands +=
                        Band(p.first, p.second, (1.0 / (2 * sinh(width / 2))).coerceIn(.1, 30.0))
                }
            }
        }
        require(bands.size in 1..160) { "Choose an APO text profile with 1–160 filters" }
        return Calibration(bands, preamp)
    }

    fun encode(bands: List<Band>) =
        bands.joinToString("\n") {
            "Filter: ON " + it.type + " Fc " + it.hz + " Hz Gain " + it.gain + " dB Q " + it.q
        }
}

fun Preferences.filters() =
    runCatching { Apo.read(this[Keys.peq].orEmpty()).bands }
        .getOrElse { frequencies.map { Band(it.toDouble(), 0.0, 1.4) } }

/** RBJ biquad in transposed direct form II. Each channel has independent delay state. */
internal class Biquad(b: Band, rate: Int) {
    private val a = 10.0.pow(b.gain / 40)
    private val w = 2 * PI * min(b.hz, rate * .48) / rate
    private val c = cos(w)
    private val alpha = sin(w) / (2 * b.q)
    private val r = 2 * sqrt(a) * alpha
    private val u = a + 1
    private val v = a - 1
    private val raw =
        when (b.type) {
            "LS" ->
                doubleArrayOf(
                    a * (u - v * c + r),
                    2 * a * (v - u * c),
                    a * (u - v * c - r),
                    u + v * c + r,
                    -2 * (v + u * c),
                    u + v * c - r,
                )
            "HS" ->
                doubleArrayOf(
                    a * (u + v * c + r),
                    -2 * a * (v + u * c),
                    a * (u + v * c - r),
                    u - v * c + r,
                    2 * (v - u * c),
                    u - v * c - r,
                )
            else ->
                doubleArrayOf(
                    1 + alpha * a,
                    -2 * c,
                    1 - alpha * a,
                    1 + alpha / a,
                    -2 * c,
                    1 - alpha / a,
                )
        }
    private val k = DoubleArray(6) { raw[it] / raw[3] }
    private var z1 = 0.0
    private var z2 = 0.0

    fun sample(x: Double): Double {
        val y = k[0] * x + z1
        z1 = k[1] * x - k[4] * y + z2
        z2 = k[2] * x - k[5] * y
        return y
    }
}

internal data class Plan(
    val bands: List<Band> = emptyList(),
    val gain: Double = 1.0,
    val pan: Double = 0.0,
    val mono: Boolean = false,
    val feed: Double = 0.0,
    val limit: Boolean = false,
    val fft: Boolean = false,
    val meter: Boolean = false,
) {
    companion object {
        fun from(p: Preferences): Plan {
            val limit = p[Keys.limiter] == true
            val digital = limit || p[Keys.parametric] == true
            val filters =
                buildList {
                        if (p[Keys.parametric] == true) addAll(p.filters())
                        else if (limit)
                            p.levels().forEachIndexed { i, g ->
                                add(Band(frequencies[i].toDouble(), g.toDouble(), 1.4))
                            }
                        if (digital)
                            add(
                                Band(
                                    110.0,
                                    (p[Keys.bassBoost]
                                            ?: if (p[Keys.preset] == "Bass Boost") 350 else 0)
                                        .coerceIn(0, 1000) * .009,
                                    .707,
                                    "LS",
                                )
                            )
                    }
                    .filter { it.gain != 0.0 }
            return Plan(
                filters,
                if (digital)
                    10.0.pow(
                        ((p[Keys.preamp] ?: 0f).coerceIn(-12f, 12f) +
                            (p[Keys.loudness] ?: 0).coerceIn(0, 1000) / 100.0) / 20.0
                    )
                else 1.0,
                (p[Keys.balance] ?: 0).coerceIn(-100, 100) / 100.0,
                p[Keys.mono] == true,
                (p[Keys.crossfeed] ?: 0).coerceIn(0, 100) / 300.0,
                limit,
                p[Keys.spectrum] == true,
                p.motionEnabled() && (p[Keys.breathe] == true || p[Keys.party] == true),
            )
        }
    }
}

/** Windowed radix-2 FFT. No microphone or system mix access. */
internal class Spectrum {
    private val real = DoubleArray(512)
    private val im = DoubleArray(512)
    private val window = DoubleArray(512) { .5 - .5 * cos(2 * PI * it / 511) }
    private var cursor = 0

    fun push(value: Double): List<Float>? {
        if (cursor < 0) {
            cursor++
            return null
        }
        real[Integer.reverse(cursor) ushr 23] = value * window[cursor]
        if (++cursor < 512) return null
        cursor = -1024
        im.fill(0.0)
        var len = 2
        while (len <= 512) {
            for (j in 0 until len / 2) {
                val wr = cos(-2 * PI * j / len)
                val wi = sin(-2 * PI * j / len)
                for (i in j until 512 step len) {
                    val k = i + len / 2
                    val x = real[k] * wr - im[k] * wi
                    val y = real[k] * wi + im[k] * wr
                    real[k] = real[i] - x
                    im[k] = im[i] - y
                    real[i] += x
                    im[i] += y
                }
            }
            len *= 2
        }
        return List(32) { b ->
            val start = 1 + b * b / 4
            var peak = 0.0
            for (i in start until min(256, max(start + 1, 1 + (b + 1) * (b + 1) / 4))) peak =
                max(peak, hypot(real[i], im[i]))
            (ln(1 + peak * 2) / ln(257.0)).toFloat().coerceIn(0f, 1f)
        }
    }
}

internal class SignalBus {
    @Volatile var plan = Plan()
    val peaks = MutableStateFlow(0f)
    val bins = MutableStateFlow(emptyList<Float>())
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class SignalProcessor(private val bus: SignalBus) : BaseAudioProcessor() {
    private var running: Plan? = null
    private var filters = emptyArray<Array<Biquad>>()
    private var fft = Spectrum()
    private var left = 0.0
    private var right = 0.0
    private var envelope = 1.0
    private var peak = 0.0
    private var frames = 0

    override fun onConfigure(input: AudioFormat) =
        if (input.encoding == C.ENCODING_PCM_16BIT) input else AudioFormat.NOT_SET

    override fun onFlush() {
        running = null
        left = 0.0
        right = 0.0
        envelope = 1.0
        fft = Spectrum()
        peak = 0.0
        frames = 0
    }

    override fun queueInput(input: ByteBuffer) {
        // ExoPlayer may queue AudioProcessor.EMPTY_BUFFER. With nothing allocated yet the output
        // buffer is that same shared instance, and ByteBuffer.put throws on itself.
        if (!input.hasRemaining()) return
        val out = replaceOutputBuffer(input.remaining())
        val p = bus.plan
        val channels = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate
        if (running !== p) {
            filters = Array(channels) { p.bands.map { Biquad(it, rate) }.toTypedArray() }
            running = p
        }
        if (
            !p.meter &&
                !p.fft &&
                !p.limit &&
                p.bands.isEmpty() &&
                p.gain == 1.0 &&
                p.pan == 0.0 &&
                !p.mono &&
                p.feed == 0.0
        ) {
            out.put(input)
            out.flip()
            return
        }
        val alpha = 1 - exp(-2 * PI * 750 / rate)
        val release = 1 - exp(-1.0 / (rate * .075))
        val values = DoubleArray(channels)
        while (input.remaining() >= 2 * channels) {
            for (ch in values.indices) {
                var x = input.short / 32768.0 * p.gain
                for (filter in filters[ch]) x = filter.sample(x)
                values[ch] = x
            }
            if (channels >= 2) {
                val l = values[0]
                val r = values[1]
                left += alpha * (l - left)
                right += alpha * (r - right)
                values[0] =
                    (if (p.mono) (l + r) * .5 else l * (1 - p.feed) + right * p.feed) *
                        (1 - max(0.0, p.pan))
                values[1] =
                    (if (p.mono) (l + r) * .5 else r * (1 - p.feed) + left * p.feed) *
                        (1 + min(0.0, p.pan))
            }
            var high = 0.0
            for (x in values) high = max(high, abs(x))
            if (p.limit) envelope = min(envelope + (1 - envelope) * release, .965 / max(high, .001))
            else envelope = 1.0
            for (x in values) out.putShort(
                (x * envelope * 32768).coerceIn(-32768.0, 32767.0).toInt().toShort()
            )
            if (p.fft)
                fft.push((values[0] + values[min(1, channels - 1)]) * .5 * envelope)?.let {
                    bus.bins.value = it
                }
            if (p.meter) {
                peak = max(peak, high * envelope)
                if (++frames >= rate / 40) {
                    bus.peaks.value = peak.toFloat().coerceIn(0f, 1f)
                    peak = 0.0
                    frames = 0
                }
            }
        }
        out.flip()
    }
}
