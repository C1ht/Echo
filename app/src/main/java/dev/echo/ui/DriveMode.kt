package dev.echo.ui

import android.content.Context
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import dev.echo.data.local.*
import dev.echo.ui.icons.Close
import dev.echo.ui.icons.Favorite
import dev.echo.ui.icons.Pause
import dev.echo.ui.icons.PlayArrow
import kotlin.math.*
import kotlinx.coroutines.delay

enum class DriveAxis {
    Horizontal,
    Vertical,
}

enum class DriveSwipe {
    Next,
    Previous,
}

/** Gesture rules for drive mode, kept pure so they can be unit tested. */
object DriveGestures {
    /** Locks a drag to one axis once it travels past [slop]. Null while still undecided. */
    fun axis(dx: Float, dy: Float, slop: Float): DriveAxis? {
        if (hypot(dx, dy) < slop) return null
        return if (abs(dx) > abs(dy)) DriveAxis.Horizontal else DriveAxis.Vertical
    }

    /** A swipe to the left (negative dx) skips ahead, to the right goes back. */
    fun swipe(dx: Float, distance: Float): DriveSwipe? =
        when {
            dx <= -distance -> DriveSwipe.Next
            dx >= distance -> DriveSwipe.Previous
            else -> null
        }

    /**
     * Volume after dragging [dy] pixels from [start]. Dragging up (negative dy) raises it, and a
     * drag across [span] pixels covers the whole range.
     */
    fun volume(start: Int, dy: Float, span: Float, max: Int): Int {
        if (max <= 0 || span <= 0f) return start.coerceIn(0, max.coerceAtLeast(0))
        return (start - dy / span * max).roundToInt().coerceIn(0, max)
    }
}

@Composable
fun DriveMode() {
    val nav = Nav.current
    val vm = VM.current
    val t = Active.current
    val playing = LocalPlaying.current
    val track by rememberUpdatedState(t)
    val isPlaying by rememberUpdatedState(playing)
    val prefs = Pref.current
    val view = LocalView.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var volume by remember { mutableIntStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    var showVolume by remember { mutableStateOf(false) }
    val systemPanel by rememberUpdatedState(prefs[Keys.driveSystemVolume] == true)
    var dragging by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf("") }
    var flashes by remember { mutableIntStateOf(0) }
    fun buzz(type: HapticFeedbackType = HapticFeedbackType.LongPress) {
        if (prefs[Keys.haptic] != false) haptic.performHapticFeedback(type)
    }
    fun say(text: String) {
        flash = text
        flashes++
    }
    BackHandler { nav.drive = false }
    DisposableEffect(view) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
    LaunchedEffect(flashes) {
        delay(1100)
        flash = ""
    }
    LaunchedEffect(dragging, volume) {
        if (!dragging) {
            delay(1200)
            showVolume = false
        }
    }
    val slop = with(density) { 24.dp.toPx() }
    val distance = with(density) { 72.dp.toPx() }
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        if (track == null) return@detectTapGestures
                        vm.audio.toggle()
                        buzz()
                        say(if (isPlaying) "Paused" else "Playing")
                    },
                    onDoubleTap = {
                        val current = track ?: return@detectTapGestures
                        vm.heart(current)
                        buzz()
                        say(
                            if (current.favorite) "Removed from favorites"
                            else "Added to favorites"
                        )
                    },
                )
            }
            .pointerInput(max) {
                var dx = 0f
                var dy = 0f
                var axis: DriveAxis? = null
                var start = 0
                detectDragGestures(
                    onDragStart = {
                        dx = 0f
                        dy = 0f
                        axis = null
                        start = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                        volume = start
                    },
                    onDragEnd = {
                        dragging = false
                        if (axis == DriveAxis.Horizontal && track != null)
                            when (DriveGestures.swipe(dx, distance)) {
                                DriveSwipe.Next -> {
                                    vm.audio.next()
                                    buzz()
                                    say("Next")
                                }
                                DriveSwipe.Previous -> {
                                    vm.audio.previous()
                                    buzz()
                                    say("Previous")
                                }
                                null -> {}
                            }
                    },
                    onDragCancel = { dragging = false },
                ) { change, amount ->
                    change.consume()
                    dx += amount.x
                    dy += amount.y
                    if (axis == null) axis = DriveGestures.axis(dx, dy, slop)
                    if (axis == DriveAxis.Vertical) {
                        dragging = true
                        showVolume = true
                        val next = DriveGestures.volume(start, dy, size.height * .6f, max)
                        if (next != volume) {
                            volume = next
                            audio.setStreamVolume(
                                AudioManager.STREAM_MUSIC,
                                next,
                                if (systemPanel) AudioManager.FLAG_SHOW_UI else 0,
                            )
                            buzz(HapticFeedbackType.TextHandleMove)
                        }
                    }
                }
            }
            .semantics {
                contentDescription = "Drive mode controls"
                stateDescription = if (playing) "Playing" else "Paused"
            }
            .systemBarsPadding()
    ) {
        IconButton(
            onClick = { nav.drive = false },
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(64.dp),
        ) {
            Icon(Icons.Rounded.Close, "Exit drive mode", Modifier.size(36.dp), tint = Color.White)
        }
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Icon(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (playing) "Playing" else "Paused",
                Modifier.size(120.dp),
                tint = Color.White,
            )
            Text(
                t?.title ?: "Nothing playing",
                color = Color.White,
                fontSize = 40.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                t?.artist ?: "Start something from your library first",
                color = Color(0xffd6d6d6),
                fontSize = 26.sp,
                lineHeight = 32.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (t?.favorite == true)
                Icon(Icons.Rounded.Favorite, "Favorite", Modifier.size(40.dp), tint = Mint)
        }
        AnimatedVisibility(
            showVolume,
            Modifier.align(Alignment.CenterEnd).padding(end = 18.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.width(22.dp)
                        .fillMaxHeight(.5f)
                        .clip(CircleShape)
                        .background(Color(0xff3a3a3a)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier.fillMaxWidth()
                            .fillMaxHeight(if (max > 0) volume / max.toFloat() else 0f)
                            .background(Color.White)
                    )
                }
                Text(
                    "${if (max > 0) volume * 100 / max else 0}%",
                    Modifier.padding(top = 10.dp),
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Text(
            flash,
            Modifier.align(Alignment.TopCenter).padding(top = 92.dp),
            color = Mint,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Swipe for next or previous · Drag up or down for volume\n" +
                "Tap to play or pause · Double-tap to favorite",
            Modifier.align(Alignment.BottomCenter).padding(24.dp),
            color = Color(0xffbdbdbd),
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
        )
    }
}
