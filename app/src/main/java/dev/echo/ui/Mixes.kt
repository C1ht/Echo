package dev.echo.ui

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.echo.data.local.*
import dev.echo.domain.usecase.*
import dev.echo.ui.icons.AutoAwesome
import dev.echo.ui.icons.PlayArrow
import dev.echo.ui.icons.Refresh
import dev.echo.ui.icons.Tune
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

/** Today's Daily mix with the folder and mood filters from the Daily mix sheet applied. */
@Composable
fun rememberDailyMix(date: Long): List<Track> {
    val db = DB.current
    val p = Pref.current
    val rows by VM.current.features.collectAsStateWithLifecycle()
    val folders = p[Keys.dailyFolders].orEmpty()
    val chosen = p[Keys.dailyMoods].orEmpty()
    // Features only matter when moods are chosen; avoid rebuilding as the analyzer fills rows.
    val features = if (chosen.isEmpty()) emptyList() else rows
    var mix by remember { mutableStateOf(emptyList<Track>()) }
    LaunchedEffect(db.tracks, date, p.homeVisible("Daily mix"), folders, chosen, features) {
        mix =
            if (p.homeVisible("Daily mix"))
                withContext(Dispatchers.Default) {
                    db.tracks.daily(date, folders, chosen, features.current(db.tracks))
                }
            else emptyList()
    }
    return mix
}

@Composable
fun DailyMix(songs: List<Track>) {
    val vm = VM.current
    val nav = Nav.current
    val date = LocalDate.now()
    val collection =
        remember(songs) { Shelf("Daily mix", songs, "Mix", subtitle = "From your library") }
    val artists = remember(songs) { songs.map { it.artist }.distinct().take(4).joinToString(", ") }
    val deep = Color(0xff131c27)
    Box(
        Modifier.padding(start = 18.dp, end = 18.dp, top = 20.dp)
            .fillMaxWidth()
            .arrive(1)
            .clip(RoundedCornerShape(30.dp))
            .background(Brush.linearGradient(listOf(Color(0xff414480), deep)))
            .cardPress { nav.detail = collection }
    ) {
        SoftCover(songs.first(), Modifier.matchParentSize(), .40f)
        Box(
            Modifier.matchParentSize()
                .background(Brush.horizontalGradient(listOf(deep.copy(.70f), deep.copy(.14f))))
        )
        Row(
            Modifier.fillMaxWidth().padding(19.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Label(
                    date.format(DateTimeFormatter.ofPattern("EEE  ·  MMM d")).uppercase(),
                    color = Color(0xffd0cdfc),
                    size = 11,
                )
                Text(
                    "Daily mix",
                    fontSize = 28.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    artists,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White.copy(.8f),
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { vm.play(songs, explicit = true) },
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = deep,
                            ),
                        contentPadding = PaddingValues(horizontal = 15.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Text("Play mix")
                    }
                    Btn(Icons.Rounded.Tune, "Customize daily mix", Color.White) {
                        nav.sheet = "Daily mix"
                    }
                }
            }
            Box(Modifier.width(110.dp).height(128.dp), contentAlignment = Alignment.Center) {
                songs.take(3).asReversed().forEachIndexed { i, t ->
                    val depth = minOf(3, songs.size) - i - 1
                    Art(
                        t,
                        Modifier.offset(x = (4 - depth * 5).dp, y = (depth * -7).dp)
                            .rotate((8 - depth * 10).toFloat())
                            .size(94.dp)
                            .shadow(7.dp, CardShape)
                            .border(1.dp, Color.White.copy(.26f), CardShape),
                        16,
                    )
                }
            }
        }
    }
}

