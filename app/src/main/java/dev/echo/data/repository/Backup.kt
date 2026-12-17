package dev.echo.data.repository

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.*
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.echo.data.local.*
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/** Versioned JSON form of an Echo backup. Bump [VERSION] when the layout changes. */
object BackupFormat {
    const val NAME = "echo-backup"
    const val VERSION = 1

    /**
     * Preferences tied to this device, so restore skips them: the launcher alias, and the folder
     * whitelist, which would hide the whole library unless folder rules that include something
     * come with it. Restore passes "whitelist" in `allow` only then.
     */
    val deviceOnly = setOf("appIcon", "whitelist")

    fun preferences(prefs: Preferences): JSONArray {
        val out = JSONArray()
        for ((key, value) in prefs.asMap().entries.sortedBy { it.key.name }) {
            val (type, encoded) =
                when (value) {
                    is Boolean -> "boolean" to value
                    is Int -> "int" to value
                    is Long -> "long" to value
                    is Float -> "float" to value.toDouble()
                    is Double -> "double" to value
                    is String -> "string" to value
                    is Set<*> -> "strings" to JSONArray(value.map { it.toString() }.sorted())
                    else -> continue
                }
            out.put(JSONObject().put("key", key.name).put("type", type).put("value", encoded))
        }
        return out
    }

    /** Writes every stored preference into [target], keeping each value's original type. */
    fun apply(rows: JSONArray?, target: MutablePreferences, allow: Set<String> = emptySet()): Int {
        var count = 0
        for (i in 0 until (rows?.length() ?: 0)) {
            val row = rows!!.optJSONObject(i) ?: continue
            val name = row.optString("key")
            if (name.isEmpty() || (name in deviceOnly && name !in allow) || !row.has("value"))
                continue
            when (row.optString("type")) {
                "boolean" -> target[booleanPreferencesKey(name)] = row.getBoolean("value")
                "int" -> target[intPreferencesKey(name)] = row.getInt("value")
                "long" -> target[longPreferencesKey(name)] = row.getLong("value")
                "float" -> target[floatPreferencesKey(name)] = row.getDouble("value").toFloat()
                "double" -> target[doublePreferencesKey(name)] = row.getDouble("value")
                "string" -> target[stringPreferencesKey(name)] = row.getString("value")
                "strings" -> {
                    val items = row.getJSONArray("value")
                    target[stringSetPreferencesKey(name)] =
                        (0 until items.length()).map { items.getString(it) }.toSet()
                }
                else -> continue
            }
            count++
        }
        return count
    }
}

/** What a restore changed, per kind of data. */
data class BackupReport(
    val restored: Map<String, Int>,
    val skipped: Map<String, Int>,
    val notes: List<String> = emptyList(),
) {
    val message: String
        get() {
            val done =
                restored.filterValues { it > 0 }.entries.joinToString { "${it.value} ${it.key}" }
            val missed = skipped.values.sum()
            return (if (done.isEmpty()) "Nothing new to restore" else "Restored $done") +
                (if (missed > 0) " · Skipped $missed already present or not in library" else "") +
                notes.joinToString("") { " · $it" }
        }
}

