@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.echo.ui

import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import dev.echo.ui.icons.Close
import dev.echo.ui.icons.DeleteOutline
import dev.echo.ui.icons.DragHandle
import dev.echo.ui.icons.GraphicEq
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.echo.data.local.*
import dev.echo.domain.usecase.*
import dev.echo.playback.*
import kotlin.math.*
import kotlinx.coroutines.*

@Composable
fun SavedQueues(now: State<Now>) {
    val vm = VM.current
    val nav = Nav.current
    val current by now.select { it.queueName }
    val names by now.select { it.queues }
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text("Each queue remembers its song, position, speed and shuffle setting.", color = Dim)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                name,
                { name = it.take(48) },
                Modifier.weight(1f),
                singleLine = true,
                label = { Text("New queue") },
            )
            TextButton(
                {
                    vm.audio.switchQueue(name)
                    nav.sheet = "Queue"
                },
                enabled = name.isNotBlank() && name.trim() !in names,
            ) {
                Text("Create")
            }
        }
        names.forEach { item ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable {
                        vm.audio.switchQueue(item)
                        nav.sheet = "Queue"
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(item == current, null)
                Text(item, Modifier.weight(1f).padding(14.dp))
                if (item != "Main" && item != current)
                    Btn(Icons.Rounded.DeleteOutline, "Delete $item") { deleting = item }
            }
        }
        deleting?.let { target ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text("Delete queue “$target”?") },
                text = { Text("The audio files and playlists will stay on this device.") },
                confirmButton = {
                    TextButton({
                        vm.audio.dropQueue(target)
                        deleting = null
                    }) {
                        Text("Delete queue")
                    }
                },
                dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
            )
        }
    }
}

private val rowActions = listOf("Play next", "Insert", "Add to queue", "Favorite", "Off")

@Composable
fun SwipeTrack(track: Track, content: @Composable () -> Unit) {
    val vm = VM.current
    val pref = Pref.current
    val left = pref[Keys.swipeLeft] ?: "Add to queue"
    val right = pref[Keys.swipeRight] ?: "Play next"
    val feedback = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 80.dp.toPx() }
    var dx by remember(track.id) { mutableFloatStateOf(0f) }
    val shift =
        animateFloatAsState(
            dx,
            if (dx == 0f && pref.motionEnabled()) spring() else snap(),
            label = "Track swipe",
        )
    val action = if (dx > 0) right else left
    Box(
        Modifier.fillMaxWidth().clipToBounds().pointerInput(
            track.id,
            left,
            right,
            pref[Keys.haptic],
        ) {
            detectHorizontalDragGestures(
                onDragCancel = { dx = 0f },
                onDragEnd = {
                    if (abs(dx) >= threshold)
                        when (if (dx > 0) right else left) {
                            "Play next" -> vm.audio.queue(listOf(track), true)
                            "Insert" -> vm.audio.insert(listOf(track))
                            "Add to queue" -> vm.audio.queue(listOf(track), false)
                            "Favorite" -> vm.heart(track)
                        }
                    dx = 0f
                },
            ) { change, delta ->
                val old = dx
                val next = (old + delta).coerceIn(-threshold * 1.65f, threshold * 1.65f)
                if ((if (next > 0) right else left) != "Off") {
                    dx = next
                    change.consume()
                    if (abs(old) < threshold && abs(dx) >= threshold && pref[Keys.haptic] != false)
                        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
        }
    ) {
        if (dx != 0f)
            Box(
                Modifier.matchParentSize()
                    .background(Accent.copy(if (abs(dx) >= threshold) .26f else .1f))
                    .padding(horizontal = 10.dp),
                contentAlignment = if (dx > 0) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Label(action, color = Accent, size = 11)
            }
        Box(
            Modifier.graphicsLayer { translationX = shift.value }
                .background(MaterialTheme.colorScheme.background)
        ) {
            content()
        }
    }
}

@Composable
fun LibraryOptions() {
    val p = Pref.current
    val vm = VM.current
    Section("Artist & genre separators")
    Label("Enter individual characters such as ;/, or leave blank to keep tags intact.")
    listOf("Artist separators" to Keys.artistSplit, "Genre separators" to Keys.genreSplit)
        .forEach { (label, key) ->
            var draft by remember(key) { mutableStateOf(p[key].orEmpty()) }
            OutlinedTextField(
                draft,
                { draft = it.take(12) },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    if (draft != p[key].orEmpty())
                        TextButton({ vm.set(key, draft) }) { Text("Apply") }
                },
            )
        }
    Toggle("Extract feat. and ft. artists", Keys.extractFeat)
    Section("Search play mode")
    Choices(listOf("One track", "Results", "Album", "Artist"), p[Keys.searchPlay] ?: "One track") {
        vm.set(Keys.searchPlay, it)
    }
    Section("Swipe right")
    Choices(rowActions, p[Keys.swipeRight] ?: "Play next") { vm.set(Keys.swipeRight, it) }
    Section("Swipe left")
    Choices(rowActions, p[Keys.swipeLeft] ?: "Add to queue") { vm.set(Keys.swipeLeft, it) }
}

