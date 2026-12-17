package dev.echo

import androidx.datastore.preferences.core.preferencesOf
import dev.echo.data.local.*
import dev.echo.playback.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AudioFxTest {
    @Test
    fun savedPresetsRoundTripAndDrive() {
        val gains = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)
        val json = preferencesOf().withUserPreset("Car", gains)
        val prefs = preferencesOf(Keys.userEq to json, Keys.preset to "Car")
        assertEquals(mapOf("Car" to gains), prefs.userPresets())
        assertEquals(gains, prefs.levels())
        val removed = prefs.withUserPreset("Car", null)
        assertTrue(preferencesOf(Keys.userEq to removed).userPresets().isEmpty())
    }

    @Test
    fun damagedPresetJsonFallsBackToBands() {
        val prefs =
            preferencesOf(
                Keys.userEq to "{not json",
                Keys.preset to "Custom",
                Keys.bands to "1,1,1,1,1,1,1,1,1,1",
            )
        assertTrue(prefs.userPresets().isEmpty())
        assertEquals(List(10) { 1 }, prefs.levels())
    }

    @Test
    fun voiceBoostLiftsSpeechBand() {
        val voice = preferencesOf(Keys.preset to "Voice Boost").levels()
        assertTrue(voice[0] < 0)
        assertTrue(voice[frequencies.indexOf(2000)] > 0)
    }

    @Test
    fun legacyPresetsKeepTheirEffectsUntilOverridden() {
        assertEquals(350, FxConfig.from(preferencesOf(Keys.preset to "Bass Boost"), null).bass)
        assertEquals(200, FxConfig.from(preferencesOf(Keys.preset to "Electronic"), null).virtualizer)
        val off = preferencesOf(Keys.preset to "Bass Boost", Keys.bassBoost to 0)
        assertEquals(0, FxConfig.from(off, null).bass)
        val flat = FxConfig.from(preferencesOf(), null)
        assertFalse(flat.needsEq)
        assertEquals(0, flat.reverb.mix)
        assertTrue(FxConfig.from(preferencesOf(Keys.leveler to true), null).needsEq)
    }

    @Test
    fun fxDeckPresetsAreConsistent() {
        val slowed = fxPresets.getValue("Slowed + Reverb")
        assertTrue(slowed.speed!! < 20 && slowed.semitones!! < 0 && slowed.reverb.mix > 0)
        val nightcore = fxPresets.getValue("Nightcore")
        assertTrue(nightcore.speed!! > 20 && nightcore.semitones!! > 0)
        assertEquals(0, fxPresets.getValue("Off").reverb.mix)
    }

    @Test
    fun silenceLevelDefaultsToMedia3Tuning() {
        assertEquals(SilenceLevel.Normal, SilenceLevel.of(preferencesOf()))
        assertEquals(SilenceLevel.Normal, SilenceLevel.of(preferencesOf(Keys.silenceLevel to "Loud")))
        assertEquals(
            SilenceLevel.Aggressive,
            SilenceLevel.of(preferencesOf(Keys.silenceLevel to "Aggressive")),
        )
    }
}
