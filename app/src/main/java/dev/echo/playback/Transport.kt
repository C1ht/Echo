package dev.echo.playback

import android.content.*
import androidx.media3.common.*
import androidx.media3.session.*
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.echo.data.local.Track
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.guava.await

data class Now(
    val ids: List<String> = emptyList(),
    val index: Int = 0,
    val position: Long = 0,
    val duration: Long = 0,
    val playing: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = 0,
    val sleep: Long = 0,
    val error: String? = null,
    val loop: SectionLoop? = null,
    val nextIndex: Int = -1,
) {
    val id
        get() = ids.getOrNull(index)
}

fun Track.item(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setAlbumArtist(albumArtist)
                .setTrackNumber(number)
                .setDiscNumber(disc)
                .setMediaType(
                    if (podcast) MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE
                    else MediaMetadata.MEDIA_TYPE_MUSIC
                )
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build()
        )
        .build()

fun episodeQueue(first: Track, tracks: List<Track>, done: Set<String>) =
    listOf(first) +
        tracks
            .filter {
                it.podcast && it.folder == first.folder && it.id != first.id && it.id !in done
            }
            .sortedBy { it.path.lowercase() }
            .let { ordered ->
                val (prior, later) =
                    ordered.partition { it.path.lowercase() < first.path.lowercase() }
                later + prior
            }

@Singleton
class Playback @Inject constructor(@ApplicationContext private val context: Context) :
    dev.echo.data.repository.PlaybackRepository {
    internal val mutable = MutableStateFlow(Now())
    override val connected = MutableStateFlow(false)
    override val state = mutable.asStateFlow()
    internal var service: PlaybackService? = null
    private var controller: MediaController? = null

    override suspend fun connect() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        try {
            controller = future.await()
            connected.value = true
            awaitCancellation()
        } finally {
            connected.value = false
            controller = null
            MediaController.releaseFuture(future)
        }
    }

    override fun play(tracks: List<Track>, index: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        val s = checkNotNull(service) { "Player is connecting" }
        s.start(tracks, index, shuffle)
    }

    override fun toggle() {
        service?.toggle()
    }

    override fun next() {
        service?.player?.seekToNextMediaItem()
    }

    override fun resumeSaved() {
        service?.resumeSaved()
    }

    override fun previous() {
        service?.player?.seekToPreviousMediaItem()
    }

    override fun seek(time: Long) {
        service?.player?.seekTo(time.coerceIn(0, state.value.duration.coerceAtLeast(0)))
    }

    override fun shuffle() {
        service?.player?.apply { shuffleModeEnabled = !shuffleModeEnabled }
    }

    override fun repeat() {
        service?.player?.apply {
            repeatMode =
                when (repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
        }
    }

    override fun loop(action: dev.echo.data.repository.LoopAction) {
        service?.loop(action)
    }

    override fun loopBetween(start: Long, end: Long?) {
        service?.loopBetween(start, end)
    }

    override fun sleep(minutes: Int) {
        service?.sleep(minutes)
    }

    override fun queue(items: List<Track>, next: Boolean) {
        service?.player?.apply {
            addMediaItems(
                if (next && mediaItemCount > 0) currentMediaItemIndex + 1 else mediaItemCount,
                items.map { it.item() },
            )
            if (playbackState == Player.STATE_IDLE) prepare()
        }
    }

    override fun move(a: Int, b: Int) {
        service?.player?.apply {
            if (a in 0 until mediaItemCount && b in 0 until mediaItemCount) moveMediaItem(a, b)
        }
    }

    override fun remove(index: Int) {
        service?.player?.apply { if (index in 0 until mediaItemCount) removeMediaItem(index) }
    }

    override fun jump(index: Int) {
        service?.player?.apply {
            seekToDefaultPosition(index)
            play()
        }
    }
}
