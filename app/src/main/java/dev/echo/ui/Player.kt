@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package dev.echo.ui

import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.echo.data.local.*
import dev.echo.domain.usecase.*
import dev.echo.playback.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

fun Modifier.skipGesture(audio: Listen) =
    pointerInput(audio) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onDragEnd = {
                if (distance > 64.dp.toPx()) audio.previous()
                if (distance < -64.dp.toPx()) audio.next()
            },
        ) { change, dx ->
            change.consume()
            distance += dx
        }
    }

@Composable
fun Heart(t: Track) {
    val vm = VM.current
    Btn(
        if (t.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
        "Favorite",
        if (t.favorite) Accent else Color.White,
    ) {
        vm.heart(t)
    }
}

@Composable
fun Mini(t: Track) {
    val nav = Nav.current
    val audio = VM.current.audio
    val now by audio.state.collectAsStateWithLifecycle()
    val color = Tint.current
    Box(
        Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.horizontalGradient(listOf(color, lerp(color, Raised, 0.42f))))
            .clickable { nav.player = true }
            .skipGesture(audio)
            .pointerInput(Unit) {
                var dy = 0f
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onDragEnd = { if (dy < -28.dp.toPx()) nav.player = true },
                ) { c, y ->
                    c.consume()
                    dy += y
                }
            }
    ) {
        Row(
            Modifier.padding(start = 9.dp, end = 4.dp, top = 9.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Art(t, Modifier.size(46.dp))
            Names(
                t.title,
                now.error ?: t.artist,
                Modifier.weight(1f).padding(horizontal = 10.dp),
                marquee = true,
            )
            Heart(t)
            Btn(
                if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (now.playing) "Pause" else "Play",
                size = 31,
            ) {
                audio.toggle()
            }
        }
        val progress by
            animateFloatAsState(
                (now.position.toFloat() / now.duration.coerceAtLeast(1)).coerceIn(0f, 1f),
                tween(120),
                label = "Playback",
            )
        LinearProgressIndicator(
            progress = { progress },
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 15.dp)
                    .height(3.dp),
            color = Color.White,
            trackColor = Color.White.copy(0.18f),
        )
    }
}

fun Track.quality() =
    buildList {
            add(codec)
            if (bits > 0 && hz > 0)
                add("$bits-bit / ${(hz/1000f).toString().removeSuffix(".0")} kHz")
            else if (kbps > 0) add("$kbps kbps") else if (hz > 0) add("${hz/1000f} kHz")
        }
        .joinToString("  •  ")

@Composable
fun FullPlayer(t: Track) {
    val nav = Nav.current
    val audio = VM.current.audio
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val scroll = rememberScrollState()
    val height = LocalConfiguration.current.screenHeightDp
    val width = LocalConfiguration.current.screenWidthDp
    fun dismiss() {
        nav.player = false
    }
    BackHandler { dismiss() }
    val drag =
        Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = {
                    if (offset.value > 86.dp.toPx()) dismiss()
                    else scope.launch { offset.animateTo(0f) }
                },
                onDragCancel = { scope.launch { offset.animateTo(0f) } },
            ) { c, y ->
                if (scroll.value == 0 && (y > 0 || offset.value > 0)) {
                    c.consume()
                    scope.launch { offset.snapTo((offset.value + y).coerceAtLeast(0f)) }
                }
            }
        }
    Column(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = offset.value }
            .background(
                Brush.verticalGradient(listOf(Tint.current, MaterialTheme.colorScheme.background))
            )
            .systemBarsPadding()
    ) {
        Column(
            Modifier.fillMaxWidth().then(drag),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.padding(top = 6.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(0.4f))
            )
            Row(
                Modifier.fillMaxWidth().padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Btn(Icons.Rounded.KeyboardArrowDown, "Minimize", size = 32) { dismiss() }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(
                        if (t.podcast) "PODCAST" else "NOW PLAYING",
                        color = Color.White,
                        size = 11,
                    )
                    Text(
                        t.album,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Btn(Icons.Rounded.MoreVert, "Track options") { nav.options(t.row()) }
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Art(
                t,
                Modifier.padding(vertical = 12.dp)
                    .size(minOf(width - 48, (height * 0.415f).toInt()).coerceIn(160, 520).dp)
                    .shadow(15.dp, RoundedCornerShape(18.dp))
                    .skipGesture(audio)
                    .then(drag),
                18,
            )
            Label(
                t.quality(),
                Modifier.padding(vertical = 6.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(0.28f))
                    .padding(horizontal = 13.dp, vertical = 5.dp),
                Color.White,
                12,
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        t.title,
                        Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        fontWeight = FontWeight.Bold,
                        fontSize = 25.sp,
                        maxLines = 1,
                    )
                    Label(t.artist, Modifier.basicMarquee(), size = 17)
                }
                Heart(t)
            }
            SeekBar()
            Controls(t)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Btn(Icons.Rounded.Tune, "Equalizer") { nav.sheet = "Equalizer" }
                Btn(Icons.Rounded.Timer, "Sleep timer") { nav.sheet = "Sleep timer" }
                Btn(Icons.AutoMirrored.Rounded.QueueMusic, "Queue") { nav.sheet = "Queue" }
            }
            LyricsCard(t)
            Spacer(Modifier.height(36.dp))
        }
    }
}