/** Builds and merges backups. Pure database and JSON work, so it runs in unit tests. */
class BackupEngine(private val dao: LibraryDao) {
    suspend fun export(prefs: Preferences, created: Long = System.currentTimeMillis()): JSONObject {
        val tracks = dao.backupTracks()
        val playlists = dao.allPlaylists()
        val entries = dao.allEntries().groupBy { it.playlistId }
        val history = dao.allHistory()
        val listening = dao.allListening()
        val progress = dao.allProgress()
        val cues = dao.allCues()
        val offsets = dao.lyricOffsets().filter { it.offset != 0L }
        val rules = dao.allRules()
        // The playing queue: the active saved queue, or the pre-1.5 Transport row before any.
        val active =
            dao.queues().firstOrNull { it.active }
                ?: dao.transport()?.let {
                    SavedQueue("Main", it.queue, it.index, it.position, 0, false, true)
                }
        val queue =
            active
                ?.let { runCatching { JSONArray(it.ids) }.getOrNull() }
                ?.let { a -> (0 until a.length()).map { a.optString(it) } }
                .orEmpty()
        val used =
            entries.values.flatten().map { it.trackId }.toHashSet() +
                history.map { it.trackId } +
                listening.map { it.trackId } +
                progress.map { it.id } +
                cues.map { it.trackId } +
                offsets.map { it.id } +
                queue
        fun <T> array(items: List<T>, row: (T) -> JSONObject) =
            JSONArray().apply { items.forEach { put(row(it)) } }
        return JSONObject()
            .put("format", BackupFormat.NAME)
            .put("version", BackupFormat.VERSION)
            .put("created", created)
            .put(
                "tracks",
                array(tracks.filter { it.id in used || it.favorite || it.plays > 0 }) {
                    JSONObject()
                        .put("id", it.id)
                        .put("path", it.path)
                        .put("favorite", it.favorite)
                        .put("plays", it.plays)
                        .put("lastPlayed", it.lastPlayed)
                },
            )
            .put(
                "playlists",
                array(playlists.sortedBy { it.created }) { list ->
                    JSONObject()
                        .put("name", list.name)
                        .put("created", list.created)
                        .put("tracks", JSONArray(entries[list.id].orEmpty().map { it.trackId }))
                },
            )
            .put(
                "history",
                array(history) { JSONObject().put("track", it.trackId).put("time", it.time) },
            )
            .put(
                "listening",
                array(listening) {
                    JSONObject()
                        .put("track", it.trackId)
                        .put("month", it.month)
                        .put("millis", it.millis)
                },
            )
            .put(
                "podcastProgress",
                array(progress) {
                    JSONObject()
                        .put("track", it.id)
                        .put("position", it.position)
                        .put("done", it.done)
                        .put("updated", it.updated)
                },
            )
            .put(
                "hotCues",
                array(cues) {
                    JSONObject()
                        .put("track", it.trackId)
                        .put("position", it.position)
                        .put("color", it.color)
                },
            )
            .put(
                "lyricOffsets",
                array(offsets) { JSONObject().put("track", it.id).put("offset", it.offset) },
            )
            .put(
                "folderRules",
                array(rules) {
                    JSONObject()
                        .put("path", it.path)
                        .put("tree", it.tree ?: JSONObject.NULL)
                        .put("mode", it.mode.name)
                },
            )
            .apply {
                if (active != null && queue.isNotEmpty())
                    put(
                        "queue",
                        JSONObject()
                            .put("tracks", JSONArray(queue))
                            .put("index", active.cursor)
                            .put("position", active.position),
                    )
            }
            .put("preferences", BackupFormat.preferences(prefs))
    }

    /**
     * Merges [json] into the library. Tracks match by id, then by file path. Rows already present
     * are left alone, so restoring the same file twice changes nothing. Folder rules merge by path;
     * [hasAccess] says whether a rule's SAF tree URI is still granted on this device. The saved
     * queue is restored only into an empty queue.
     */
    suspend fun restore(
        json: JSONObject,
        hasAccess: (String) -> Boolean = { true },
        editPreferences: suspend ((MutablePreferences) -> Unit) -> Unit,
    ): BackupReport {
        require(json.optString("format") == BackupFormat.NAME) { "Not an Echo backup" }
        val version = json.optInt("version", 0)
        require(version in 1..BackupFormat.VERSION) {
            if (version > BackupFormat.VERSION) "Backup comes from a newer Echo"
            else "Backup is damaged"
        }
        val restored = linkedMapOf<String, Int>()
        val skipped = linkedMapOf<String, Int>()
        fun done(kind: String) = restored.merge(kind, 1, Int::plus)
        fun skip(kind: String) = skipped.merge(kind, 1, Int::plus)
        fun rows(name: String) =
            json.optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }
                ?: emptyList()
        val notes = mutableListOf<String>()
        var whitelist = false

