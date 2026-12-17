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
        // Cuts rumble and lifts the 1-4 kHz range where speech intelligibility lives.
        "Voice Boost" to listOf(-8, -6, -3, -1, 1, 3, 5, 4, 1, -1),
    )

/** Presets the user saved from the band sliders, as name to ten comma-separated gains. */
fun Preferences.userPresets(): Map<String, List<Int>> =
    runCatching {
            val json = org.json.JSONObject(this[Keys.userEq] ?: return emptyMap())
            json
                .keys()
                .asSequence()
                .associateWith { name ->
                    json.getString(name).split(",").map { it.trim().toInt().coerceIn(-12, 12) }
                }
                .filterValues { it.size == 10 }
        }
        .getOrDefault(emptyMap())

fun Preferences.withUserPreset(name: String, levels: List<Int>?): String {
    val json =
        runCatching { org.json.JSONObject(this[Keys.userEq] ?: "{}") }
            .getOrDefault(org.json.JSONObject())
    if (levels == null) json.remove(name) else json.put(name, levels.joinToString(","))
    return json.toString()
}

fun Preferences.levels(): List<Int> =
    presets[this[Keys.preset] ?: "Flat"]
        ?: userPresets()[this[Keys.preset]]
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

/** Reverb send, 0 when off. Room size and wet mix are 0-100, decay is in milliseconds. */
data class ReverbSettings(val mix: Int, val room: Int, val decay: Int)

/** One-tap FX deck: speed (in 1/20 steps), semitones and reverb, applied together. */
data class FxPreset(val speed: Int?, val semitones: Int?, val reverb: ReverbSettings)

val fxPresets =
    linkedMapOf(
        "Off" to FxPreset(20, 0, ReverbSettings(0, 50, 1500)),
        "Slowed + Reverb" to FxPreset(17, -3, ReverbSettings(45, 85, 3800)),
        "Nightcore" to FxPreset(25, 4, ReverbSettings(0, 50, 1500)),
        "Concert hall" to FxPreset(null, null, ReverbSettings(30, 90, 2800)),
        "Small room" to FxPreset(null, null, ReverbSettings(20, 25, 600)),
    )