@Composable
fun AnalysisPill() {
    val vm = VM.current
    val db = DB.current
    val scan by vm.scan.collectAsStateWithLifecycle()
    val features by vm.features.collectAsStateWithLifecycle()
    var progress by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(db.tracks, features) {
        progress =
            withContext(Dispatchers.Default) {
                analysisProgress(db.tracks, features.current(db.tracks))
            }
    }
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(scan.busy, progress == null) {
        if (!scan.busy && progress == null) hidden = false
    }
    if (hidden || !scan.busy && progress == null) return
    Row(
        Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
            .clip(CircleShape)
            .background(Accent.copy(.12f))
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.GraphicEq, null, tint = Accent, modifier = Modifier.size(16.dp))
        Label(
            if (scan.busy) "Scanning · " + scan.count else "Analyzing library · " + progress + "%",
            Modifier.padding(horizontal = 8.dp),
            Accent,
        )
        Btn(Icons.Rounded.Close, "Dismiss scan", size = 17) { hidden = true }
    }
}

val defaultTabs = listOf("Home", "Search", "Library")

fun orderedNames(raw: String?, defaults: List<String>) =
    (raw.orEmpty().split('|').filter { it in defaults } + defaults).distinct()

@Composable
fun SortableSettings(defaults: List<String>, key: Preferences.Key<String>, home: Boolean) {
    val vm = VM.current
    val p = Pref.current
    val saved = p[key]
    var order by remember(saved) { mutableStateOf(orderedNames(saved, defaults)) }
    val hidden = p[Keys.hiddenHome].orEmpty()
    val step = with(LocalDensity.current) { 56.dp.toPx() }
    var active by remember { mutableStateOf<String?>(null) }
    fun move(name: String, by: Int) {
        val from = order.indexOf(name)
        val to = from + by
        if (to in order.indices) order = order.toMutableList().apply { add(to, removeAt(from)) }
    }
    Label(order.filter { !home || it !in hidden }.joinToString("   ·   "), color = Accent)
    order.forEach { name ->
        key(name) {
            Row(
                Modifier.fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (active == name) Accent.copy(.16f) else Color.Transparent),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.DragHandle,
                    "Move $name",
                    Modifier.size(46.dp)
                        .semantics {
                            customActions =
                                listOf(
                                    CustomAccessibilityAction("Move up") {
                                        move(name, -1)
                                        vm.set(key, order.joinToString("|"))
                                        true
                                    },
                                    CustomAccessibilityAction("Move down") {
                                        move(name, 1)
                                        vm.set(key, order.joinToString("|"))
                                        true
                                    },
                                )
                        }
                        .pointerInput(name, step) {
                            var dy = 0f
                            detectVerticalDragGestures(
                                onDragStart = {
                                    active = name
                                    dy = 0f
                                },
                                onDragCancel = {
                                    active = null
                                    order = orderedNames(saved, defaults)
                                },
                                onDragEnd = {
                                    active = null
                                    vm.set(key, order.joinToString("|"))
                                },
                            ) { c, d ->
                                c.consume()
                                dy += d
                                while (abs(dy) >= step) {
                                    val dir = if (dy > 0) 1 else -1
                                    move(name, dir)
                                    dy -= dir * step
                                }
                            }
                        }
                        .padding(10.dp),
                    tint = Dim,
                )
                Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (home)
                    Switch(
                        name !in hidden,
                        { vm.set(Keys.hiddenHome, if (it) hidden - name else hidden + name) },
                    )
            }
        }
    }
}
