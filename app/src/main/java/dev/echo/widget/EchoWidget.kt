package dev.echo.widget

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.*
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dagger.hilt.*
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.echo.MainActivity
import dev.echo.R
import dev.echo.data.local.*
import dev.echo.playback.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.await
import org.json.JSONArray

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetDependencies {
    fun playback(): Playback

    fun dao(): LibraryDao
}

private fun Context.dependencies() =
    EntryPointAccessors.fromApplication(applicationContext, WidgetDependencies::class.java)

class WidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = EchoWidget()
}

private val command = ActionParameters.Key<String>("command")

class WidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        context.sendPlayback(parameters[command] ?: "toggle")
    }
}

/** Sends "previous", "next" or a play/pause toggle to PlaybackService through a MediaController. */
suspend fun Context.sendPlayback(action: String) {
    // Widget actions run with a receiver context, which may not bind to the playback service.
    val context = applicationContext
    withContext(Dispatchers.Main) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        try {
            val controller = future.await()
            withTimeoutOrNull(3000) {
                context.dependencies().playback().state.first { it.id != null }
            }
            when (action) {
                "previous" -> controller.seekToPreviousMediaItem()
                "next" -> controller.seekToNextMediaItem()
                else ->
                    if (controller.isPlaying) controller.pause()
                    else {
                        if (controller.playbackState == androidx.media3.common.Player.STATE_ENDED)
                            controller.seekToDefaultPosition(0)
                        controller.prepare()
                        controller.play()
                    }
            }
        } finally {
            MediaController.releaseFuture(future)
        }
    }
}

/** The current track, or the one saved in the last queue when the service is not running. */
data class WidgetNow(val track: Track?, val playing: Boolean)

suspend fun Context.widgetNow(): WidgetNow {
    val dependencies = dependencies()
    val state = dependencies.playback().state.value
    val dao = dependencies.dao()
    val key =
        state.id
            ?: dao.transport()?.let {
                runCatching { JSONArray(it.queue).optString(it.index) }.getOrNull()
            }
    val track = key?.takeIf { it.isNotEmpty() }?.let { dao.get(it) }
    return WidgetNow(track, dependencies.playback().service != null && state.playing)
}

/**
 * Widget data that reloads when the track or play state changes. Glance keeps a widget's session
 * alive between updates and only recomposes its content, so data loaded before provideContent
 * would stay stale.
 */
@Composable
fun <T> rememberWidgetData(context: Context, initial: T, load: suspend (WidgetNow) -> T): T {
    val flow = remember {
        context.dependencies().playback().state.map { it.id to it.playing }.distinctUntilChanged()
    }
    val key by flow.collectAsState(null)
    var data by remember { mutableStateOf(initial) }
    LaunchedEffect(key) { if (key != null) data = load(context.widgetNow()) }
    return data
}

class TurntableReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TurntableWidget()
}

class TurntableWidget : EchoWidget(true)

open class EchoWidget(private val vinyl: Boolean = false) : GlanceAppWidget() {
    private class Shown(
        val track: Track?,
        val playing: Boolean,
        val art: android.graphics.Bitmap?,
        val record: android.widget.RemoteViews?,
    )

    private suspend fun shown(context: Context, now: WidgetNow): Shown {
        val art = now.track?.art?.bitmap(context, if (vinyl) 160 else 96)
        val record =
            if (vinyl) turntableViews(context.packageName, turntable(art, now.playing), now.playing)
            else null
        return Shown(now.track, now.playing, art, record)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = shown(context, context.widgetNow())
        provideContent {
            val current = rememberWidgetData(context, first) { shown(context, it) }
            val track = current.track
            val playing = current.playing
            val art = current.art
            val record = current.record
            Row(
                GlanceModifier.fillMaxSize()
                    .cornerRadius(if (vinyl) 28.dp else 40.dp)
                    .background(Color(if (vinyl) 0xff241e2c else 0xff181818))
                    .padding(horizontal = if (vinyl) 10.dp else 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (record != null)
                    Box(GlanceModifier.size(76.dp).clickable(actionStartActivity<MainActivity>())) {
                        AndroidRemoteViews(record, GlanceModifier.fillMaxSize())
                    }
                else
                    Image(
                        if (art == null) ImageProvider(R.drawable.echo) else ImageProvider(art),
                        "Open Echo",
                        GlanceModifier.size(54.dp)
                            .cornerRadius(27.dp)
                            .clickable(actionStartActivity<MainActivity>()),
                        contentScale = ContentScale.Crop,
                    )
                Column(
                    GlanceModifier.defaultWeight()
                        .padding(horizontal = 10.dp)
                        .clickable(actionStartActivity<MainActivity>())
                ) {
                    Text(
                        track?.title ?: "Echo",
                        style =
                            TextStyle(
                                color = ColorProvider(Color.White),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        maxLines = 1,
                    )
                    Text(
                        track?.artist ?: "Open library",
                        style = TextStyle(color = ColorProvider(Color.LightGray), fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
                if (track != null) {
                    Control("previous", R.drawable.ic_widget_previous)
                    Control(
                        if (playing) "pause" else "play",
                        if (playing) R.drawable.ic_widget_pause
                        else R.drawable.ic_widget_play,
                    )
                    Control("next", R.drawable.ic_widget_next)
                }
            }
        }
    }

}

@Composable
internal fun Control(value: String, icon: Int, size: Int = 40) {
    Image(
        ImageProvider(icon),
        value,
        GlanceModifier.size(size.dp)
            .clickable(actionRunCallback<WidgetAction>(actionParametersOf(command to value)))
            .padding((size / 7).dp),
    )
}
