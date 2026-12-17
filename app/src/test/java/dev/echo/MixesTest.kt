package dev.echo

import dev.echo.data.local.*
import dev.echo.domain.usecase.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class MixesTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    private fun track(
        id: String,
        folder: String = "/Music",
        podcast: Boolean = false,
        lastPlayed: Long = 0,
        codec: String = "FLAC",
    ) =
        Track(
            id, "file:///$id", "$folder/$id.flac", folder, "Title $id", "Artist $id", "Album",
            "Artist $id", "album", 1, 1, 2026, "", 60000, 0, "s-$id", codec, 900, 48000, 24,
            null, null, podcast, null, null, lastPlayed = lastPlayed,
        )

    private fun features(id: String, bpm: Float, energy: Float, stamp: String = "s-$id") =
        TrackFeatures(id, stamp, bpm, energy)

    @Test
    fun staleFeaturesCountAsMissing() {
        val tracks = listOf(track("a"), track("b"), track("c"), track("p", podcast = true))
        val rows = listOf(features("a", 120f, .5f), features("b", 120f, .5f, stamp = "old"))
        val current = rows.current(tracks)
        assertEquals(setOf("a"), current.keys)
        assertEquals(33, analysisProgress(tracks, current))
        val all = (rows + features("b", 1f, 1f) + features("c", 0f, 0f)).current(tracks)
        assertNull(analysisProgress(tracks, all))
        assertNull(analysisProgress(emptyList(), emptyMap()))
    }

    @Test
    fun lyricsAndCoverChangesKeepFeatures() {
        val audio = "1797458978-857327"
        val before = "$audio:null:null:null:null"
        val withLyrics = "$audio:1797459283516:null:null:/Music/a.lrc"
        val tracks = listOf(track("a").copy(stamp = withLyrics))
        assertEquals(setOf("a"), listOf(features("a", 120f, .5f, before)).current(tracks).keys)
        val retagged = listOf(track("a").copy(stamp = "1797459999-857400:null:null:null:null"))
        assertTrue(listOf(features("a", 120f, .5f, before)).current(retagged).isEmpty())
        assertEquals(audio, audioStamp(withLyrics))
    }

    @Test
    fun failedRowsRetryAfterAnUpdateOrAWeek() {
        val full = "1797458978-857327:null:null:null:null"
        val failed = failedStamp(full, 5, now)
        assertEquals("1797458978-857327", audioStamp(failed))
        // A stamp without the scanner's ":" parts still keeps its marker out of the audio part.
        assertEquals("s-a", audioStamp(failedStamp("s-a", 5, now)))
        val row = features("a", 0f, 0f, failed)
        assertFalse(needsAnalysis(full, row, 5, now))
        assertFalse(needsAnalysis(full, row, 5, now + 6 * day))
        assertTrue(needsAnalysis(full, row, 5, now + 7 * day))
        assertTrue(needsAnalysis(full, row, 6, now + 1))
        assertTrue(needsAnalysis("1797459999-857400:null:null:null:null", row, 5, now))
        // Lyrics edits leave a failed row alone, like an analyzed one.
        assertFalse(needsAnalysis("1797458978-857327:1:null:null:/a.lrc", row, 5, now))
        // Unmarked 0/0 rows come from before failures were marked: retry them once.
        assertTrue(needsAnalysis(full, features("a", 0f, 0f, full), 5, now))
        assertFalse(needsAnalysis(full, features("a", 120f, .5f, full), 5, now))
        assertTrue(needsAnalysis(full, null, 5, now))
        // Failed rows still count as analyzed, so progress finishes.
        val tracks = listOf(track("a").copy(stamp = full), track("b"))
        val rows = listOf(row, features("b", 120f, .5f)).current(tracks)
        assertEquals(setOf("a", "b"), rows.keys)
        assertNull(analysisProgress(tracks, rows))
        assertNull(mood(rows.getValue("a")))
    }

    @Test
    fun tempoMixesUseBpmAndEnergy() {
        val tracks = (0 until 10).map { track("t$it") }
        val rows =
            tracks
                .mapIndexed { i, t ->
                    when (i % 3) {
                        0 -> features(t.id, 140f, .8f)
                        1 -> features(t.id, 80f, .3f)
                        else -> features(t.id, 0f, 0f)
                    }
                }
                .current(tracks)
        assertEquals(setOf("t0", "t3", "t6", "t9"), tracks.highEnergy(rows, 1).map { it.id }.toSet())
        assertEquals(setOf("t1", "t4", "t7"), tracks.lateNight(rows, 1).map { it.id }.toSet())
        // A soft track whose tempo folded up to 130 is not high energy.
        assertTrue(listOf(track("x")).highEnergy(mapOf("x" to features("x", 132f, .2f)), 1).isEmpty())
    }

    @Test
    fun energyIsRankedWithinTheLibrary() {
        // A loudly mastered library: every raw value is high, but the ranks still spread out.
        val tracks = listOf(track("a"), track("b"), track("c"), track("x"))
        val f =
            listOf(
                    features("a", 120f, .80f),
                    features("b", 120f, .90f),
                    features("c", 120f, .95f),
                    features("x", 0f, 0f),
                )
                .current(tracks)
        assertEquals(listOf(0f, .5f, 1f, 0f), listOf("a", "b", "c", "x").map { f[it]!!.energy })
        assertEquals(.5f, listOf(features("a", 1f, .9f)).current(tracks)["a"]!!.energy)
    }

    @Test
    fun moodsComeFromTempoAndEnergy() {
        assertEquals("Energetic", mood(features("a", 150f, .6f)))
        assertEquals("Energetic", mood(features("a", 90f, .9f)))
        assertEquals("Calm", mood(features("a", 80f, .45f)))
        assertEquals("Steady", mood(features("a", 80f, .5f)))
        assertEquals("Calm", mood(features("a", 0f, .2f)))
        assertEquals("Steady", mood(features("a", 115f, .6f)))
        assertNull(mood(features("a", 0f, 0f)))
    }

    @Test
    fun dailyMixFiltersByFolderAndMood() {
        val tracks =
            listOf(
                track("a", "/Music/Jazz"),
                track("b", "/Music/Jazz/Live"),
                track("c", "/Music/Rock"),
                track("d", "/Music/Jazzy"),
            )
        val f = listOf(features("a", 80f, .3f), features("b", 150f, .9f)).current(tracks)
        assertEquals(
            setOf("a", "b"),
            tracks.daily(1, folders = setOf("/Music/Jazz")).map { it.id }.toSet(),
        )
        assertEquals(listOf("a"), tracks.daily(1, setOf("/Music/Jazz"), setOf("Calm"), f).map { it.id })
        // Nothing matches: fall back to the whole library instead of hiding the card.
        assertEquals(4, tracks.daily(1, setOf("/Elsewhere")).size)
        assertTrue(inFolder("/a/b", "/a/"))
        assertFalse(inFolder("/ab", "/a"))
    }

    @Test
    fun forgottenBangersSkipRecentPlays() {
        val tracks =
            listOf(
                track("old", lastPlayed = now - 40 * day),
                track("recent", lastPlayed = now - day),
                track("rare", lastPlayed = now - 40 * day),
                track("older", lastPlayed = now - 90 * day),
            )
        val history =
            List(5) { PlayHistory(trackId = "old", time = now - (40 + it) * day) } +
                List(4) { PlayHistory(trackId = "recent", time = now - (40 + it) * day) } +
                PlayHistory(trackId = "recent", time = now - day) +
                PlayHistory(trackId = "rare", time = now - 40 * day) +
                List(3) { PlayHistory(trackId = "older", time = now - (90 + it) * day) }
        assertEquals(listOf("old", "older"), tracks.forgotten(history, now).map { it.id })
    }

    @Test
    fun smallMixesAreHidden() {
        val tracks = (0 until 8).map { track("t$it") }
        val few = tracks.take(3).associate { it.id to features(it.id, 140f, .9f) }
        assertTrue(smartMixes(tracks, few, emptyList(), now, 1).isEmpty())
        val many = tracks.associate { it.id to features(it.id, 140f, .9f) }
        assertEquals(listOf("High-Energy"), smartMixes(tracks, many, emptyList(), now, 1).map { it.title })
    }

    @Test
    fun streaksCountConsecutiveLocalDays() {
        val today = LocalDate.of(2026, 12, 16)
        val days = setOf(10, 11, 12, 13, 15, 16).map { today.withDayOfMonth(it) }.toSet()
        assertEquals(Streak(2, 4), streak(days, today))
        // A streak that ended yesterday is still current this morning.
        val untilYesterday = setOf(13, 14, 15).map { today.withDayOfMonth(it) }.toSet()
        assertEquals(Streak(3, 3), streak(untilYesterday, today))
        assertEquals(1, streak(days - today, today).current)
        assertEquals(0, streak(days, today.plusDays(2)).current)
        assertEquals(Streak(0, 0), streak(emptySet(), today))
    }

    @Test
    fun playsGroupByLocalDay() {
        val zone = ZoneId.of("America/New_York")
        // 03:00 UTC on Dec 16 is still Dec 15 in New York.
        val late = ZonedDateTime.of(2026, 12, 16, 3, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val noon = ZonedDateTime.of(2026, 12, 16, 17, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val days =
            listOf(PlayHistory(trackId = "a", time = late), PlayHistory(trackId = "a", time = noon))
                .days(zone)
        assertEquals(mapOf(LocalDate.of(2026, 12, 15) to 1, LocalDate.of(2026, 12, 16) to 1), days)
    }

    @Test
    fun recapAggregates() {
        fun row(id: String, artist: String, month: String, plays: Long, ms: Long) =
            MonthlyPlay(id, "Title $id", artist, month, plays, ms)
        val rows =
            listOf(
                row("a", "Birches", "2026-11", 3, 600_000),
                row("a", "Birches", "2026-12", 2, 400_000),
                row("b", "birches", "2026-12", 1, 3_000_000),
                row("c", "June", "2025-12", 9, 0),
            )
        assertEquals(listOf("a", "b"), rows.within("2026").topTracks().map { it.row.trackId })
        assertEquals(5L, rows.within("2026").topTracks().first().count)
        assertEquals(2, rows.within("2026-12").size)
        assertEquals(4, rows.within("").size)
        val artists = rows.topArtists()
        assertEquals(listOf(9L, 6L), artists.map { it.count })
        assertEquals(0.9, hours(rows.within("2026-12").sumOf { it.millis }), 1e-9)

        val index =
            mapOf(
                "a" to track("a", codec = "FLAC"),
                "b" to track("b", codec = "mp3"),
                "c" to track("c", codec = ""),
            )
        val shares = rows.within("2026").codecs(index)
        assertEquals(listOf("MP3", "FLAC"), shares.map { it.codec })
        assertEquals(.75f, shares.first().fraction, 1e-4f)
        // Without logged time the breakdown falls back to plays.
        assertEquals(listOf("Unknown"), rows.within("2025").codecs(index).map { it.codec })
    }
}
