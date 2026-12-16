package dev.echo.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.echo.data.local.*
import dev.echo.data.repository.LoopAction
import dev.echo.domain.usecase.row
import dev.echo.playback.Now
import kotlin.math.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Retain the last angle while paused without scheduling animation frames. */
@Composable
private fun phase(running: Boolean, period: Int): State<Float> {
    val stopped = remember { mutableFloatStateOf(0f) }
    if (!running) return stopped
    val start = remember { stopped.floatValue }
    val phase =
        rememberInfiniteTransition(label = "Ambient motion")
            .animateFloat(
                start,
                start + 360f,
                infiniteRepeatable(tween(period, easing = LinearEasing)),
                label = "Phase",
            )
    DisposableEffect(phase) { onDispose { stopped.floatValue = phase.value % 360f } }
    return phase
}

@Composable
fun ColorFlow(modifier: Modifier, running: Boolean) {
    val angle = phase(running, 26000)
    val color = Accent
    val shade = Tint.current
    val light = Pref.current.themeName() == "Light"
    Canvas(modifier) {
        val theta = angle.value * PI.toFloat() / 180f
        val radius = size.maxDimension * .80f
        val point =
            Offset(size.width * (.5f + .45f * cos(theta)), size.height * (.26f + .22f * sin(theta)))
        drawRect(
            Brush.radialGradient(
                listOf(color.copy(if (light) .19f else .24f), Color.Transparent),
                point,
                radius,
            )
        )
        val second = Offset(size.width - point.x, size.height * .68f - point.y * .63f)
        drawRect(
            Brush.radialGradient(listOf(shade.copy(.89f), Color.Transparent), second, radius * .92f)
        )
    }
}

@Composable
fun AlbumFace(t: Track?, modifier: Modifier, style: String, radius: Int, running: Boolean) {
    if (style != "Vinyl") {
        Art(t, modifier, if (style == "Square") 4 else radius)
        return
    }
    val angle = phase(running, 18000)
    val ink = Accent
    Box(
        modifier.clip(CircleShape).background(Color(0xff100f14)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val r = size.minDimension / 2
            val grooves =
                Brush.sweepGradient(
                    listOf(
                        Color(0xff1a1820),
                        Color(0xff605d67),
                        Color(0xff141316),
                        Color(0xff39373c),
                        Color(0xff19181c),
                        Color(0xff605d67),
                        Color(0xff1a1820),
                    )
                )
            drawCircle(grooves, r * .99f)
            for (i in 0..21) drawCircle(
                Color.Black.copy(.43f),
                r * (.60f + i * .017f),
                style = Stroke(r * .006f),
            )
            drawCircle(ink.copy(.62f), r * .59f, style = Stroke(r * .009f))
        }
        Art(
            t,
            Modifier.fillMaxSize(.57f).graphicsLayer { rotationZ = angle.value }.clip(CircleShape),
            0,
        )
        Box(
            Modifier.fillMaxSize(.061f)
                .background(Color(0xff15151b), CircleShape)
                .border(1.dp, Color.White.copy(.65f), CircleShape)
        )
    }
}

@Composable
fun PlayerCover(t: Track, modifier: Modifier, radius: Int) {
    val vm = VM.current
    val p = Pref.current
    val nav = Nav.current
    val haptic = LocalHapticFeedback.current
    val double = p[Keys.doubleTap] ?: "Favorite"
    val hold = p[Keys.hold] ?: "Queue"
    val style = p[Keys.coverShape] ?: "Rounded"
    val animated = p.motionEnabled()
    val playing = LocalPlaying.current
    var burst by remember(t.id) { mutableIntStateOf(0) }
    val heart = remember(t.id) { Animatable(0f) }
    LaunchedEffect(burst) {
        if (burst > 0 && animated) {
            heart.snapTo(0f)
            heart.animateTo(1f, spring(.48f, 420f))
            delay(180)
            heart.animateTo(0f, tween(170))
        }
    }
    val action by
        rememberUpdatedState<(String) -> Unit> { name ->
            if (p[Keys.haptic] != false && name != "Off")
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            when (name) {
                "Favorite" -> {
                    vm.heart(t)
                    burst++
                }
                "Play or pause" -> vm.audio.toggle()
                "Lyrics" -> nav.lyrics = true
                "Queue",
                "Audio" -> nav.sheet = name
                "Track options" -> nav.options(t.row())
            }
        }
    Box(
        modifier.pointerInput(t.id, double, hold) {
            detectTapGestures(
                onDoubleTap =
                    if (double == "Off") null
                    else {
                        { action(double) }
                    },
                onLongPress =
                    if (hold == "Off") null
                    else {
                        { action(hold) }
                    },
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            t,
            contentKey = { it.id },
            transitionSpec = {
                if (!animated) EnterTransition.None togetherWith ExitTransition.None
                else
                    (slideInHorizontally(spring(.87f, 310f)) { it / 3 } +
                        fadeIn(tween(265))) togetherWith
                        (slideOutHorizontally { -it / 3 } + fadeOut(tween(160)))
            },
            label = "New track",
        ) { track ->
            AlbumFace(track, Modifier.fillMaxSize(), style, radius, playing && animated)
        }
        if (burst > 0 && animated)
            Icon(
                if (t.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                null,
                Modifier.size(104.dp).graphicsLayer {
                    scaleX = heart.value
                    scaleY = heart.value
                    alpha = heart.value.coerceIn(0f, 1f)
                },
                tint = Color.White,
            )
    }
}

@Composable
fun NextCard() {
    val vm = VM.current
    val nav = Nav.current
    val next by
        remember { vm.audio.state.map { it.ids.getOrNull(it.nextIndex) }.distinctUntilChanged() }
            .collectAsStateWithLifecycle(null)
    val track = DB.current.index[next] ?: return
    if (track.id == Active.current?.id) return
    Row(
        Modifier.padding(vertical = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Ink.copy(.075f))
            .cardPress { nav.sheet = "Queue" }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Art(track, Modifier.size(54.dp))
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Label("UP NEXT", color = Accent, size = 11)
            Names(track.title, track.artist)
        }
        Btn(Icons.Rounded.SkipNext, "Play next track") { vm.audio.next() }
    }
}

@Composable
fun LoopPanel(now: Now) {
    val audio = VM.current.audio
    val marker = now.loop
    val ready = marker != null && now.position - marker.start >= 500
    Section("Repeat a section")
    Text(
        if (marker == null) "Set A at the start, then seek or play to B."
        else "A  " + clock(marker.start) + "     B  " + (marker.end?.let { clock(it) } ?: "—"),
        color = Dim,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = { audio.loop(LoopAction.START) }) { Text("Set A") }
        TextButton(enabled = ready, onClick = { audio.loop(LoopAction.END) }) { Text("Set B") }
        TextButton(enabled = marker != null, onClick = { audio.loop(LoopAction.CLEAR) }) {
            Text("Clear loop")
        }
    }
}
