package dev.echo

import androidx.datastore.preferences.core.*
import androidx.room.Room
import dev.echo.data.local.*
import dev.echo.data.repository.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupTest {
    private val databases = mutableListOf<EchoDb>()

    private fun database() =
        Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), EchoDb::class.java)
            .allowMainThreadQueries()
            .build()
            .also { databases += it }

    @After
    fun close() = databases.forEach { it.close() }

    private fun track(id: String, path: String = id) =
        Track(
            id, "file://$path", path, "/music", "Title $id", "Artist", "Album", "Artist", "album",
            1, 1, 2024, "", 1000, 0, "", "mp3", 320, 44100, 16, null, null, false, null, null,
        )

    private val prefs =
        preferencesOf(
            Keys.preset to "Custom",
            Keys.bands to "1,2,3,4,5,6,7,8,9,10",
            Keys.preamp to -2.5f,
            Keys.gain to "Album",
            Keys.fade to 6,
            Keys.gapless to false,
            Keys.hiddenHome to setOf("Recents", "Rediscover"),
            Keys.appIcon to "Vinyl",
            Keys.whitelist to true,
            longPreferencesKey("someLong") to 42L,
        )

    private suspend fun seed(dao: LibraryDao) {
        dao.synchronize(
            listOf(track("/music/a.mp3"), track("/music/b.mp3"), track("/music/c.mp3")),
            mapOf("/music/a.mp3" to "[00:01.00]Line"),
            emptyList(),
        )
        dao.heart("/music/a.mp3")
        dao.played("/music/a.mp3", 1000)
        dao.played("/music/b.mp3", 2000)
        dao.listened("/music/a.mp3", "2026-11", 60_000)
        dao.save(PodcastProgress("/music/c.mp3", 5000, false, 10))
        dao.addCue(HotCue(trackId = "/music/a.mp3", position = 1500, color = 7))
        dao.shift("/music/a.mp3", 250)
        dao.playlist("Road", listOf("/music/b.mp3", "/music/a.mp3", "/music/c.mp3"))
    }

    private suspend fun restore(dao: LibraryDao, json: JSONObject, into: MutablePreferences) =
        BackupEngine(dao).restore(JSONObject(json.toString())) { it(into) }

    @Test
    fun roundTripIntoEmptyLibrary() = runBlocking {
        val source = database().library()
        seed(source)
        val json = BackupEngine(source).export(prefs, 99)
        assertEquals(BackupFormat.VERSION, json.getInt("version"))

        val target = database().library()
        target.synchronize(
            listOf(track("/music/a.mp3"), track("/music/b.mp3"), track("/music/c.mp3")),
            mapOf("/music/a.mp3" to "[00:01.00]Line"),
            emptyList(),
        )
        val settings = mutablePreferencesOf()
        val report = restore(target, json, settings)

        val tracks = target.all().associateBy { it.id }
        assertTrue(tracks.getValue("/music/a.mp3").favorite)
        assertEquals(1, tracks.getValue("/music/b.mp3").plays)
        assertEquals(2, target.allHistory().size)
        assertEquals(listOf(Listening("/music/a.mp3", "2026-11", 60_000)), target.allListening())
        assertEquals(5000L, target.allProgress().single().position)
        assertEquals(1500L, target.allCues().single().position)
        assertEquals(250L, target.lyricOffsets().single().offset)
        val list = target.allPlaylists().single()
        assertEquals("Road", list.name)
        assertEquals(
            listOf("/music/b.mp3", "/music/a.mp3", "/music/c.mp3"),
            target.allEntries().map { it.trackId },
        )
        assertEquals("Custom", settings[Keys.preset])
        assertEquals("1,2,3,4,5,6,7,8,9,10", settings[Keys.bands])
        assertEquals(-2.5f, settings[Keys.preamp]!!, 0f)
        assertEquals(6, settings[Keys.fade])
        assertEquals(false, settings[Keys.gapless])
        assertEquals(setOf("Recents", "Rediscover"), settings[Keys.hiddenHome])
        assertEquals(42L, settings[longPreferencesKey("someLong")])
        assertNull("Launcher icon is device state", settings[Keys.appIcon])
        assertNull("Folder rules are not restored", settings[Keys.whitelist])
        assertEquals(1, report.restored["playlists"])
        assertEquals(2, report.restored["plays"])
        assertTrue(report.skipped.isEmpty())
    }

    @Test
    fun restoringTwiceChangesNothing() = runBlocking {
        val dao = database().library()
        seed(dao)
        val json = BackupEngine(dao).export(prefs)
        val report = restore(dao, json, mutablePreferencesOf())
        assertEquals(2, dao.allHistory().size)
        assertEquals(1, dao.allPlaylists().size)
        assertEquals(3, dao.allEntries().size)
        assertEquals(1, dao.allCues().size)
        assertEquals(60_000L, dao.allListening().single().millis)
        assertEquals(250L, dao.lyricOffsets().single().offset)
        assertEquals(1, dao.all().first { it.id == "/music/a.mp3" }.plays)
        assertEquals(0, report.restored.filterKeys { it != "settings" }.values.sum())
        assertTrue(report.message, report.message.startsWith("Restored"))
        assertTrue(report.skipped.values.sum() > 0)
    }

    @Test
    fun matchesByPathAndSkipsMissingTracks() = runBlocking {
        val source = database().library()
        seed(source)
        val json = BackupEngine(source).export(emptyPreferences())

        // The new device knows a.mp3 under another id, and has no b.mp3 or c.mp3.
        val target = database().library()
        target.synchronize(listOf(track("content-42", "/music/a.mp3")), emptyMap(), emptyList())
        val report = restore(target, json, mutablePreferencesOf())

        assertEquals(listOf("content-42"), target.allHistory().map { it.trackId })
        assertEquals(listOf("content-42"), target.allEntries().map { it.trackId })
        assertEquals("content-42", target.allCues().single().trackId)
        assertTrue(target.all().single().favorite)
        assertTrue(target.allProgress().isEmpty())
        assertEquals(2, report.skipped["playlist entries"])
        assertEquals(1, report.skipped["history"])
        assertEquals(1, report.skipped["progress"])
        assertTrue(report.message.contains("Skipped"))
    }

    @Test
    fun keepsPlaylistsThatShareAName() = runBlocking {
        val source = database().library()
        seed(source)
        val older = source.restorePlaylist(Playlist(name = "Road", created = 1))
        source.restoreEntries(listOf(Entry(older, 0, "/music/c.mp3")))
        val json = BackupEngine(source).export(emptyPreferences())
        val target = database().library()
        target.synchronize(
            listOf(track("/music/a.mp3"), track("/music/b.mp3"), track("/music/c.mp3")),
            emptyMap(),
            emptyList(),
        )
        restore(target, json, mutablePreferencesOf())
        assertEquals(listOf("Road", "Road"), target.allPlaylists().map { it.name })
        restore(target, json, mutablePreferencesOf())
        assertEquals(2, target.allPlaylists().size)
        assertEquals(4, target.allEntries().size)
    }

    @Test
    fun rejectsForeignAndNewerFiles() = runBlocking {
        val dao = database().library()
        val foreign = runCatching { restore(dao, JSONObject("{}"), mutablePreferencesOf()) }
        assertEquals("Not an Echo backup", foreign.exceptionOrNull()?.message)
        val newer = JSONObject().put("format", BackupFormat.NAME).put("version", 99)
        val result = runCatching { restore(dao, newer, mutablePreferencesOf()) }
        assertEquals("Backup comes from a newer Echo", result.exceptionOrNull()?.message)
    }

    private suspend fun restore(
        dao: LibraryDao,
        json: JSONObject,
        into: MutablePreferences,
        granted: Set<String>,
    ) = BackupEngine(dao).restore(JSONObject(json.toString()), { it in granted }) { it(into) }

    @Test
    fun restoresFolderRulesAndTheWhitelistWithThem() = runBlocking {
        val source = database().library()
        seed(source)
        source.save(FolderRule("/storage/emulated/0/Music", null, Mode.MUSIC))
        source.save(FolderRule("/storage/emulated/0/Music/Voice", null, Mode.EXCLUDE))
        source.save(
            FolderRule("/storage/1234-5678/Podcasts", "content://tree/podcasts", Mode.PODCAST)
        )
        val json = BackupEngine(source).export(prefs)
        assertEquals(3, json.getJSONArray("folderRules").length())

        val target = database().library()
        target.save(FolderRule("/storage/emulated/0/Music", null, Mode.AUTO))
        val settings = mutablePreferencesOf()
        val report = restore(target, json, settings, granted = emptySet())
        val rules = target.allRules().associateBy { it.path }
        assertEquals(3, rules.size)
        // A rule already on this device wins over the backup's.
        assertEquals(Mode.AUTO, rules.getValue("/storage/emulated/0/Music").mode)
        assertEquals("content://tree/podcasts", rules.getValue("/storage/1234-5678/Podcasts").tree)
        assertEquals(2, report.restored["folder rules"])
        assertTrue(report.message, report.message.endsWith("1 folder needs access again"))
        assertEquals(true, settings[Keys.whitelist])
        assertNull(settings[Keys.appIcon])

        val again = restore(target, json, mutablePreferencesOf(), granted = emptySet())
        assertEquals(3, target.allRules().size)
        assertNull(again.restored["folder rules"])
        assertFalse(again.message.contains("access again"))
    }

    @Test
    fun whitelistNeedsAReadableIncludedFolder() = runBlocking {
        val source = database().library()
        source.save(FolderRule("/sd/Music", "content://tree/music", Mode.MUSIC))
        source.save(FolderRule("/sd/Other", null, Mode.EXCLUDE))
        val json = BackupEngine(source).export(prefs)

        val locked = mutablePreferencesOf()
        restore(database().library(), json, locked, granted = emptySet())
        assertNull("Would hide the whole library", locked[Keys.whitelist])

        val open = mutablePreferencesOf()
        restore(database().library(), json, open, granted = setOf("content://tree/music"))
        assertEquals(true, open[Keys.whitelist])
    }

    @Test
    fun restoresTheQueueOnlyIntoAnEmptyOne() = runBlocking {
        val source = database().library()
        seed(source)
        val queue = listOf("/music/a.mp3", "/music/b.mp3", "/music/c.mp3")
        val encoded = org.json.JSONArray(queue).toString()
        // Saving a queue marks the others inactive, so the active one goes last.
        source.checkpoint(SavedQueue("Main", "[\"/music/a.mp3\"]", 0, 1, 20, false, false))
        source.checkpoint(SavedQueue("Gym", encoded, 2, 4200, 24, true, true))
        val json = BackupEngine(source).export(emptyPreferences())

        // The new device knows b and c under other ids, and has no a.
        val target = database().library()
        target.synchronize(
            listOf(track("content-b", "/music/b.mp3"), track("content-c", "/music/c.mp3")),
            emptyMap(),
            emptyList(),
        )
        val report = restore(target, json, mutablePreferencesOf())
        // The active queue was exported; it lands in the target's active queue.
        val saved = target.queues().single { it.active }
        assertEquals("Main", saved.name)
        assertEquals("[\"content-b\",\"content-c\"]", saved.ids)
        assertEquals(1, saved.cursor)
        assertEquals(4200L, saved.position)
        assertEquals(2, report.restored["queued tracks"])

        target.checkpoint(SavedQueue("Main", "[\"content-c\"]", 0, 7, 20, false, true))
        val again = restore(target, json, mutablePreferencesOf())
        assertEquals("[\"content-c\"]", target.queues().single { it.active }.ids)
        assertEquals(1, again.skipped["queue"])
    }

    @Test
    fun exportsAQueueSavedBeforeVersionOneFive() = runBlocking {
        val source = database().library()
        seed(source)
        val encoded = org.json.JSONArray(listOf("/music/a.mp3")).toString()
        source.save(Transport(queue = encoded, index = 0, position = 900))
        val queue = BackupEngine(source).export(emptyPreferences()).getJSONObject("queue")
        assertEquals("/music/a.mp3", queue.getJSONArray("tracks").getString(0))
        assertEquals(900L, queue.getLong("position"))
    }

    @Test
    fun readsVersionOneFilesWithoutTheNewSections() = runBlocking {
        val source = database().library()
        seed(source)
        source.save(FolderRule("/music", null, Mode.MUSIC))
        val json = BackupEngine(source).export(prefs)
        json.remove("folderRules")
        json.remove("queue")
        val target = database().library()
        target.synchronize(listOf(track("/music/a.mp3")), emptyMap(), emptyList())
        val settings = mutablePreferencesOf()
        val report = restore(target, json, settings)
        assertTrue(target.allRules().isEmpty())
        assertTrue(target.queues().isEmpty())
        assertNull(settings[Keys.whitelist])
        assertTrue(target.all().single().favorite)
        assertTrue(report.message, report.message.startsWith("Restored"))
    }
}
