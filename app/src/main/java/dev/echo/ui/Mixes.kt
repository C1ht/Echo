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
import dev.echo.data.local.*
import dev.echo.domain.usecase.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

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
                    Btn(Icons.Rounded.Tune, "Build a mix", Color.White) {
                        nav.sheet = "Mix builder"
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
