package dev.echo

import dev.echo.ui.*
import org.junit.Assert.*
import org.junit.Test

class DriveModeTest {
    @Test
    fun axisLocksAfterSlop() {
        assertNull(DriveGestures.axis(5f, 5f, 24f))
        assertEquals(DriveAxis.Horizontal, DriveGestures.axis(-40f, 10f, 24f))
        assertEquals(DriveAxis.Vertical, DriveGestures.axis(8f, -30f, 24f))
        assertEquals(DriveAxis.Vertical, DriveGestures.axis(20f, 20f, 24f))
    }

    @Test
    fun swipeLeftIsNext() {
        assertEquals(DriveSwipe.Next, DriveGestures.swipe(-100f, 72f))
        assertEquals(DriveSwipe.Previous, DriveGestures.swipe(100f, 72f))
        assertNull(DriveGestures.swipe(-50f, 72f))
        assertNull(DriveGestures.swipe(50f, 72f))
    }

    @Test
    fun dragUpRaisesVolume() {
        assertEquals(10, DriveGestures.volume(5, -500f, 1000f, 10))
        assertEquals(0, DriveGestures.volume(5, 500f, 1000f, 10))
        assertEquals(15, DriveGestures.volume(5, -5000f, 1000f, 15))
        assertEquals(0, DriveGestures.volume(5, 5000f, 1000f, 15))
        assertEquals(7, DriveGestures.volume(7, 20f, 1000f, 15))
        assertEquals(0, DriveGestures.volume(3, -100f, 1000f, 0))
    }
}