/** Everything that decides which effects a player session needs. */
data class FxConfig(
    val levels: List<Int>,
    val gainDb: Float,
    val bass: Int,
    val virtualizer: Int,
    val loudnessMb: Int,
    val leveler: Boolean,
    val reverb: ReverbSettings,
) {
    val needsEq
        get() = levels.any { it != 0 } || gainDb > 0 || leveler

    companion object {
        fun from(p: Preferences, t: Track?) =
            FxConfig(
                p.levels(),
                gainDb(t, p),
                // Before 1.4 these presets switched the effect on with a fixed strength.
                (p[Keys.bassBoost] ?: if (p[Keys.preset] == "Bass Boost") 350 else 0).coerceIn(
                    0,
                    1000,
                ),
                (p[Keys.virtualizer] ?: if (p[Keys.preset] == "Electronic") 200 else 0).coerceIn(
                    0,
                    1000,
                ),
                (p[Keys.loudness] ?: 0).coerceIn(0, 1000),
                p[Keys.leveler] == true,
                ReverbSettings(
                    (p[Keys.reverbMix] ?: 0).coerceIn(0, 100),
                    (p[Keys.reverbRoom] ?: 50).coerceIn(0, 100),
                    (p[Keys.reverbDecay] ?: 1500).coerceIn(100, 7000),
                ),
            )
    }
}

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
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Effects {
    private val active = mutableListOf<AudioEffect>()
    private var last: Pair<Int, FxConfig>? = null
    private var multiplier = 1f
    private var aux: androidx.media3.exoplayer.ExoPlayer? = null

    fun apply(player: androidx.media3.exoplayer.ExoPlayer, p: Preferences, t: Track?): Float {
        val id = player.audioSessionId
        val source = FxConfig.from(p, t)
        // The PCM rack applies these stages before the limiter. Never boost a second time.
        val fx =
            if (p[Keys.parametric] == true || p[Keys.limiter] == true)
                source.copy(
                    levels = List(10) { 0 },
                    bass = 0,
                    loudnessMb = 0,
                    gainDb = (source.gainDb - (p[Keys.preamp] ?: 0f)).coerceAtMost(0f),
                )
            else source
        val key = id to fx
        if (last == key) return multiplier
        release()
        last = key
        val db = fx.gainDb
        multiplier = 10.0.pow(min(0f, db) / 20.0).toFloat()
        if (id <= 0) return multiplier
        if (fx.needsEq && !dynamics(id, fx)) equalizer(id, fx)
        if (fx.bass > 0)
            attach {
                BassBoost(0, id).apply { if (strengthSupported) setStrength(fx.bass.toShort()) }
            }
        if (fx.virtualizer > 0)
            attach {
                Virtualizer(0, id).apply {
                    if (strengthSupported) setStrength(fx.virtualizer.toShort())
                }
            }
        if (fx.loudnessMb > 0)
            attach { LoudnessEnhancer(id).apply { setTargetGain(fx.loudnessMb) } }
        if (fx.reverb.mix > 0) reverb(player, fx.reverb)
        return multiplier
    }

    private fun attach(make: () -> AudioEffect): AudioEffect? {
        var effect: AudioEffect? = null
        return runCatching {
                val made = make().also { effect = it }
                made.enabled = true
                check(made.enabled)
                active += made
                made
            }
            .onFailure { effect?.let { runCatching { it.release() } } }
            .getOrNull()
    }

    private fun dynamics(id: Int, fx: FxConfig): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false
        return runCatching {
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
                        .setInputGainAllChannelsTo(max(fx.gainDb, 0f))
                        .apply {
                            // Volume leveler: a gentle compressor-limiter with make-up gain.
                            if (fx.leveler)
                                setLimiterAllChannelsTo(
                                    DynamicsProcessing.Limiter(
                                        true,
                                        true,
                                        0,
                                        2f,
                                        120f,
                                        4f,
                                        -20f,
                                        9f,
                                    )
                                )
                        }
                        .build()
                val dp = DynamicsProcessing(0, id, config)
                active += dp
                frequencies.forEachIndexed { i, f ->
                    dp.setPreEqBandAllChannelsTo(
                        i,
                        DynamicsProcessing.EqBand(true, f.toFloat(), fx.levels[i].toFloat()),
                    )
                }
                dp.enabled = true
                check(dp.enabled)
            }
            .onFailure { clear() }
            .isSuccess
    }

    private fun equalizer(id: Int, fx: FxConfig) {
        attach {
            Equalizer(0, id).apply {
                val range = bandLevelRange
                repeat(numberOfBands.toInt()) { i ->
                    val freq = getCenterFreq(i.toShort()) / 1000f
                    val level =
                        (interpolate(frequencies, fx.levels, freq) + max(fx.gainDb, 0f)) * 100
                    setBandLevel(
                        i.toShort(),
                        level.toInt().coerceIn(range[0].toInt(), range[1].toInt()).toShort(),
                    )
                }
            }
        }
    }

    // Insert the reverb on the player's own session. Devices without an insert reverb get the
    // output-mix version fed through an auxiliary send instead.
    private fun reverb(player: androidx.media3.exoplayer.ExoPlayer, r: ReverbSettings) {
        val insert = attach { EnvironmentalReverb(0, player.audioSessionId).also { tune(it, r) } }
        if (insert != null) return
        val shared = attach { EnvironmentalReverb(0, 0).also { tune(it, r) } } ?: return
        runCatching {
            player.setAuxEffectInfo(androidx.media3.common.AuxEffectInfo(shared.id, 1f))
            aux = player
        }
    }

    // Each setter on its own: an implementation that rejects one parameter keeps the rest.
    private fun tune(e: EnvironmentalReverb, r: ReverbSettings) {
        fun set(block: () -> Unit) = runCatching(block)
        set {
            e.roomLevel = (-6000 + r.mix * 60).toShort()
        } // millibels: 0 % near silent, 100 % 0 dB
        set { e.roomHFLevel = (-200 - (100 - r.room) * 10).toShort() }
        set { e.decayTime = r.decay }
        set { e.decayHFRatio = 800.toShort() }
        set { e.reflectionsLevel = (-1200 + r.room * 6).toShort() }
        set { e.reflectionsDelay = 5 + r.room * 2 }
        set { e.reverbLevel = (-2400 + r.mix * 30).toShort() }
        set { e.reverbDelay = 10 + r.room * 3 / 4 }
        set { e.diffusion = 1000.toShort() }
        set { e.density = (400 + r.room * 6).toShort() }
    }

    private fun clear() {
        aux?.let { runCatching { it.clearAuxEffectInfo() } }
        aux = null
        active.forEach { runCatching { it.release() } }
        active.clear()
    }

    fun release() {
        clear()
        last = null
    }
}

/** How eagerly "Skip silence" cuts pauses. Normal is Media3's own tuning, as before. */
enum class SilenceLevel(val label: String, val detail: String) {
    Gentle("Gentle", "Only long, near-silent pauses"),
    Normal("Normal", "Pauses longer than 0.1 s"),
    Aggressive("Aggressive", "Also trims quiet breaths and short gaps");

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun processor() =
        when (this) {
            Gentle ->
                androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor(
                    400_000,
                    0.4f,
                    2_000_000,
                    10,
                    400,
                )
            Normal -> androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor()
            Aggressive ->
                androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor(
                    60_000,
                    0.08f,
                    600_000,
                    5,
                    2048,
                )
        }

    companion object {
        fun of(p: Preferences) = entries.firstOrNull { it.name == p[Keys.silenceLevel] } ?: Normal
    }
}
