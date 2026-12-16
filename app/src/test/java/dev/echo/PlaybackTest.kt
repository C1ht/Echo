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

    @Test
    fun dailyMixOnlyUsesAvailableMusicAndRotatesArtists() {
        val tracks =
            List(12) { i ->
                first.copy(
                    id = i.toString(),
                    artist = "Artist " + (i % 3),
                    genre = if (i % 2 == 0) "Folk" else "Soul",
                    plays = i,
                    favorite = i == 2,
                )
            }
        val library =
            tracks +
                first.copy(id = "episode", podcast = true) +
                first.copy(id = "hidden", available = false) +
                tracks.first()
        val mix = library.mix(77L)
        assertEquals(12, mix.size)
        assertEquals(3, mix.take(3).map { it.artist }.distinct().size)
        assertEquals(mix, library.reversed().mix(77L))
        assertEquals(tracks[2], library.mix(3L, mode = "Favorites").single())
        assertEquals(tracks[0], library.mix(3L, mode = "Unplayed").single())
        assertEquals(2, library.mix(4L, genres = setOf("Folk"), artists = setOf("Artist 1")).size)
        assertEquals(4, library.mix(5L, count = 4).size)
        assertTrue(library.mix(7L, mode = "Replay").none { it.plays == 0 })
    }

    @Test
    fun localRadioPrioritizesGenreAndArtist() {
        val song = first.copy(genre = "Jazz")
        val related = first.copy(id = "b", artist = "Guest", genre = "Jazz")
        val other = first.copy(id = "c", artist = "Someone", genre = "Soul")
        assertEquals(listOf(song, related, other), listOf(song, other, related).radio(song, 5))
    }

    @Test
    fun searchFindsGenresFilenamesAndYears() {
        val track = first.copy(genre = "Neo soul", path = "/songs/rare-take.mp3")
        val library = Catalog(tracks = listOf(track))
        assertEquals("Neo soul", library.search("soul", "Genres").single().title)
        assertEquals(track.id, library.search("rare-take", "Songs").single().key)
        assertEquals(track.id, library.search("2026", "Songs").single().key)
    }

    @Test
    fun sectionLoopRequiresHalfASecond() {
        val start = SectionLoop(5000L)
        assertNull(start.closeAt(4700).end)
        assertNull(start.closeAt(5499).end)
        val loop = start.closeAt(5700)
        assertNull(loop.restartAt(5600))
        assertEquals(5000L, loop.restartAt(5700))
        assertEquals(5000L, loop.restartAt(6200))
    }

    @Test
    fun legacyBackgroundAndHomePreferences() {
        val p =
            androidx.datastore.preferences.core.preferencesOf(
                Keys.blur to true,
                Keys.hiddenHome to setOf("Recents"),
            )
        assertEquals("Blur", p.backgroundStyle())
        assertFalse(p.homeVisible("Recents"))
        assertTrue(p.homeVisible("Heavy Rotation"))
    }
}
