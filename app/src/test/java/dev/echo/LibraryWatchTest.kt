package dev.echo

import androidx.media3.common.Player
import dev.echo.data.local.*
import dev.echo.data.repository.Catalog
import dev.echo.playback.*
import dev.echo.ui.*
import org.junit.Assert.*
import org.junit.Test

class LibraryWatchTest {
    private fun track(path: String, podcast: Boolean = false) =
        Track(
            path,
            "content://media/external/audio/media/1",
            path,
            path.substringBeforeLast('/'),
            path.substringAfterLast('/'),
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
            "MP3",
            320,
            44100,
            16,
            null,
            null,
            podcast,
            null,
            null,
        )

    private fun skip(
        reason: Int = Player.DISCONTINUITY_REASON_SEEK,
        old: String? = "a",
        new: String? = "b",
        position: Long = 3000,
        podcast: Boolean = false,
        playing: Boolean = true,
    ) = earlySkip(reason, old, new, position, podcast, playing)

    @Test
    fun earlySkipsAreUserSeeksToAnotherTrack() {
        assertTrue(skip())
        assertTrue(skip(position = 0))
        assertTrue(skip(position = EARLY_SKIP_MS - 1))
        assertFalse(skip(position = EARLY_SKIP_MS))
        assertFalse(skip(position = 95_000))
    }

    @Test
    fun endsRepeatsAndPodcastsAreNotSkips() {
        assertFalse(skip(reason = Player.DISCONTINUITY_REASON_AUTO_TRANSITION))
        assertFalse(skip(reason = Player.DISCONTINUITY_REASON_REMOVE))
        assertFalse(skip(reason = Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT))
        // Seeking back to the start of the same track, or repeat one, keeps the same item.
        assertFalse(skip(new = "a"))
        assertFalse(skip(old = null))
        assertFalse(skip(podcast = true))
        // Paging through the queue while paused is browsing, not skipping.
        assertFalse(skip(playing = false))
    }

    @Test
    fun radarListsMusicStillInTheLibraryNewestFirst() {
        val a = track("/m/a.mp3")
        val b = track("/m/b.mp3")
        val show = track("/p/show.mp3", podcast = true)
        val catalog = Catalog(tracks = listOf(a, b, show))
        val list =
            radar(
                listOf(
                    SkipCount(a.id, 2, 100),
                    SkipCount(b.id, 1, 300),
                    SkipCount(show.id, 4, 400),
                    SkipCount("/gone.mp3", 3, 500),
                ),
                catalog,
            )
        assertEquals(listOf(b.id, a.id), list.map { it.track.id })
        assertEquals(2L, list[1].times)
    }

    @Test
    fun skipSummaryReadsNaturally() {
        val now = 10L * 24 * 3600_000
        assertEquals("Skipped once  •  last just now", skipSummary(1, now, now))
        assertEquals("Skipped 3 times  •  last 5 min ago", skipSummary(3, now - 5 * 60_000, now))
        assertEquals("Skipped 2 times  •  last 2 h ago", skipSummary(2, now - 2 * 3600_000, now))
        assertEquals(
            "Skipped 2 times  •  last 4 days ago",
            skipSummary(2, now - 4 * 86400_000L, now),
        )
    }

    @Test
    fun foldersMirrorTheTreeAndIncludeSubfolders() {
        val tracks =
            listOf(
                track("/storage/emulated/0/Music/Rock/a.mp3"),
                track("/storage/emulated/0/Music/Rock/Live/b.mp3"),
                track("/storage/emulated/0/Music/Jazz/Late/Night/c.mp3"),
                track("/storage/emulated/0/Music/d.mp3"),
            )
        // The root collapses the single chain down to the first folder that branches.
        val root = folderChildren(tracks, "")
        assertEquals(listOf("storage/emulated/0/Music"), root.map { it.title })
        assertEquals(4, root.single().items.size)

        val music = folderChildren(tracks, "/storage/emulated/0/Music")
        val folders = music.filter { it.kind == "Folders" }
        assertEquals(listOf("Rock", "Jazz/Late/Night"), folders.map { it.title })
        assertEquals(2, folders.first { it.title == "Rock" }.items.size)
        assertEquals("/storage/emulated/0/Music/Jazz/Late/Night", folders[1].key)
        assertEquals(listOf("d.mp3"), music.filter { it.single }.map { it.title })

        val rock = folderChildren(tracks, "/storage/emulated/0/Music/Rock")
        assertEquals(listOf("Live", "a.mp3"), rock.map { it.title })

        // The open folder plays as one playlist with every nested track.
        val shelf = folderShelf("/storage/emulated/0/Music", music)
        assertEquals("Music", shelf.title)
        assertEquals(4, shelf.items.size)
    }

    @Test
    fun foldersFollowTheCatalog() {
        val before = listOf(track("/m/Downloads/a.mp3"))
        val after = before + track("/m/Downloads/New/b.mp3")
        val path = "/m/Downloads"
        assertEquals(1, folderShelf(path, folderChildren(before, path)).items.size)
        assertEquals(2, folderShelf(path, folderChildren(after, path)).items.size)
    }
}
