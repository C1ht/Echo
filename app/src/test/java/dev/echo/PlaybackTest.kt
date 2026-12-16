package dev.echo

import dev.echo.data.local.*
import dev.echo.data.repository.Catalog
import dev.echo.domain.usecase.*
import dev.echo.playback.*
import org.junit.Assert.*
import org.junit.Test

class PlaybackTest {
    private val first =
        Track(
            "a",
            "u",
            "/a",
            "/",
            "title",
            "artist",
            "album",
            "artist",
            "album",
            1,
            1,
            2026,
            "",
            60000,
            0,
            "",
            "FLAC",
            900,
            48000,
            24,
            null,
            null,
            false,
            null,
            null,
        )

    @Test
    fun groupingAndSearch() {
        val b = first.copy(id = "b", artist = "Guest")
        val c =
            Catalog(tracks = listOf(first, b), lyrics = mapOf("b" to Lyrics("b", "Moon light", 0)))
        assertEquals(1, c.groups("Albums").size)
        assertEquals(2, c.groups("Artists").size)
        assertEquals("b", c.search("moon", "Lyrics").single().key)
        assertEquals("b", c.search("Guest", "Songs").single().key)
        assertTrue(c.home("Podcasts").values.all { it.isEmpty() })
    }

    @Test
    fun crossfadePolicy() {
        val next = first.copy(id = "b")
        assertEquals(0L, overlap(6, true, first, next))
        assertEquals(6000L, overlap(6, false, first, next))
        assertEquals(0L, overlap(6, false, first, next.copy(podcast = true)))
        assertEquals(12000L, overlap(20, true, first, next.copy(albumId = "other")))
    }

    @Test
    fun nextEpisodeSkipsFinishedAndOtherFolders() {
        val a = first.copy(podcast = true)
        val b = a.copy(id = "b", path = "/b")
        val c = a.copy(id = "c", path = "/c")
        val d = a.copy(id = "d", folder = "/series")
        assertEquals(listOf(a, c), episodeQueue(a, listOf(a, b, c, d, first), setOf("b")))
    }
}
