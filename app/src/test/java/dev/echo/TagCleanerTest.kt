package dev.echo

import dev.echo.data.local.Track
import dev.echo.domain.usecase.EditTags
import dev.echo.domain.usecase.TagCleaner
import dev.echo.domain.usecase.UNKNOWN_ARTIST
import dev.echo.domain.usecase.shownArtist
import dev.echo.domain.usecase.withGuessedArtist
import org.junit.Assert.*
import org.junit.Test

class TagCleanerTest {
    private val titles =
        listOf(
            "Song (Official Music Video)" to "Song",
            "Song [Official Audio]" to "Song",
            "Song (Official Video)" to "Song",
            "Song (Lyrics)" to "Song",
            "Song (Lyric Video)" to "Song",
            "Song (Audio)" to "Song",
            "Song [HD]" to "Song",
            "Song (4K Remaster)" to "Song",
            "Song (official music video)" to "Song",
            "Song (OFFICIAL VIDEO) [HD]" to "Song",
            "Song (Official Lyric Video) [4K]" to "Song",
            "Song (Official Visualizer)" to "Song",
            "Song [Official Music Video - HD]" to "Song",
            "Song (Audio with Lyrics)" to "Song",
            "Song (Official HD Video)" to "Song",
            "Song | Official Video" to "Song",
            "Song | Official Music Video | Label" to "Song",
            "Song - Official Video" to "Song",
            "Song Official Music Video" to "Song",
            "Song - Official" to "Song",
            "Song - Lyrics" to "Song",
            "Song (feat. Someone) (Official Video)" to "Song (feat. Someone)",
            "Song (Remix) [Official Audio]" to "Song (Remix)",
            "Song (Live)" to "Song (Live)",
            "Song (Acoustic)" to "Song (Acoustic)",
            "Song (feat. X)" to "Song (feat. X)",
            "Song (2011 Remaster)" to "Song (2011 Remaster)",
            "Song (Remastered)" to "Song (Remastered)",
            "Song (Official Live Video)" to "Song (Official Live Video)",
            "Make It Official" to "Make It Official",
            "Official" to "Official",
            "(Official Video)" to "(Official Video)",
            "Song   (Official Video)   " to "Song",
            "Song [Explicit] (Official Video)" to "Song [Explicit]",
        )

    @Test
    fun titles() {
        titles.forEach { (raw, clean) -> assertEquals(raw, clean, TagCleaner.title(raw)) }
    }

    @Test
    fun titlesAreIdempotent() {
        titles.forEach { (raw, _) ->
            val once = TagCleaner.title(raw)
            assertEquals(raw, once, TagCleaner.title(once))
        }
    }

    @Test
    fun artists() {
        val cases =
            listOf(
                "Adele - Topic" to "Adele",
                "AdeleVEVO" to "Adele",
                "Adele VEVO" to "Adele",
                "Adele Official" to "Adele",
                "Adele" to "Adele",
                "Official" to "Official",
                "VEVO" to "VEVO",
                "Jay-Z" to "Jay-Z",
            )
        cases.forEach { (raw, clean) -> assertEquals(raw, clean, TagCleaner.artist(raw)) }
    }

    private fun clean(title: String, artist: String, uploader: String? = null) =
        TagCleaner.clean(title, artist, uploader).let { it.artist to it.title }

    @Test
    fun splitsWhenArtistIsEmpty() {
        assertEquals("Artist" to "Song", clean("Artist - Song (Official Video)", ""))
        assertEquals("Artist" to "Song", clean("Artist – Song", ""))
        assertEquals("Artist" to "Song", clean("Artist — Song", " "))
        assertEquals(
            "A & B" to "Song (feat. C)",
            clean("A & B - Song (feat. C) [Official Audio]", ""),
        )
        assertEquals("Artist" to "Song", clean("Artist - \"Song\"", ""))
        assertEquals("Artist" to "Part - Two", clean("Artist - Part - Two", ""))
    }

    @Test
    fun splitsWhenArtistIsTheChannel() {
        assertEquals("Artist" to "Song", clean("Artist - Song", "Label Records", "Label Records"))
        assertEquals("Artist" to "Song", clean("Artist - Song", "label records", "Label Records"))
        assertEquals("Artist" to "Song", clean("Artist - Song", "Someone - Topic"))
        assertEquals(
            "Rick Astley" to "Never Gonna Give You Up",
            clean("Rick Astley - Never Gonna Give You Up (Official Music Video)", "RickAstleyVEVO"),
        )
    }

    @Test
    fun keepsRealArtists() {
        assertEquals("Queen" to "Song - Remastered 2011", clean("Song - Remastered 2011", "Queen"))
        assertEquals("Queen" to "Song", clean("Song (Official Video)", "Queen VEVO"))
        assertEquals("Queen" to "Song", clean("Song", "Queen - Topic"))
        assertEquals("Jay-Z" to "Song", clean("Song", "Jay-Z"))
        // A hyphen without spaces is not a separator.
        assertEquals("" to "Jay-Z Song", clean("Jay-Z Song", ""))
        assertEquals("Other" to "Artist - Song", clean("Artist - Song", "Other", "Channel"))
    }

