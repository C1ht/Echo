package dev.echo.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(indices = [Index("albumId"), Index("folder"), Index("artist")])
data class Track(
    @PrimaryKey val id: String,
    val uri: String,
    val path: String,
    val folder: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val albumId: String,
    val number: Int,
    val disc: Int,
    val year: Int,
    val genre: String,
    val duration: Long,
    val added: Long,
    val stamp: String,
    val codec: String,
    val kbps: Int,
    val hz: Int,
    val bits: Int,
    val trackGain: Float?,
    val albumGain: Float?,
    val podcast: Boolean,
    val cover: String?,
    val sidecar: String?,
    val favorite: Boolean = false,
    val plays: Int = 0,
    val lastPlayed: Long = 0,
    val available: Boolean = true,
)

@Entity data class Album(@PrimaryKey val id: String, val title: String, val artist: String)

@Entity data class Artist(@PrimaryKey val name: String)

@Entity
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val created: Long,
)

@Entity(
    primaryKeys = ["playlistId", "ordinal"],
    indices = [Index("trackId")],
    foreignKeys =
        [
            ForeignKey(
                entity = Playlist::class,
                parentColumns = ["id"],
                childColumns = ["playlistId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
)
data class Entry(val playlistId: Long, val ordinal: Int, val trackId: String)

@Entity(indices = [Index("trackId")])
data class PlayHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: String,
    val time: Long,
)

@Entity
data class PodcastProgress(
    @PrimaryKey val id: String,
    val position: Long,
    val done: Boolean,
    val updated: Long,
)

enum class Mode {
    AUTO,
    MUSIC,
    PODCAST,
    EXCLUDE,
}

@Entity data class FolderRule(@PrimaryKey val path: String, val tree: String?, val mode: Mode)

@Entity data class Lyrics(@PrimaryKey val id: String, val text: String, val offset: Long)

@Entity
data class Transport(
    @PrimaryKey val key: Int = 1,
    val queue: String,
    val index: Int,
    val position: Long,
)

@Dao
abstract class LibraryDao {
    @Query(
        "SELECT * FROM Track WHERE available ORDER BY albumId, disc, number, title COLLATE NOCASE"
    )
    abstract fun tracks(): Flow<List<Track>>

    @Query("SELECT * FROM Track") abstract suspend fun all(): List<Track>

    @Query("SELECT * FROM Track WHERE id=:id") abstract suspend fun get(id: String): Track?

    @Query("SELECT * FROM Playlist ORDER BY created DESC")
    abstract fun lists(): Flow<List<Playlist>>

    @Query("SELECT * FROM Entry ORDER BY ordinal") abstract fun entries(): Flow<List<Entry>>

    @Query("SELECT * FROM FolderRule") abstract fun rules(): Flow<List<FolderRule>>

    @Query("SELECT * FROM Lyrics") abstract fun lyrics(): Flow<List<Lyrics>>

    @Query("SELECT * FROM PodcastProgress") abstract fun progress(): Flow<List<PodcastProgress>>

    @Query("SELECT * FROM PodcastProgress WHERE id=:id")
    abstract suspend fun resume(id: String): PodcastProgress?

    @Query("SELECT * FROM Transport") abstract suspend fun transport(): Transport?

    @Upsert abstract suspend fun save(value: Transport)

    @Upsert abstract suspend fun save(value: PodcastProgress)

    @Upsert abstract suspend fun save(value: FolderRule)

    @Query("DELETE FROM FolderRule WHERE path=:path") abstract suspend fun forget(path: String)

    @Query("UPDATE Track SET favorite=NOT favorite WHERE id=:id")
    abstract suspend fun heart(id: String)

    @Query("UPDATE Track SET plays=plays+1,lastPlayed=:time WHERE id=:id")
    protected abstract suspend fun count(id: String, time: Long)

    @Insert protected abstract suspend fun log(event: PlayHistory)

    @Transaction
    open suspend fun played(id: String, time: Long) {
        count(id, time)
        log(PlayHistory(trackId = id, time = time))
    }

    @Insert protected abstract suspend fun create(list: Playlist): Long

    @Insert protected abstract suspend fun add(rows: List<Entry>)

    @Query("SELECT COALESCE(MAX(ordinal),-1)+1 FROM Entry WHERE playlistId=:id")
    protected abstract suspend fun next(id: Long): Int

    @Transaction
    open suspend fun playlist(name: String, ids: List<String>, existing: Long? = null) {
        val key = existing ?: create(Playlist(name = name, created = System.currentTimeMillis()))
        val start = next(key)
        add(ids.mapIndexed { i, id -> Entry(key, start + i, id) })
    }

    @Query("DELETE FROM Playlist WHERE id=:id") abstract suspend fun deleteList(id: Long)

    @Query("DELETE FROM Entry WHERE playlistId=:list AND ordinal=:ordinal")
    abstract suspend fun remove(list: Long, ordinal: Int)

    @Query("UPDATE Lyrics SET offset=offset+:delta WHERE id=:id")
    abstract suspend fun shift(id: String, delta: Long)

    @Query("SELECT * FROM Lyrics WHERE id=:id")
    protected abstract suspend fun words(id: String): Lyrics?

    @Upsert protected abstract suspend fun writeLyrics(value: Lyrics)

    @Upsert protected abstract suspend fun write(tracks: List<Track>)

    @Query("UPDATE Track SET available=0 WHERE id IN (:missing)")
    protected abstract suspend fun hide(missing: List<String>)

    @Query("DELETE FROM Album") protected abstract suspend fun clearAlbums()

    @Query("DELETE FROM Artist") protected abstract suspend fun clearArtists()

    @Query(
        "INSERT OR IGNORE INTO Album SELECT albumId,album,albumArtist FROM Track WHERE available"
    )
    protected abstract suspend fun albums()

    @Query(
        "INSERT OR IGNORE INTO Artist SELECT artist FROM Track WHERE available UNION SELECT albumArtist FROM Track WHERE available"
    )
    protected abstract suspend fun artists()

    @Transaction
    open suspend fun synchronize(
        changed: List<Track>,
        texts: Map<String, String>,
        missing: List<String>,
    ) {
        // Re-read user state inside the transaction since playback can continue during a scan.
        write(
            changed.map { t ->
                get(t.id)?.let {
                    t.copy(plays = it.plays, lastPlayed = it.lastPlayed, favorite = it.favorite)
                } ?: t
            }
        )
        texts.forEach { (id, text) -> writeLyrics(Lyrics(id, text, words(id)?.offset ?: 0)) }
        missing.chunked(800).forEach { hide(it) }
        clearAlbums()
        clearArtists()
        albums()
        artists()
    }
}

@Database(
    entities =
        [
            Track::class,
            Album::class,
            Artist::class,
            Playlist::class,
            Entry::class,
            PlayHistory::class,
            PodcastProgress::class,
            FolderRule::class,
            Lyrics::class,
            Transport::class,
        ],
    version = 1,
)
abstract class EchoDb : RoomDatabase() {
    abstract fun library(): LibraryDao
}