@Composable
fun SeekBar() {
    val audio = VM.current.audio
    val now by audio.state.collectAsStateWithLifecycle()
    var drag by remember(now.id) { mutableStateOf<Float?>(null) }
    val position = drag?.toLong() ?: now.position
    Slider(
        value = position.toFloat(),
        onValueChange = { drag = it },
        valueRange = 0f..now.duration.coerceAtLeast(1).toFloat(),
        onValueChangeFinished = {
            drag?.let { audio.seek(it.toLong()) }
            drag = null
        },
        colors =
            SliderDefaults.colors(
                activeTrackColor = Color.White,
                thumbColor = Color.White,
                inactiveTrackColor = Color.White.copy(0.25f),
            ),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Label(clock(position))
        Label("−" + clock(now.duration - position))
    }
}

@Composable
fun Controls(t: Track) {
    val audio = VM.current.audio
    val nav = Nav.current
    val prefs = Pref.current
    val now by audio.state.collectAsStateWithLifecycle()
    val back = prefs[Keys.back] ?: 15
    val forward = prefs[Keys.forward] ?: 30
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (t.podcast) {
            Text(
                "${(prefs[Keys.speed(t.folder)] ?: 20)/20f}×",
                Modifier.clip(CircleShape)
                    .background(Raised)
                    .clickable { nav.sheet = "Speed" }
                    .padding(9.dp),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
            Jump(back, false) { audio.seek(now.position - back * 1000L) }
        } else {
            Btn(Icons.Rounded.Shuffle, "Shuffle", if (now.shuffle) Accent else Dim) {
                audio.shuffle()
            }
            Btn(Icons.Rounded.SkipPrevious, "Previous", size = 40) { audio.previous() }
        }
        FilledIconButton(
            onClick = audio::toggle,
            modifier = Modifier.size(72.dp),
            colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black,
                ),
        ) {
            Icon(
                if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (now.playing) "Pause" else "Play",
                Modifier.size(44.dp),
            )
        }
        if (t.podcast) {
            Jump(forward, true) { audio.seek(now.position + forward * 1000L) }
            Btn(Icons.Rounded.Bedtime, "Sleep timer", if (now.sleep != 0L) Accent else Dim) {
                nav.sheet = "Sleep timer"
            }
        } else {
            Btn(Icons.Rounded.SkipNext, "Next", size = 40) { audio.next() }
            Btn(
                if (now.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                "Repeat",
                if (now.repeat > 0) Accent else Dim,
            ) {
                audio.repeat()
            }
        }
    }
}

