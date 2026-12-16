package dev.echo.playback

import android.media.audiofx.*
import android.os.Build
import androidx.datastore.preferences.core.Preferences
import dev.echo.data.local.*
import kotlin.math.*

val frequencies = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
val presets =
    linkedMapOf(
        "Flat" to List(10) { 0 },
        "Bass Boost" to listOf(6, 6, 5, 3, 1, 0, 0, 0, 0, 0),
        "Treble Boost" to listOf(0, 0, 0, 0, 0, 1, 2, 4, 5, 6),
        "Vocal" to listOf(-4, -3, -2, 0, 2, 3, 4, 3, 1, 0),
        "Rock" to listOf(4, 5, 3, 0, -2, -2, 1, 3, 4, 5),
        "Electronic" to listOf(6, 5, 4, 1, 0, 1, -1, 2, 4, 5),
        "Jazz" to listOf(3, 3, 1, 2, -1, -1, 0, 2, 3, 4),
        "Classical" to listOf(3, 2, 2, 1, 0, 0, 0, 1, 2, 3),
        "Hip-hop" to listOf(5, 5, 3, 1, -1, 0, 1, 2, 3, 2),
    )

fun Preferences.levels(): List<Int> =
    presets[this[Keys.preset] ?: "Flat"]
        ?: this[Keys.bands]
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull()?.coerceIn(-12, 12) }
            ?.let { values ->
                when (values.size) {
                    10 -> values
                    7 ->
                        frequencies.map {
                            interpolate(
                                    listOf(60, 150, 400, 1000, 2500, 6000, 14000),
                                    values,
                                    it.toFloat(),
                                )
                                .roundToInt()
                        }
                    else -> null
                }
            }
        ?: presets.getValue("Flat")

private fun interpolate(hz: List<Int>, gains: List<Int>, freq: Float): Float {
    val hi = hz.indexOfFirst { it >= freq }
    if (hi < 0) return gains.last().toFloat()
    if (hi == 0) return gains.first().toFloat()
    val mix = ln(freq / hz[hi - 1]) / ln(hz[hi].toFloat() / hz[hi - 1])
    return gains[hi - 1] + mix * (gains[hi] - gains[hi - 1])
}

fun pitchRatio(semitones: Int) = 2.0.pow(semitones.coerceIn(-12, 12) / 12.0).toFloat()

fun gainDb(t: Track?, p: Preferences): Float {
    val replay =
        when (p[Keys.gain]) {
            "Album" -> t?.albumGain ?: t?.trackGain
            "Track" -> t?.trackGain ?: t?.albumGain
            else -> null
        }
    return ((replay ?: 0f) + (p[Keys.preamp] ?: 0f)).coerceIn(-48f, 12f)
}

// Effects belong to one AudioTrack session. A crossfade has two independent racks.
@Suppress("DEPRECATION")
class Effects {
    private val active = mutableListOf<AudioEffect>()
    private var last: Triple<Int, List<Int>, Float>? = null
    private var multiplier = 1f

    fun apply(id: Int, p: Preferences, t: Track?): Float {
        val db = gainDb(t, p)
        val levels = p.levels()
        val key = Triple(id, levels, db)
        if (last == key) return multiplier
        release()
        last = key
        multiplier = 10.0.pow(min(0f, db) / 20.0).toFloat()
        if (id <= 0 || (levels.all { it == 0 } && db <= 0)) return multiplier
        if (
            Build.VERSION.SDK_INT >= 28 &&
                runCatching {
                        val config =
                            DynamicsProcessing.Config.Builder(
                                    0,
                                    2,
                                    true,
                                    frequencies.size,
                                    false,
                                    0,
                                    false,
                                    0,
                                    true,
                                )
                                .setInputGainAllChannelsTo(max(db, 0f))
                                .build()
                        val dp = DynamicsProcessing(0, id, config)
                        active += dp
                        frequencies.forEachIndexed { i, f ->
                            dp.setPreEqBandAllChannelsTo(
                                i,
                                DynamicsProcessing.EqBand(true, f.toFloat(), levels[i].toFloat()),
                            )
                        }
                        dp.enabled = true
                        check(dp.enabled)
                    }
                    .isSuccess
        )
            return multiplier
        clear()
        runCatching {
            val eq = Equalizer(0, id)
            active += eq
            val range = eq.bandLevelRange
            repeat(eq.numberOfBands.toInt()) { i ->
                val freq = eq.getCenterFreq(i.toShort()) / 1000f
                val level = (interpolate(frequencies, levels, freq) + max(db, 0f)) * 100
                eq.setBandLevel(
                    i.toShort(),
                    level.toInt().coerceIn(range[0].toInt(), range[1].toInt()).toShort(),
                )
            }
            eq.enabled = true
        }
        if (p[Keys.preset] == "Bass Boost")
            runCatching {
                val bass = BassBoost(0, id)
                active += bass
                if (bass.strengthSupported) bass.setStrength(350)
                bass.enabled = true
            }
        if (p[Keys.preset] == "Electronic")
            runCatching {
                val widen = Virtualizer(0, id)
                active += widen
                if (widen.strengthSupported) widen.setStrength(200)
                widen.enabled = true
            }
        return multiplier
    }

    private fun clear() {
        active.forEach { runCatching { it.release() } }
        active.clear()
    }

    fun release() {
        clear()
        last = null
    }
}
