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
    fun splitGroupsAndFuzzyLyrics() {
        val song = first.copy(artist = "Ana ft. Bo", albumArtist = "Ana", genre = "Pop; Electronic")
        val catalog =
            Catalog(
                tracks = listOf(song),
                split = SplitPolicy("/", ";", true),
                lyrics =
                    mapOf(
                        "a" to
                            Lyrics(
                                "a",
                                "[00:04.00]Sun<00:05.00>light over\n[00:06.00]the river",
                                200,
                            )
                    ),
            )
        assertEquals(listOf("Ana", "Bo"), catalog.groups("Artists").map { it.title })
        assertEquals(2, catalog.groups("Genres").size)
        assertEquals("a", catalog.search("sunligth over the river", "Lyrics").single().key)
        assertTrue(catalog.search("absent", "Lyrics").isEmpty())
    }

    @Test
    fun cueSingleFileSegments() {
        val cue =
            "FILE \"album.flac\" WAVE\n TRACK 01 AUDIO\n TITLE \"First\"\n INDEX 01 00:00:00\n TRACK 02 AUDIO\n TITLE \"Last\"\n INDEX 01 00:30:15"
        val parts = CueSheet.split(first.copy(path = "/album.flac"), cue)
        assertEquals(listOf("First", "Last"), parts.map { it.title })
        assertEquals(30200L, parts[1].cueStart)
        assertEquals(60000L, parts.sumOf { it.duration })
        assertTrue(CueSheet.split(first, cue).isEmpty())
        assertTrue(
            CueSheet.split(first.copy(path = "/album.flac"), cue.replace("30:15", "00:00"))
                .isEmpty()
        )
    }

    @Test
    fun introAndBilingualLines() {
        val lines =
            focusLines(LyricsParser.parse("[00:05.00]Hello\n[00:05.00]Hola\n[00:18.00]Again"))
        assertTrue(lines.first().gap)
        assertEquals("Hola", lines[1].translation)
        assertTrue(lines[2].gap)
        assertEquals(18000L, lines.last().time)
    }

    @Test
    fun listeningHistoryAndDuplicates() {
        val b = first.copy(id = "b", title = "Titel", duration = 61100)
        val c = first.copy(id = "c", duration = 74000)
        assertEquals(listOf(first, b), duplicates(listOf(c, first, b)).single().items)
        val library = listOf(first, b, c).associateBy { it.id }
        val history =
            listOf(
                PlayHistory(1, "a", 0),
                PlayHistory(2, "b", 120000),
                PlayHistory(3, "c", 3600000),
            )
        assertEquals(listOf(first, b), together(first, history, library))
        assertEquals(
            3,
            memories(history, java.time.LocalDate.of(1970, 2, 2), java.time.ZoneOffset.UTC).size,
        )
    }

    @Test
    fun apoFilterResponse() {
        val profile =
            Apo.read(
                "Preamp: -3.2 dB\nFilter 1: ON PK Fc 1000 Hz Gain 6 dB Q 1.0\nFilter 2: OFF PK Fc 300 Hz Gain -1 dB Q 1"
            )
        assertEquals(-3.2f, profile.preamp)
        assertEquals(profile.bands, Apo.read(Apo.encode(profile.bands)).bands)
        val filter = Biquad(profile.bands.single(), 48000)
        var peak = 0.0
        repeat(4800) {
            val y = filter.sample(kotlin.math.sin(2 * Math.PI * it / 48))
            if (it > 2400) peak = maxOf(peak, y)
        }
        assertEquals(1.995, peak, .01)
        assertTrue(runCatching { Apo.read("Filter: ON PK Fc 1000 Hz Gain 0 dB Q 0") }.isFailure)
        assertEquals(3, Apo.read("GraphicEQ: 50 -2; 100 0; 200 3").bands.size)
    }

    @Test
    fun spectrumIsDrivenByPcm() {
        val fft = Spectrum()
        var bins = listOf<Float>()
        repeat(512) { i ->
            fft.push(kotlin.math.sin(2 * Math.PI * i * 10 / 512))?.let { bins = it }
        }
        assertEquals(32, bins.size)
        assertTrue(bins[6] > .9f)
        assertTrue(bins.last() < .01f)
    }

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