@Composable
fun MixBuilder() {
    val vm = VM.current
    val nav = Nav.current
    val db = DB.current
    var category by remember { mutableStateOf("Genres") }
    var mode by remember { mutableStateOf("All") }
    var genres by remember { mutableStateOf(setOf<String>()) }
    var artists by remember { mutableStateOf(setOf<String>()) }
    var query by remember { mutableStateOf("") }
    var seed by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var size by remember { mutableIntStateOf(30) }
    val choices =
        remember(db.tracks, category) {
            db.tracks
                .asSequence()
                .filterNot { it.podcast }
                .map { if (category == "Genres") it.genre else it.artist }
                .filter { it.isNotBlank() }
                .distinct()
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
                .toList()
        }
    val shown = remember(choices, query) { choices.filter { it.contains(query, true) } }
    val selected = if (category == "Genres") genres else artists
    var result by remember { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(seed, db.tracks, mode, genres, artists, size) {
        result = null
        result =
            withContext(Dispatchers.Default) { db.tracks.mix(seed, genres, artists, mode, size) }
    }
    val tracks = result.orEmpty()
    Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).padding(bottom = 14.dp)) {
        Chips(listOf("All", "Favorites", "Replay", "Unplayed"), mode) { mode = it }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("Genres", "Artists").forEach { label ->
                TextButton(
                    onClick = {
                        category = label
                        query = ""
                    }
                ) {
                    Text(
                        label + " · " + if (label == "Genres") genres.size else artists.size,
                        color = if (category == label) Accent else Dim,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = {
                    genres = emptySet()
                    artists = emptySet()
                    query = ""
                }
            ) {
                Text("Clear")
            }
        }
        OutlinedTextField(
            query,
            { query = it },
            Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            singleLine = true,
            shape = CardShape,
            placeholder = { Text("Filter " + category.lowercase()) },
        )
        LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp)) {
            if (shown.isEmpty()) item { Empty("No matching " + category.lowercase()) }
            items(shown, key = { it }) { name ->
                val active = name in selected
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            val changed = if (active) selected - name else selected + name
                            if (category == "Genres") genres = changed else artists = changed
                        }
                        .padding(vertical = 11.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(active, null)
                    Text(
                        name,
                        Modifier.padding(start = 12.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Adjust("Track limit", size, 10..100, 10) { size = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(
                    if (result == null) "Building mix…"
                    else if (tracks.isEmpty()) "No matching songs"
                    else trackCount(tracks.size) + "  ·  " + clock(tracks.sumOf { it.duration }),
                    Modifier.weight(1f),
                )
                Btn(Icons.Rounded.Refresh, "New order") { seed++ }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        nav.sheet = ""
                        vm.play(tracks, explicit = true)
                    },
                    enabled = tracks.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Play mix")
                }
                OutlinedButton(
                    onClick = {
                        nav.sheet = ""
                        nav.save = tracks
                    },
                    enabled = tracks.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Save playlist")
                }
            }
        }
    }
}

/** Chooses which folders and moods the Daily mix draws from. Empty selections mean everything. */
@Composable
fun DailyMixOptions() {
    val vm = VM.current
    val nav = Nav.current
    val db = DB.current
    val p = Pref.current
    val rows by vm.features.collectAsStateWithLifecycle()
    val folders = p[Keys.dailyFolders].orEmpty()
    val chosen = p[Keys.dailyMoods].orEmpty()
    var query by remember { mutableStateOf("") }
    val features = remember(rows, db.tracks) { rows.current(db.tracks) }
    val progress = remember(features, db.tracks) { analysisProgress(db.tracks, features) }
    val counts =
        remember(db.tracks) {
            db.tracks
                .filter { !it.podcast && it.available }
                .groupingBy { it.folder }
                .eachCount()
                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
        }
    val shown = remember(counts, query) { counts.keys.filter { it.contains(query, true) } }
    val matching =
        remember(db.tracks, folders, chosen, features) {
            db.tracks.dailyPool(folders, chosen, features).size
        }
    Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).padding(bottom = 14.dp)) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Label("Moods")
            Row(
                Modifier.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                moods.forEach { name ->
                    val active = name in chosen
                    FilterChip(
                        active,
                        { vm.set(Keys.dailyMoods, if (active) chosen - name else chosen + name) },
                        { Text(name) },
                    )
                }
            }
            Label(
                if (progress != null) "Analyzing your library… $progress%"
                else "Moods come from tempo and loudness, measured on this device.",
                size = 12,
            )
            Label("Folders", Modifier.padding(top = 16.dp, bottom = 8.dp))
        }
        OutlinedTextField(
            query,
            { query = it },
            Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            singleLine = true,
            shape = CardShape,
            placeholder = { Text("Filter folders") },
        )
        LazyColumn(Modifier.fillMaxWidth().weight(1f, false).padding(horizontal = 16.dp)) {
            if (shown.isEmpty()) item { Empty("No matching folders") }
            items(shown, key = { it }) { folder ->
                val active = folder in folders
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            vm.set(
                                Keys.dailyFolders,
                                if (active) folders - folder else folders + folder,
                            )
                        }
                        .padding(vertical = 9.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(active, null)
                    Names(
                        folder.trimEnd('/').substringAfterLast('/').ifBlank { folder },
                        folder + "  ·  " + trackCount(counts[folder] ?: 0),
                        Modifier.weight(1f).padding(start = 12.dp),
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(
                    if (folders.isEmpty() && chosen.isEmpty()) "Using your whole library"
                    else if (matching == 0) "Nothing matches, so the mix uses your whole library"
                    else trackCount(matching) + " to choose from",
                    Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        vm.set(Keys.dailyFolders, emptySet())
                        vm.set(Keys.dailyMoods, emptySet())
                    },
                    enabled = folders.isNotEmpty() || chosen.isNotEmpty(),
                ) {
                    Text("Reset")
                }
            }
            OutlinedButton(
                onClick = { nav.sheet = "Mix builder" },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.AutoAwesome, null)
                Text("Build a custom mix", Modifier.padding(start = 8.dp))
            }
        }
    }
}
