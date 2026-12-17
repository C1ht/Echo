package dev.echo

import dev.echo.ui.SheetPhysics
import org.junit.Assert.*
import org.junit.Test

class SheetPhysicsTest {
    @Test
    fun dragFollowsTheFinger() {
        assertEquals(.25f, SheetPhysics.drag(0f, -200f, 800f), 1e-4f)
        assertEquals(.75f, SheetPhysics.drag(1f, 200f, 800f), 1e-4f)
        assertEquals(1f, SheetPhysics.drag(.9f, -400f, 800f), 0f)
        assertEquals(0f, SheetPhysics.drag(.1f, 400f, 800f), 0f)
        assertEquals(.4f, SheetPhysics.drag(.4f, 100f, 0f), 0f)
    }

    @Test
    fun slowReleaseNeedsToPassTheThreshold() {
        assertFalse(SheetPhysics.settle(false, .1f, 0f, 500f))
        assertTrue(SheetPhysics.settle(false, .2f, 0f, 500f))
        assertTrue(SheetPhysics.settle(true, .9f, 0f, 500f))
        assertFalse(SheetPhysics.settle(true, .8f, 0f, 500f))
        // A slow drag back toward where it started still returns.
        assertFalse(SheetPhysics.settle(false, .1f, 300f, 500f))
    }

    @Test
    fun flingsWinOverPosition() {
        assertTrue(SheetPhysics.settle(false, .05f, -800f, 500f))
        assertFalse(SheetPhysics.settle(true, .95f, 800f, 500f))
        // A late flick back cancels a long drag.
        assertFalse(SheetPhysics.settle(false, .7f, 900f, 500f))
        assertTrue(SheetPhysics.settle(true, .3f, -900f, 500f))
    }

    @Test
    fun fractionRunsFromTheCurrentState() {
        assertEquals(.3f, SheetPhysics.fraction(.3f, false), 1e-4f)
        assertEquals(.7f, SheetPhysics.fraction(.3f, true), 1e-4f)
        assertEquals(1f, SheetPhysics.fraction(1.2f, false), 0f)
        assertEquals(-1.25f, SheetPhysics.velocity(1000f, 800f), 1e-4f)
        assertEquals(0f, SheetPhysics.velocity(1000f, 0f), 0f)
    }
}
