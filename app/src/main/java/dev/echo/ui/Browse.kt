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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItems
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.echo.data.local.*
import dev.echo.domain.usecase.*
import dev.echo.playback.*
import dev.echo.viewmodel.MainViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

fun Shelf.description() =
    when {
        kind == "Smart" -> "Smart playlist  •  ${items.size} tracks"
        single -> "$subtitle  •  ${clock(duration)}"
        kind == "Albums" -> "Album  •  $subtitle"
        else -> "${items.size} tracks  •  ${clock(duration)}"
    }

fun Routes.open(s: Shelf, vm: MainViewModel) {
    if (s.single) vm.play(s.items) else detail = s
}

fun Routes.options(s: Shelf) {
    menu = s
    sheet = "Options"
}

@Composable
fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Dim, textAlign = TextAlign.Center)
    }
}

@Composable
fun Home() {
    val nav = Nav.current
    val vm = VM.current
    val db = DB.current
    var filter by rememberSaveable { mutableStateOf("All") }
    var sections by remember { mutableStateOf(emptyMap<String, List<Shelf>>()) }
    LaunchedEffect(db, filter) { sections = withContext(Dispatchers.Default) { db.home(filter) } }
    val scan by vm.scan.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Top("Home") {
                Btn(Icons.Rounded.Insights, "Echo Wrapped") { nav.wrapped = true }
                Btn(Icons.Rounded.Settings, "Settings") { nav.settings = true }
            }
        }
        item { Chips(listOf("All", "Music", "Podcasts"), filter) { filter = it } }
        if (scan.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
        if (db.tracks.isEmpty()) item { Welcome() }
        else if (sections.isNotEmpty() && sections.values.all { it.isEmpty() })
            item { Empty("No $filter found. Check your folder rules in Settings.") }
        item {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 21.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sections["Recents"].orEmpty().chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { s ->
                            Row(
                                Modifier.weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Raised)
                                    .combinedClickable(
                                        onClick = { nav.open(s, vm) },
                                        onLongClick = { nav.options(s) },
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Art(s.cover, Modifier.size(58.dp), 0)
                                Text(
                                    s.title,
                                    Modifier.padding(horizontal = 9.dp),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        sections
            .filter { it.key != "Recents" && it.value.isNotEmpty() }
            .forEach { (name, list) ->
                item {
                    Title(name, Modifier.padding(start = 18.dp, top = 24.dp, bottom = 13.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(list) { shelf ->
                            Tile(
                                shelf,
                                Modifier.width(
                                    if (name == "Continue Listening") 180.dp else 148.dp
                                ),
                                name == "Continue Listening",
                            ) {
                                nav.open(shelf, vm)
                            }
                        }
                    }
                }
            }
    }
}

@Composable
fun Welcome() {
    val nav = Nav.current
    val vm = VM.current
    val scan by vm.scan.collectAsStateWithLifecycle()
    Column(
        Modifier.padding(20.dp)
            .fillMaxWidth()
            .clip(CardShape)
            .background(Brush.verticalGradient(listOf(Tint.current, Raised)))
            .padding(24.dp)
    ) {
        val accent = Accent
        Canvas(Modifier.fillMaxWidth().height(100.dp)) {
            val center = size.height / 2
            val n = 51
            for (i in 0 until n) {
                val x = i.toFloat() / (n - 1)
                val envelope = kotlin.math.sin(x * kotlin.math.PI)
                val harmonics =
                    kotlin.math.abs(kotlin.math.cos(13.0 * x) + 0.4 * kotlin.math.cos(47.0 * x))
                val h = (center * (0.05 + 0.65 * envelope * harmonics)).toFloat()
                val px = 3.dp.toPx() + x * (size.width - 6.dp.toPx())
                drawLine(
                    accent.copy(alpha = 0.36f + 0.64f * envelope.toFloat()),
                    androidx.compose.ui.geometry.Offset(px, center - h),
                    androidx.compose.ui.geometry.Offset(px, center + h),
                    3.dp.toPx(),
                    StrokeCap.Round,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Title("Your sound, offline.", size = 28)
        Text(
            if (scan.busy) "Scanning · ${scan.count} files"
            else "Add music or podcast folders, or scan the audio library on this device.",
            Modifier.padding(vertical = 13.dp),
            color = Ink.copy(0.82f),
        )
        Button(onClick = { nav.settings = true }) { Text("Set up library") }
        AccessButton()
        scan.error?.let { Text(it) }
    }
}

@Composable
fun Tile(s: Shelf, modifier: Modifier, ongoing: Boolean = false, click: () -> Unit) {
    val nav = Nav.current
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = click, onLongClick = { nav.options(s) })
    ) {
        Box {
            Art(
                s.cover,
                Modifier.fillMaxWidth().aspectRatio(1f),
                if (s.kind == "Artists") 300 else 12,
            )
            if (!ongoing && s.kind == "Folders")
                Icon(Icons.Rounded.Folder, null, Modifier.padding(8.dp).size(28.dp))
        }
        Spacer(Modifier.height(10.dp))
        val progress = DB.current.progress[s.cover?.id]?.position ?: 0
        if (ongoing)
            LinearProgressIndicator(
                progress = { progress.toFloat() / s.duration.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            )
        Names(s.title, if (ongoing) "${clock(s.duration-progress)} left" else s.description())
    }
}

@Composable
fun ShelfRow(s: Shelf, click: () -> Unit) {
    val nav = Nav.current
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = click, onLongClick = { nav.options(s) })
            .padding(start = 17.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (s.kind == "Folders")
            Box(
                Modifier.size(56.dp).clip(CardShape).background(Raised),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Folder, null, tint = Accent)
            }
        else Art(s.cover, Modifier.size(56.dp), if (s.kind == "Artists") 50 else 8)
        Names(
            s.title,
            s.description(),
            Modifier.weight(1f).padding(horizontal = 13.dp),
            s.single && s.key == Active.current?.id,
        )
        if (s.kind == "Folders") {
            val vm = VM.current
            Btn(Icons.Rounded.PlayArrow, "Play folder") { vm.play(s.items, explicit = true) }
            Btn(Icons.Rounded.Shuffle, "Shuffle folder") {
                vm.play(s.items, shuffle = true, explicit = true)
            }
        } else Btn(Icons.Rounded.MoreVert, "Options for ${s.title}", Dim) { nav.options(s) }
    }
}

@Composable
fun Search() {
    val vm = VM.current
    val nav = Nav.current
    val text by vm.query.collectAsStateWithLifecycle()
    val category by vm.category.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    Top("Search")
    OutlinedTextField(
        text,
        { vm.query.value = it },
        Modifier.fillMaxWidth().padding(horizontal = 17.dp).padding(bottom = 14.dp),
        singleLine = true,
        shape = CardShape,
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (text.isNotEmpty()) Btn(Icons.Rounded.Close, "Clear") { vm.query.value = "" }
        },
        placeholder = { Text("Artists, songs, lyrics…") },
    )
    Chips(
        listOf("All", "Songs", "Albums", "Artists", "Podcasts", "Playlists", "Folders", "Lyrics"),
        category,
    ) {
        vm.category.value = it
    }
    if (text.isBlank()) Empty("Search your local library, including lyrics.")
    else if (results.isEmpty()) Empty("No matches in $category")
    else
        LazyColumn(contentPadding = PaddingValues(vertical = 14.dp)) {
            results
                .groupBy { it.kind }
                .forEach { (kind, list) ->
                    item { Title(kind, Modifier.padding(16.dp), 19) }
                    items(list) { s -> ShelfRow(s) { nav.open(s, vm) } }
                }
        }
}

fun folderChildren(source: List<Track>, path: String): List<Shelf> {
    val prefix = "$path/"
    val visible = source.filter { it.path.startsWith(prefix) }
    val nested =
        visible
            .filter { it.folder != path }
            .groupBy { it.folder.removePrefix(prefix).substringBefore('/') }
    return nested.map { (name, tracks) ->
        var key = prefix + name
        while (
            tracks.none { it.folder == key } &&
                tracks
                    .map { it.folder.removePrefix("$key/").substringBefore('/') }
                    .distinct()
                    .size == 1
        ) {
            key += "/" + tracks.first().folder.removePrefix("$key/").substringBefore('/')
        }
        Shelf(key.removePrefix(prefix), tracks, "Folders", key)
    } + visible.filter { it.folder == path }.map { it.row() }
}

@Composable
fun LibraryScreen() {
    val nav = Nav.current
    val vm = VM.current
    val db = DB.current
    val prefs = Pref.current
    val grid = prefs[Keys.grid] == true
    val sort = prefs[Keys.sort] ?: "Recently Added"
    val importer = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::load) }
    val category = nav.category
    val path = nav.folder
    val folder = category == "Folders" && path.isNotBlank()
    fun up() {
        nav.folder = path.substringBeforeLast('/', "")
    }
    BackHandler(folder) { up() }
    var rows by remember { mutableStateOf(emptyList<Shelf>()) }
    LaunchedEffect(db, category, path, sort, prefs[Keys.hide]) {
        rows =
            withContext(Dispatchers.Default) {
                val source =
                    db.tracks.filterNot {
                        prefs[Keys.hide] == true && it.podcast && db.progress[it.id]?.done == true
                    }
                (if (category == "Playlists") db.smart(source) else emptyList()) +
                    (if (category == "Folders") folderChildren(source, path)
                        else db.groups(category, source))
                        .ordered(sort)
            }
    }
    Top(if (folder) path.substringAfterLast('/') else "Library", if (folder) ::up else null) {
        if (category == "Playlists")
            Btn(Icons.Rounded.FileOpen, "Import M3U or M3U8") { importer.launch(arrayOf("*/*")) }
        if (category == "Playlists")
            Btn(Icons.Rounded.Add, "New playlist") { nav.save = emptyList() }
        Btn(Icons.Rounded.Settings, "Settings") { nav.settings = true }
    }
    Chips(listOf("Playlists", "Artists", "Albums", "Songs", "Podcasts", "Folders"), category) {
        nav.category = it
        nav.folder = ""
    }
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.padding(horizontal = 10.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TextButton(onClick = { menu = true }) {
                Icon(Icons.AutoMirrored.Rounded.Sort, null)
                Text("  $sort")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                listOf("Recently Added", "Alphabetical", "Most Played", "Duration", "Year")
                    .forEach {
                        DropdownMenuItem(
                            text = { Text(it) },
                            onClick = {
                                vm.set(Keys.sort, it)
                                menu = false
                            },
                        )
                    }
            }
        }
        Spacer(Modifier.weight(1f))
        Btn(
            if (grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
            "Change layout",
        ) {
            vm.set(Keys.grid, !grid)
        }
    }
    if (folder) PlayButtons(rows.flatMap { it.items })
    if (rows.isEmpty())
        Empty(
            if (category == "Playlists") "Tap + to create a playlist."
            else "No items here. Manage your folders in Settings."
        )
    val singles = remember(rows) { rows.filter { it.single }.mapNotNull { it.cover } }
    fun open(s: Shelf) {
        when {
            s.kind == "Folders" -> nav.folder = s.key
            s.single -> vm.play(singles, singles.indexOf(s.cover))
            else -> nav.open(s, vm)
        }
    }
    key(category, path) {
        if (grid)
            LazyVerticalGrid(
                GridCells.Adaptive(140.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(17.dp),
            ) {
                gridItems(rows) { _, s -> Tile(s, Modifier.fillMaxWidth()) { open(s) } }
            }
        else LazyColumn { items(rows) { s -> ShelfRow(s) { open(s) } } }
    }
}

@Composable
fun PlayButtons(items: List<Track>) {
    val vm = VM.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = { vm.play(items, explicit = true) },
            Modifier.weight(1f),
            enabled = items.isNotEmpty(),
        ) {
            Icon(Icons.Rounded.PlayArrow, null)
            Text(" Play")
        }
        FilledTonalButton(
            onClick = { vm.play(items, shuffle = true, explicit = true) },
            Modifier.weight(1f),
            enabled = items.isNotEmpty(),
        ) {
            Icon(Icons.Rounded.Shuffle, null)
            Text(" Shuffle")
        }
    }
}

@Composable
fun Detail(group: Shelf) {
    val nav = Nav.current
    val db = DB.current
    val vm = VM.current
    BackHandler { nav.detail = null }
    val items =
        remember(group, db) {
            if (group.kind == "Smart") db.smart().first { it.key == group.key }.items
            else if (group.kind == "Playlists") db.playlist(group.key.toLong())
            else group.items.mapNotNull { db.index[it.id] }
        }
    val shelf = remember(items, group) { group.copy(items = items) }
    LazyColumn {
        item {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Tint.current, Color.Transparent))),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Top(group.kind, { nav.detail = null }) {
                    Btn(Icons.Rounded.MoreVert, "Collection options") { nav.options(shelf) }
                }
                Art(items.firstOrNull(), Modifier.size(200.dp), 15)
                Title(group.title, Modifier.padding(16.dp), 26)
                Label("${group.subtitle}  •  ${items.size} tracks  •  ${clock(shelf.duration)}")
                PlayButtons(items)
            }
        }
        itemsIndexed(items) { i, t ->
            ShelfRow(t.row()) { vm.play(items, i, explicit = group.kind == "Playlists") }
        }
    }
}
