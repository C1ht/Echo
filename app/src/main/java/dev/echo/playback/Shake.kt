package dev.echo.playback

import kotlin.math.sqrt

/**
 * Detects a deliberate shake from accelerometer samples: two jolts above [threshold] g within
 * [window] ms, then quiet for [cooldown] ms so one shake never counts twice.
 */
class Shake(
    private val threshold: Float = 2.4f,
    private val window: Long = 700,
    private val cooldown: Long = 2000,
) {
    private var firstJolt = -1L
    private var lastJolt = -1L
    private var fired = Long.MIN_VALUE / 2

    /** Feed one sample in m/s² with a timestamp in ms; returns true when a shake completes. */
    fun sample(x: Float, y: Float, z: Float, millis: Long): Boolean {
        val g = sqrt(x * x + y * y + z * z) / 9.81f
        if (g < threshold || millis - fired < cooldown) return false
        // Samples of one jolt arrive in a burst; only a fresh jolt counts.
        if (lastJolt >= 0 && millis - lastJolt < 120) {
            lastJolt = millis
            return false
        }
        lastJolt = millis
        if (firstJolt < 0 || millis - firstJolt > window) {
            firstJolt = millis
            return false
        }
        firstJolt = -1
        fired = millis
        return true
    }
}