        dao.atomically {
            val local = dao.backupTracks().associateBy { it.id }
            val byPath = local.values.associateBy { it.path }
            val paths = rows("tracks").associate { it.optString("id") to it.optString("path") }
            fun resolve(id: String): String? =
                id.takeIf { it in local } ?: paths[id]?.let { byPath[it]?.id }

            for (row in rows("tracks")) {
                val id = resolve(row.optString("id"))
                if (id == null) {
                    if (row.optBoolean("favorite") || row.optInt("plays") > 0) skip("track stats")
                    continue
                }
                val now = local.getValue(id)
                val favorite = now.favorite || row.optBoolean("favorite")
                val plays = maxOf(now.plays, row.optInt("plays"))
                val last = maxOf(now.lastPlayed, row.optLong("lastPlayed"))
                if (favorite == now.favorite && plays == now.plays && last == now.lastPlayed)
                    continue
                dao.restoreState(id, favorite, plays, last)
                done("track stats")
            }

            // A playlist is the same one when its name and creation time match.
            val lists =
                dao.allPlaylists().map { it.name.trim().lowercase() to it.created }.toHashSet()
            for (row in rows("playlists")) {
                val name = row.optString("name").trim()
                val created = row.optLong("created", System.currentTimeMillis())
                if (name.isEmpty() || !lists.add(name.lowercase() to created)) {
                    skip("playlists")
                    continue
                }
                val source = row.optJSONArray("tracks") ?: JSONArray()
                val ids = (0 until source.length()).mapNotNull { resolve(source.optString(it)) }
                skipped.merge("playlist entries", source.length() - ids.size, Int::plus)
                if (ids.isEmpty() && source.length() > 0) {
                    skip("playlists")
                    continue
                }
                val key =
                    dao.restorePlaylist(
                        Playlist(name = name, created = created)
                    )
                dao.restoreEntries(ids.mapIndexed { i, id -> Entry(key, i, id) })
                done("playlists")
            }

            val heard = dao.allHistory().map { it.trackId to it.time }.toHashSet()
            val plays = mutableListOf<PlayHistory>()
            for (row in rows("history")) {
                val id = resolve(row.optString("track"))
                if (id == null) {
                    skip("history")
                    continue
                }
                val time = row.optLong("time")
                if (!heard.add(id to time)) {
                    skip("history")
                    continue
                }
                plays += PlayHistory(trackId = id, time = time)
            }
            dao.restoreHistory(plays)
            restored.merge("plays", plays.size, Int::plus)

            val months = dao.allListening().associateBy { it.trackId to it.month }.toMutableMap()
            for (row in rows("listening")) {
                val id = resolve(row.optString("track"))
                if (id == null) {
                    skip("listening")
                    continue
                }
                val month = row.optString("month")
                val millis = row.optLong("millis")
                if ((months[id to month]?.millis ?: -1) >= millis) {
                    skip("listening")
                    continue
                }
                months[id to month] = Listening(id, month, millis)
                dao.restoreListening(listOf(Listening(id, month, millis)))
                done("listening months")
            }

            val progress = dao.allProgress().associateBy { it.id }.toMutableMap()
            for (row in rows("podcastProgress")) {
                val id = resolve(row.optString("track"))
                if (id == null) {
                    skip("progress")
                    continue
                }
                val updated = row.optLong("updated")
                if ((progress[id]?.updated ?: Long.MIN_VALUE) >= updated) {
                    skip("progress")
                    continue
                }
                val value =
                    PodcastProgress(id, row.optLong("position"), row.optBoolean("done"), updated)
                progress[id] = value
                dao.restoreProgress(listOf(value))
                done("episode positions")
            }

            val cues = dao.allCues().map { it.trackId to it.position }.toHashSet()
            val newCues = mutableListOf<HotCue>()
            for (row in rows("hotCues")) {
                val id = resolve(row.optString("track"))
                if (id == null) {
                    skip("hot cues")
                    continue
                }
                val position = row.optLong("position")
                if (!cues.add(id to position)) {
                    skip("hot cues")
                    continue
                }
                newCues += HotCue(trackId = id, position = position, color = row.optInt("color"))
            }
            dao.restoreCues(newCues)
            restored.merge("hot cues", newCues.size, Int::plus)

            val offsets = dao.lyricOffsets().associate { it.id to it.offset }
            for (row in rows("lyricOffsets")) {
                val id = resolve(row.optString("track"))
                if (id == null) {
                    skip("lyric offsets")
                    continue
                }
                val offset = row.optLong("offset")
                if (offsets[id] == offset || dao.restoreOffset(id, offset) == 0) {
                skip("lyric offsets")
                continue
            }
                done("lyric offsets")
            }

            val rules = dao.allRules().associateBy { it.path }.toMutableMap()
            var locked = 0
            for (row in rows("folderRules")) {
                val path = row.optString("path")
                val mode = runCatching { Mode.valueOf(row.optString("mode")) }.getOrNull()
                val tree = row.optString("tree").takeIf { it.isNotEmpty() && !row.isNull("tree") }
                if (path.isEmpty() || mode == null || path in rules) {
                    skip("folder rules")
                    continue
                }
                val rule = FolderRule(path, tree, mode)
                dao.save(rule)
                rules[path] = rule
                if (tree != null && mode != Mode.EXCLUDE && !hasAccess(tree)) locked++
                done("folder rules")
            }
            if (locked > 0)
                notes +=
                    if (locked == 1) "1 folder needs access again"
                    else "$locked folders need access again"
            // "Only include selected folders" with nothing readable selected would hide the
            // whole library, so it comes back only with an included folder that can be scanned.
            whitelist =
                rows("folderRules").isNotEmpty() &&
                    rules.values.any { r ->
                        r.mode != Mode.EXCLUDE && (r.tree == null || hasAccess(r.tree))
                    }

            json.optJSONObject("queue")?.let { saved ->
                val live = dao.queues().firstOrNull { it.active }
                val current = live?.ids?.let { runCatching { JSONArray(it) }.getOrNull() }
                val source = saved.optJSONArray("tracks") ?: JSONArray()
                if (current != null && current.length() > 0) {
                    if (source.length() > 0) skip("queue")
                    return@let
                }
                val ids = (0 until source.length()).map { resolve(source.optString(it)) }
                val kept = ids.filterNotNull()
                if (kept.isEmpty()) {
                    if (source.length() > 0) skip("queue")
                    return@let
                }
                val index = saved.optInt("index").coerceIn(0, ids.lastIndex)
                // Point at the same track when it was matched, else at the next one that was.
                val at = ids.take(index).count { it != null }.coerceAtMost(kept.lastIndex)
                val position = if (ids[index] != null) saved.optLong("position") else 0L
                // Into the active queue, which the player loads on resume (see resumeSaved).
                dao.checkpoint(
                    SavedQueue(
                        live?.name ?: "Main",
                        JSONArray(kept).toString(),
                        at,
                        position,
                        live?.speed ?: 0,
                        live?.shuffle ?: false,
                        true,
                    )
                )
                restored.merge("queued tracks", kept.size, Int::plus)
            }
        }

