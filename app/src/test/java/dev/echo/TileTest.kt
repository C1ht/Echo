package dev.echo

import android.service.quicksettings.Tile
import dev.echo.data.local.Track
import dev.echo.playback.TileLook
import org.junit.Assert.*
import org.junit.Test

class TileTest {
    private val track =
        Track(
            "a", "file:///a.mp3", "/a.mp3", "/", "Song", "Band", "Album", "Band", "album", 1, 1,
            2024, "", 1000, 0, "", "mp3", 320, 44100, 16, null, null, false, null, null,
        )

    @Test
    fun showsTrackAndPlayState() {
        val playing = TileLook.of(track, true)
        assertEquals(Tile.STATE_ACTIVE, playing.state)
        assertEquals("Song · Band", playing.subtitle)
        assertEquals("Echo, playing: Song · Band", playing.description)
        assertEquals(Tile.STATE_INACTIVE, TileLook.of(track, false).state)
        val empty = TileLook.of(null, true)
        assertEquals(Tile.STATE_INACTIVE, empty.state)
        assertEquals("Nothing queued · Tap to open", empty.subtitle)
    }
}
