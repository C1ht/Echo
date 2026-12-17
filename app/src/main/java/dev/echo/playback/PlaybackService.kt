package dev.echo.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import androidx.datastore.preferences.core.*
import androidx.glance.appwidget.updateAll
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import dagger.hilt.android.AndroidEntryPoint
import dev.echo.data.local.*
import dev.echo.data.repository.*
import dev.echo.widget.EchoWidget
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.json.JSONArray

const val SLEEP_FADE_MS = 20_000L

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaLibraryService(), Player.Listener {
    @Inject lateinit var db: LibraryDao
    @Inject lateinit var repository: LibraryRepository
    @Inject lateinit var bridge: Playback
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writes =
        kotlinx.coroutines.channels.Channel<suspend () -> Unit>(
            kotlinx.coroutines.channels.Channel.UNLIMITED
        )
    private val writer =
        CoroutineScope(Dispatchers.IO).launch {
            for (write in writes) runCatching { write() }
                .onFailure { android.util.Log.e("Echo", "Playback save failed", it) }
        }
    internal lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession
    private var catalog = Catalog()
    private var prefs: Preferences = emptyPreferences()
    private var rack = Effects()
    private val crossfade = Crossfade { buildPlayer(false) }
    private var deadline = 0L
    private var section: SectionLoop? = null
    private var fadeStart: Long? = null
    private val wakeTicker = Channel<Unit>(Channel.CONFLATED)
    private val shake = Shake()
    private var shaking = false
    private val sensors by lazy { getSystemService(android.hardware.SensorManager::class.java) }
    private val shakeListener =
        object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                // Count shakes only while audio plays, so a jolt in a pocket never resumes it.
                if (
                    shake.sample(e.values[0], e.values[1], e.values[2], SystemClock.elapsedRealtime()) &&
                        player.isPlaying
                )
                    extendSleep()
            }

            override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) = Unit
        }

    // Listen to the accelerometer only while a sleep timer runs and the option is on.
    private fun watchShake() {
        val want = deadline != 0L && prefs[Keys.shake] != false
        if (want == shaking) return
        shaking = want
        val manager = sensors ?: return
        if (want)
            manager.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)?.let {
                manager.registerListener(shakeListener, it, android.hardware.SensorManager.SENSOR_DELAY_UI)
            }
        else manager.unregisterListener(shakeListener)
    }

    /** Shake while the timer runs: ten more minutes, confirmed with a short buzz. */
    private fun extendSleep() {
        val now = SystemClock.elapsedRealtime()
        deadline =
            when {
                deadline > 0 -> maxOf(deadline, now) + 10 * 60_000L
                deadline < 0 ->
                    now + ((player.duration - player.currentPosition).coerceAtLeast(0) /
                        player.playbackParameters.speed).toLong() + 10 * 60_000L
                else -> return
            }
        player.pauseAtEndOfMediaItems = false
        runCatching {
            @Suppress("DEPRECATION")
            val vibrator = getSystemService(android.os.Vibrator::class.java)
            vibrator?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 60, 80, 60), -1))
        }
        wakeTicker.trySend(Unit)
    }

    fun loop(action: LoopAction) {
        if (player.currentMediaItem == null) return
        val pos = player.currentPosition.coerceAtLeast(0)
        section =
            when (action) {
                LoopAction.START -> SectionLoop(pos)
                LoopAction.END -> section?.closeAt(pos)
                LoopAction.CLEAR -> null
            }
        crossfade.cancel()
        val active = section
        if (action == LoopAction.END && active?.end != null) player.seekTo(active.start)
        bridge.mutable.value = bridge.mutable.value.copy(loop = section)
        wakeTicker.trySend(Unit)
    }

    fun loopBetween(start: Long, end: Long?) {
        if (player.currentMediaItem == null) return
        val a = start.coerceAtLeast(0)
        section = end?.let { SectionLoop(minOf(a, it)).closeAt(maxOf(a, it)) } ?: SectionLoop(a)
        crossfade.cancel()
        val active = section
        val pos = player.currentPosition
        if (active?.end != null && (pos < active.start || pos >= active.end))
            player.seekTo(active.start)
        bridge.mutable.value = bridge.mutable.value.copy(loop = section)
        wakeTicker.trySend(Unit)
    }

    private fun resumeAt(position: Long) =
        (position - (prefs[Keys.resumeBack] ?: 0).coerceIn(0, 30) * 1000L).coerceAtLeast(0)

    private var lastSave = 0L
    private var pendingCount = true
    private var queue = listOf<String>()
    private var encodedQueue: Pair<List<String>, String>? = null
    private var message: String? = null
    private var clicks = 0
    private var keyJob: Job? = null
    private var restored = false
    private val current
        get() = catalog.index[player.currentMediaItem?.mediaId]

    private val attributes =
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

    private var silenceLevel = SilenceLevel.Normal

    // The silence threshold is fixed when the audio sink is built, so each player gets the level
    // in force at that moment and a change rebuilds the player (see rebuildPlayer).
    private fun buildPlayer(focus: Boolean): ExoPlayer {
        val level = silenceLevel
        val renderers =
            object : DefaultRenderersFactory(this) {
                override fun buildAudioSink(
                    context: android.content.Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean,
                ) =
                    androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessorChain(
                            androidx.media3.exoplayer.audio.DefaultAudioSink
                                .DefaultAudioProcessorChain(
                                    arrayOf(),
                                    level.processor(),
                                    androidx.media3.common.audio.SonicAudioProcessor(),
                                )
                        )
                        .build()
            }
        return ExoPlayer.Builder(
                this,
                renderers
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                    .setEnableDecoderFallback(true),
            )
            .setAudioAttributes(attributes, focus)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }

    /** Swap in a fresh player with the same queue, position and state (used for the sink). */
    private fun rebuildPlayer() {
        crossfade.cancel()
        val old = player
        val next = buildPlayer(false)
        val items = List(old.mediaItemCount) { old.getMediaItemAt(it) }
        if (items.isNotEmpty()) {
            next.setMediaItems(items, old.currentMediaItemIndex, old.currentPosition.coerceAtLeast(0))
            next.prepare()
        }
        // Keep the same shuffled order, so "up next" does not change under the listener.
        val timeline = old.currentTimeline
        if (old.shuffleModeEnabled && items.isNotEmpty() && timeline.windowCount == items.size) {
            val order = mutableListOf<Int>()
            var i = timeline.getFirstWindowIndex(true)
            while (i != C.INDEX_UNSET && order.size < items.size) {
                order += i
                i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
            if (order.size == items.size)
                next.setShuffleOrder(
                    androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(
                        order.toIntArray(),
                        SystemClock.elapsedRealtime(),
                    )
                )
        }
        next.repeatMode = old.repeatMode
        next.shuffleModeEnabled = old.shuffleModeEnabled
        next.pauseAtEndOfMediaItems = old.pauseAtEndOfMediaItems
        next.playbackParameters = old.playbackParameters
        next.skipSilenceEnabled = old.skipSilenceEnabled
        next.volume = old.volume
        val resume = old.playWhenReady
        old.removeListener(this)
        rack.release()
        player = next
        session.setPlayer(next)
        old.release()
        next.setAudioAttributes(attributes, true)
        // Listen only now, so loading the same queue does not count as a new play.
        next.addListener(this)
        next.playWhenReady = resume
        configure()
        wakeTicker.trySend(Unit)
    }

    override fun onCreate() {
        super.onCreate()
        player = buildPlayer(true)
        player.addListener(this)
        val builder =
            MediaLibrarySession.Builder(
                this,
                player,
                object : AutoBrowser(scope, repository, db) {
                    override fun onMediaButtonEvent(
                        session: MediaSession,
                        controllerInfo: MediaSession.ControllerInfo,
                        intent: Intent,
                    ): Boolean {
                        @Suppress("DEPRECATION")
                        val event =
                            intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                                ?: return false
                        if (
                            event.keyCode !in
                                listOf(
                                    KeyEvent.KEYCODE_HEADSETHOOK,
                                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                )
                        )
                            return false
                        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                            clicks++
                            keyJob?.cancel()
                            keyJob =
                                scope.launch {
                                    delay(310)
                                    when (clicks) {
                                        1 -> toggle()
                                        2 -> player.seekToNextMediaItem()
                                        else -> player.seekToPreviousMediaItem()
                                    }
                                    clicks = 0
                                }
                        }
                        return true
                    }
                },
            )
        // Target the activity itself: the launcher alias can change while playback runs.
        builder.setSessionActivity(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, dev.echo.MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        )
        session = builder.build()
        bridge.service = this
        repository.observe()
        scope.launch {
            bridge.state
                .map { it.id to it.playing }
                .distinctUntilChanged()
                .collect {
                    runCatching { EchoWidget().updateAll(this@PlaybackService) }
                    runCatching {
                        dev.echo.widget.TurntableWidget().updateAll(this@PlaybackService)
                    }
                    runCatching { dev.echo.widget.AlbumCardWidget().updateAll(this@PlaybackService) }
                }
        }
        scope.launch {
            repository.options.collect {
                if (
                    prefs[Keys.fade] != it[Keys.fade] ||
                        prefs[Keys.musicSpeed] != it[Keys.musicSpeed] ||
                        prefs[Keys.gapless] != it[Keys.gapless]
                )
                    crossfade.cancel()
                prefs = it
                val level = SilenceLevel.of(it)
                if (level != silenceLevel) {
                    silenceLevel = level
                    rebuildPlayer()
                }
                configure()
            }
        }
        scope.launch {
            repository.catalog.collect {
                catalog = it
                if (!restored && it.tracks.isNotEmpty()) {
                    restored = true
                    resume(it)
                }
            }
        }
        // Run after Media3 finishes dispatching callbacks, including on an early wake.
        scope.launch(Dispatchers.Main) {
            while (isActive) {
                tick()
                val remaining =
                    ((player.duration - player.currentPosition) / player.playbackParameters.speed)
                        .toLong()
                val interval =
                    when {
                        !player.isPlaying -> 300L
                        section?.end != null || fadeStart != null -> 30L
                        remaining in 1..15000 || deadline > 0 -> 40L
                        else -> 180L
                    }
                withTimeoutOrNull(interval) { wakeTicker.receive() }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        session.takeIf {
            controllerInfo.isTrusted ||
                controllerInfo.uid == applicationInfo.uid ||
                it.isAutoCompanionController(controllerInfo) ||
                it.isAutomotiveController(controllerInfo)
        }

    fun start(list: List<Track>, index: Int, shuffle: Boolean) {
        val i = index.coerceIn(list.indices)
        val track = list[i]
        val pos =
            if (track.podcast)
                resumeAt(catalog.progress[track.id]?.takeUnless { it.done }?.position ?: 0)
            else 0
        message = null
        player.shuffleModeEnabled = shuffle
        if (track.podcast) player.repeatMode = Player.REPEAT_MODE_OFF
        player.setMediaItems(list.map(Track::item), i, pos)
        player.prepare()
        player.play()
    }

    fun toggle() {
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) player.pause()
        else {
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(0)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }

    fun sleep(minutes: Int) {
        deadline =
            if (minutes > 0) SystemClock.elapsedRealtime() + minutes * 60000L else minutes.toLong()
        player.pauseAtEndOfMediaItems = minutes < 0
        crossfade.cancel()
    }

    private fun configure() {
        val t = current
        val speed =
            if (t?.podcast == true) (prefs[Keys.speed(t.folder)] ?: 20).coerceIn(10, 60) / 20f
            else (prefs[Keys.musicSpeed] ?: 20).coerceIn(10, 60) / 20f
        player.playbackParameters = PlaybackParameters(speed, pitchRatio(prefs[Keys.pitch] ?: 0))
        // DefaultAudioSink's processor chain routes this to SilenceSkippingAudioProcessor.
        player.skipSilenceEnabled = prefs[Keys.silence] == true
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (player.isPlaying) section?.restartAt(player.currentPosition)?.let { player.seekTo(it) }
        val left = player.duration - player.currentPosition
        val realTimeLeft = (left / player.playbackParameters.speed).toLong()
        val remaining =
            when {
                deadline < 0 && player.duration > 0 ->
                    (left / player.playbackParameters.speed).toLong()
                deadline > 0 -> deadline - now
                else -> Long.MAX_VALUE
            }
        if (remaining <= 0) {
            player.pause()
            sleep(0)
        }
        watchShake()
        val fade =
            fadeStart?.let { started ->
                if (!player.isPlaying) return@let 0f
                val progress =
                    ((now - started) / (prefs[Keys.fadeIn] ?: 0).coerceAtLeast(1).toFloat())
                        .coerceIn(0f, 1f)
                if (progress >= 1f) fadeStart = null
                progress
            } ?: 1f
        // The sleep timer fades out over its last 20 seconds.
        val timer = (remaining / SLEEP_FADE_MS.toFloat()).coerceIn(0f, 1f) * fade
        val t = current
        val normal = rack.apply(player, prefs, t) * timer
        val next = player.nextMediaItemIndex
        val target = if (next >= 0) catalog.index[player.getMediaItemAt(next).mediaId] else null
        if (
            t != null &&
                target != null &&
                player.isPlaying &&
                deadline >= 0 &&
                section == null &&
                realTimeLeft in 1..14500 &&
                (prefs[Keys.fade] ?: 0) > 0
        ) {
            val swap = crossfade.tick(player, realTimeLeft, t, target, prefs, normal, timer)
            if (swap != null) {
                val old = player
                old.removeListener(this)
                player = swap.first
                session.setPlayer(player)
                rack.release()
                old.release()
                player.setAudioAttributes(attributes, true)
                player.addListener(this)
                rack = swap.second
                pendingCount = true
                configure()
                count()
                store()
            }
        } else {
            crossfade.cancel()
            if (player.volume != normal) player.volume = normal
        }
        if (player.isPlaying && now - lastSave >= 3000) store()
        val state =
            Now(
                queue,
                player.currentMediaItemIndex,
                player.currentPosition,
                player.duration.takeIf { it > 0 } ?: t?.duration ?: 0,
                player.isPlaying,
                player.shuffleModeEnabled,
                player.repeatMode,
                if (deadline > 0) remaining.coerceAtLeast(0) else deadline,
                message,
                section,
                player.nextMediaItemIndex,
            )
        bridge.mutable.value = state
    }

    private fun progress(id: String?, position: Long, ended: Boolean = false) {
        val t = catalog.index[id] ?: return
        if (!t.podcast) return
        val done =
            ended ||
                (t.duration > 0 && position >= t.duration * 95 / 100) ||
                catalog.progress[id]?.done == true
        val value = PodcastProgress(t.id, position, done, System.currentTimeMillis())
        writes.trySend { db.save(value) }
    }

    private var measured: String? = null
    private var measuredAt = 0L

    // Count one wall-clock interval, even when two decoders overlap or the user seeks.
    private fun measure() {
        val now = SystemClock.elapsedRealtime()
        val previous = measured
        val delta = now - measuredAt
        if (previous != null && delta > 0) {
            val month = java.time.YearMonth.now().toString()
            writes.trySend { db.listened(previous, month, delta) }
        }
        measuredAt = now
        measured = if (player.isPlaying) player.currentMediaItem?.mediaId else null
    }

    /** Loads the saved queue into an empty player, as at startup or after a backup restore. */
    private suspend fun resume(catalog: Catalog) {
        val saved = db.transport()
        if (saved != null && player.mediaItemCount == 0) {
            val array = JSONArray(saved.queue)
            val ids = List(array.length()) { i -> array.getString(i) }
            val items = ids.mapNotNull(catalog.index::get)
            if (items.isNotEmpty()) {
                val i =
                    ids.take(saved.index)
                        .count(catalog.index::containsKey)
                        .coerceAtMost(items.lastIndex)
                player.setMediaItems(
                    items.map(Track::item),
                    i,
                    if (items[i].id == ids.getOrNull(saved.index)) saved.position else 0,
                )
                player.prepare()
            }
        }
    }

    /** A backup restore may have saved a queue; load it now if nothing is queued. */
    internal fun resumeSaved() {
        scope.launch { resume(repository.catalog.first()) }
    }

    private fun store() {
        measure()
        lastSave = SystemClock.elapsedRealtime()
        val ids = queue
        val index = player.currentMediaItemIndex
        val pos = player.currentPosition.coerceAtLeast(0)
        progress(player.currentMediaItem?.mediaId, pos, player.playbackState == Player.STATE_ENDED)
        writes.trySend {
            val encoded =
                encodedQueue?.takeIf { it.first === ids }?.second
                    ?: JSONArray(ids).toString().also { encodedQueue = ids to it }
            db.save(Transport(queue = encoded, index = index, position = pos))
        }
    }

    private fun count() {
        measure()
        if (pendingCount && player.isPlaying) {
            val id = player.currentMediaItem?.mediaId ?: return
            pendingCount = false
            writes.trySend { db.played(id, System.currentTimeMillis()) }
        }
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
            crossfade.cancel()
            queue = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
            store()
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        section = null
        pendingCount = true
        message = null
        crossfade.cancel()
        configure()
        val t = current
        if (
            t?.podcast == true &&
                player.currentPosition == 0L &&
                reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        )
            catalog.progress[t.id]
                ?.takeUnless { it.done }
                ?.let { player.seekTo(resumeAt(it.position)) }
        count()
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        crossfade.cancel()
        val skipped = oldPosition.mediaItem?.mediaId
        if (
            skipped != null &&
                earlySkip(
                    reason,
                    skipped,
                    newPosition.mediaItem?.mediaId,
                    oldPosition.positionMs,
                    catalog.index[skipped]?.podcast != false,
                    player.playWhenReady,
                )
        ) {
            val skip =
                Skip(
                    trackId = skipped,
                    time = System.currentTimeMillis(),
                    position = oldPosition.positionMs,
                )
            writes.trySend { db.addSkip(skip) }
        }
        if (
            oldPosition.mediaItemIndex != newPosition.mediaItemIndex ||
                oldPosition.mediaItem != newPosition.mediaItem
        )
            progress(
                oldPosition.mediaItem?.mediaId,
                oldPosition.positionMs,
                reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION,
            )
        if (reason == Player.DISCONTINUITY_REASON_SEEK && !player.isPlaying) store()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady && (prefs[Keys.fadeIn] ?: 0) > 0) {
            player.volume = 0f
            fadeStart = SystemClock.elapsedRealtime()
        } else fadeStart = null
        if (!playWhenReady) {
            if (deadline < 0 && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
                sleep(0)
            store()
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            if (fadeStart != null) fadeStart = SystemClock.elapsedRealtime()
            wakeTicker.trySend(Unit)
            count()
        } else {
            crossfade.cancel()
            store()
        }
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        crossfade.cancel()
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        crossfade.cancel()
    }

    override fun onPlayerError(error: PlaybackException) {
        message = error.errorCodeName
    }

    override fun onDestroy() {
        if (player.mediaItemCount > 0) store()
        bridge.service = null
        bridge.mutable.value = bridge.mutable.value.copy(playing = false, sleep = 0)
        scope.cancel()
        writes.close()
        crossfade.cancel()
        rack.release()
        if (shaking) sensors?.unregisterListener(shakeListener)
        player.removeListener(this)
        session.release()
        player.release()
        super.onDestroy()
    }
}