        var settings = 0
        val allow = if (whitelist) setOf("whitelist") else emptySet()
        editPreferences {
            settings = BackupFormat.apply(json.optJSONArray("preferences"), it, allow)
        }
        restored["settings"] = settings
        return BackupReport(restored, skipped.filterValues { it > 0 }, notes)
    }
}

/** Writes and reads backups through the Storage Access Framework. */
class Backup
@Inject
constructor(
    @ApplicationContext private val context: Context,
    dao: LibraryDao,
    private val settings: Settings,
) {
    private val engine = BackupEngine(dao)

    suspend fun write(uri: Uri): String =
        withContext(Dispatchers.IO) {
            val json = engine.export(settings.flow.first())
            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) {
                    "Could not open the backup file"
                }
                .bufferedWriter(Charsets.UTF_8)
                .use { it.write(json.toString(1)) }
            val lists = json.getJSONArray("playlists").length()
            val plays = json.getJSONArray("history").length()
            "Backed up $lists playlists, $plays plays and your settings"
        }

    suspend fun read(uri: Uri): String =
        withContext(Dispatchers.IO) {
            val text =
                requireNotNull(context.contentResolver.openInputStream(uri)) {
                        "Could not open the backup file"
                    }
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            val json = runCatching { JSONObject(text) }.getOrNull()
            requireNotNull(json) { "Not an Echo backup" }
            val granted =
                context.contentResolver.persistedUriPermissions
                    .filter { it.isReadPermission }
                    .map { it.uri.toString() }
                    .toSet()
            engine.restore(json, { it in granted }) { change -> settings.edit(change) }.message
        }
}
