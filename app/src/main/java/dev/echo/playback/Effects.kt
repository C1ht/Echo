package dev.echo.playback

import android.media.audiofx.*
import android.os.Build
import androidx.datastore.preferences.core.Preferences
import dev.echo.data.local.*
import kotlin.math.*

val frequencies = listOf(60, 150, 400, 1000, 2500, 6000, 14000)
val presets =
    linkedMapOf(
        "Flat" to List(7) { 0 },
        "Bass Boost" to listOf(6, 5, 2, 0, 0, 0, 0),
        "Treble Boost" to listOf(0, 0, 0, 1, 3, 5, 6),
        "Vocal" to listOf(-3, -2, 1, 3, 4, 2, 0),
        "Rock" to listOf(5, 3, -1, -2, 1, 4, 5),
        "Electronic" to listOf(6, 4, 0, 1, -1, 3, 5),
    )

fun Preferences.levels(): List<Int> =
    presets[this[Keys.preset] ?: "Flat"]
        ?: this[Keys.bands]
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull()?.coerceIn(-12, 12) }
            ?.takeIf { it.size == 7 }
        ?: presets.getValue("Flat")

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
                                    7,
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
                val band = frequencies.indices.minBy { abs(ln(freq / frequencies[it])) }
                val level = (levels[band] + max(db, 0f)) * 100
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