@Composable
fun Jump(seconds: Int, forward: Boolean, action: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = action),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (forward) Icons.Rounded.Update else Icons.Rounded.Replay,
            "Jump $seconds seconds",
            Modifier.size(38.dp),
            tint = Color.White.copy(0.36f),
        )
        Text("$seconds", fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
fun lines(t: Track): List<Line> {
    val source = DB.current.lyrics[t.id]?.text.orEmpty()
    return remember(source) { LyricsParser.parse(source) }
}

fun List<Line>.active(time: Long): Int {
    if (firstOrNull()?.time == null) return -1
    val result = binarySearch { it.time!!.compareTo(time) }
    return if (result < 0) -result - 2 else result
}

@Composable
fun LyricsCard(t: Track) {
    val lines = lines(t)
    val nav = Nav.current
    val now by VM.current.audio.state.collectAsStateWithLifecycle()
    val index = lines.active(now.position - (DB.current.lyrics[t.id]?.offset ?: 0))
    Column(
        Modifier.fillMaxWidth()
            .clip(CardShape)
            .background(lerp(Tint.current, Accent, 0.18f))
            .clickable { nav.lyrics = true }
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Lyrics", Modifier.weight(1f), 19)
            Icon(Icons.Rounded.OpenInFull, "Expand", Modifier.size(19.dp))
        }
        Spacer(Modifier.height(14.dp))
        if (lines.isEmpty()) Text("No lyrics found. Add embedded lyrics or a matching .lrc file.")
        lines.drop(index.coerceAtLeast(0)).take(3).forEachIndexed { i, line ->
            Text(
                line.text,
                color = if (i == 0) Color.White else Color.White.copy(0.56f),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 30.sp,
            )
        }
    }
}

@Composable
fun LyricsScreen(t: Track) {
    val nav = Nav.current
    val vm = VM.current
    val lines = lines(t)
    val offset = DB.current.lyrics[t.id]?.offset ?: 0
    val now by vm.audio.state.collectAsStateWithLifecycle()
    val time = now.position - offset
    val active = lines.active(time)
    val list = rememberLazyListState()
    val margin = LocalConfiguration.current.screenHeightDp / 4
    BackHandler { nav.lyrics = false }
    LaunchedEffect(active, t.id) { if (active >= 0) list.animateScrollToItem(active) }
    Box(Modifier.fillMaxSize().background(Tint.current)) {
        Art(t, Modifier.fillMaxSize().blur(44.dp), 0)
        Column(Modifier.fillMaxSize().background(Color.Black.copy(0.72f)).systemBarsPadding()) {
            Top("Lyrics", { nav.lyrics = false }) {
                TextButton(onClick = { vm.shift(t, -500) }) { Text("−0.5s") }
                Text("${offset/1000f}s")
                TextButton(onClick = { vm.shift(t, 500) }) { Text("+0.5s") }
            }
            if (lines.isEmpty()) Empty("No lyrics for this track.")
            LazyColumn(
                Modifier.weight(1f),
                state = list,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = margin.dp),
            ) {
                itemsIndexed(lines) { i, line ->
                    val color by
                        animateColorAsState(
                            if (i == active || line.time == null) Color.White
                            else Color.White.copy(0.44f),
                            label = "Line",
                        )
                    val text =
                        if (i == active && line.words.isNotEmpty())
                            buildAnnotatedString {
                                line.words.forEach {
                                    withStyle(
                                        SpanStyle(
                                            color = if (it.time <= time) Accent else Color.White
                                        )
                                    ) {
                                        append(it.text)
                                    }
                                }
                            }
                        else AnnotatedString(line.text)
                    Text(
                        text,
                        Modifier.fillMaxWidth()
                            .clickable(enabled = line.time != null) {
                                line.time?.let { vm.audio.seek(it + offset) }
                            }
                            .padding(vertical = 11.dp),
                        fontSize = 30.sp,
                        lineHeight = 39.sp,
                        color = color,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Names(t.title, t.artist, Modifier.weight(1f))
                Btn(
                    if (now.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    "Play or pause",
                ) {
                    vm.audio.toggle()
                }
            }
        }
    }
}
