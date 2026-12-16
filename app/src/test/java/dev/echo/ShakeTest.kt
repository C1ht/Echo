package dev.echo

import dev.echo.playback.Shake
import org.junit.Assert.*
import org.junit.Test

class ShakeTest {
    private val rest = 9.81f
    private val jolt = 9.81f * 3

    @Test
    fun twoJoltsMakeAShake() {
        val s = Shake()
        assertFalse(s.sample(jolt, 0f, 0f, 1000))
        assertTrue(s.sample(0f, jolt, 0f, 1300))
    }

    @Test
    fun oneJoltBurstIsNotAShake() {
        val s = Shake()
        // A single bump reports several high samples in quick succession.
        assertFalse((0 until 6).map { s.sample(jolt, 0f, 0f, 1000L + it * 15) }.any { it })
    }

    @Test
    fun restingAndWalkingNeverTrigger() {
        val s = Shake()
        assertFalse((0 until 400).map { s.sample(0f, rest * 1.6f, 0f, it * 20L) }.any { it })
    }

    @Test
    fun joltsTooFarApartAndCooldown() {
        val s = Shake()
        assertFalse(s.sample(jolt, 0f, 0f, 0))
        assertFalse(s.sample(jolt, 0f, 0f, 1500))
        assertTrue(s.sample(jolt, 0f, 0f, 1900))
        // Still shaking right after: no second extension until the cooldown ends.
        assertFalse(s.sample(jolt, 0f, 0f, 2200))
        assertFalse(s.sample(jolt, 0f, 0f, 2500))
        assertFalse(s.sample(jolt, 0f, 0f, 4000))
        assertTrue(s.sample(jolt, 0f, 0f, 4300))
    }
}
