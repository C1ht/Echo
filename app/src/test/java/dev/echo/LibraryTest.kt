package dev.echo

import dev.echo.data.local.*
import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    @Test
    fun explicitRulesHavePriority() {
        assertFalse(classify("/Podcasts", 1900000, Mode.MUSIC, true))
        assertTrue(classify("/Shows", 5000, Mode.PODCAST, false))
        assertFalse(classify("/Music", 1200000, null, true))
        assertTrue(classify("/Podcasts/History", 5000, null, true))
        assertTrue(classify("/Music", 1200001, null, true))
    }

    @Test
    fun gainIsFinite() {
        val headers = Headers()
        headers.tags["REPLAYGAIN_TRACK_GAIN"] = "-4.2 dB"
        headers.tags["REPLAYGAIN_ALBUM_GAIN"] = "NaN"
        assertEquals(-4.2f, headers.gain("TRACK"))
        assertNull(headers.gain("ALBUM"))
    }
}