    @Test
    fun neverEmpties() {
        assertEquals("" to "(Official Video)", clean("(Official Video)", ""))
        assertEquals("" to "- Song", clean("- Song", ""))
        assertEquals("" to "", clean("", ""))
    }

    @Test
    fun cleanIsIdempotent() {
        val inputs =
            listOf(
                "Rick Astley - Never Gonna Give You Up (Official Music Video)" to "RickAstleyVEVO",
                "Artist - Song - Live (Lyrics)" to "",
                "Song [HD] | Official Video" to "Band - Topic",
            )
        inputs.forEach { (title, artist) ->
            val once = TagCleaner.clean(title, artist)
            assertEquals(title, once, TagCleaner.clean(once.title, once.artist))
        }
    }

    @Test
    fun unknownArtistCountsAsEmpty() {
        assertEquals(
            mapOf("TITLE" to "Song", "ARTIST" to "Artist"),
            EditTags.cleanup("Artist - Song (Official Video)", "Unknown artist"),
        )
        assertEquals(mapOf("TITLE" to "Song"), EditTags.cleanup("Song [HD]", "Unknown artist"))
        assertEquals(mapOf("ARTIST" to "Band"), EditTags.cleanup("Song", "Band - Topic"))
        assertEquals(emptyMap<String, String>(), EditTags.cleanup("Song (Live)", "Band"))
    }

    @Test
    fun guessesArtistsFromSpacedDashes() {
        assertEquals("Artist", TagCleaner.guessArtist("Artist - Song", "x"))
        assertEquals("Artist", TagCleaner.guessArtist("Artist – Song", "x"))
        assertEquals("Artist", TagCleaner.guessArtist("Artist — Song (Official Video)", "x"))
        assertEquals("Band", TagCleaner.guessArtist("Band - Topic - Song", "x"))
        // The file name counts only when its right side is the title.
        assertEquals("Artist", TagCleaner.guessArtist("Song", "Artist - Song [HD]"))
        assertNull(TagCleaner.guessArtist("Song", "Artist - Other"))
        // Conservative: unspaced hyphens, track numbers and version suffixes are not artists.
        assertNull(TagCleaner.guessArtist("Jay-Z Song", "Jay-Z Song"))
        assertNull(TagCleaner.guessArtist("01 - Intro", "01 - Intro"))
        assertNull(TagCleaner.guessArtist("Track 3 - Intro", "x"))
        assertNull(TagCleaner.guessArtist("Song - Remastered 2011", "x"))
        assertNull(TagCleaner.guessArtist("Song - Live at Wembley", "x"))
        assertNull(TagCleaner.guessArtist("- Song", "- Song"))
        assertNull(TagCleaner.guessArtist("Song", "Song"))
    }

    @Test
    fun guessedArtistsAreDisplayOnly() {
        fun track(title: String, artist: String, path: String) =
            Track(
                path, "file://$path", path, "/m", title, artist, "Album", artist, "album", 0, 0,
                0, "", 1000, 0, "", "MP3", 320, 44100, 16, null, null, false, null, null,
            )
        val guessed = withGuessedArtist(track("Artist - Song", UNKNOWN_ARTIST, "/m/x.mp3"))
        assertEquals("Artist", guessed.artist)
        // Album grouping stays as scanned.
        assertEquals(UNKNOWN_ARTIST, guessed.albumArtist)
        val named = track("Song", UNKNOWN_ARTIST, "/m/Artist - Song.mp3")
        assertEquals("Artist", withGuessedArtist(named).artist)
        val topic = withGuessedArtist(track("Song", "Artist - Topic", "/m/z.mp3"))
        assertEquals("Artist", topic.artist)
        // The album artist loses the suffix too, so Library → Artists has one entry.
        assertEquals("Artist", topic.albumArtist)
        // The cleaner reads stored tags, so it still writes the Topic fix to the file.
        assertEquals(mapOf("ARTIST" to "Artist"), EditTags.cleanup("Song", "Artist - Topic"))
        val tagged = track("Other - Song", "Real", "/m/y.mp3")
        assertSame(tagged, withGuessedArtist(tagged))
        // The cleaner still writes ARTIST for a guessed artist, so the file keeps it.
        assertEquals(mapOf("TITLE" to "Song", "ARTIST" to "Artist"), EditTags.cleanup(guessed))
    }

    @Test
    fun topicChannelsShowWithoutTheSuffix() {
        assertEquals("Mara Vey", shownArtist("Mara Vey - Topic", "Night Ferry", "/m/a.mp3"))
        assertEquals("Mara Vey", shownArtist("Mara Vey - topic", "Night Ferry", "/m/a.mp3"))
        assertEquals(" - Topic", shownArtist(" - Topic", "Song", "/m/a.mp3"))
        assertEquals("Topical", shownArtist("Topical", "Song", "/m/a.mp3"))
    }
}
