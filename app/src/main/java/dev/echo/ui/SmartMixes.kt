package dev.echo.ui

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
import dev.echo.domain.usecase.*
import dev.echo.ui.icons.PlayArrow
import java.time.LocalDate
import kotlinx.coroutines.*

private val mixColors =
    mapOf(
        "High-Energy" to listOf(Color(0xffc2410c), Color(0xff3b0d0c)),
        "Late Night Chill" to listOf(Color(0xff3730a3), Color(0xff0b1026)),
        "Forgotten Bangers" to listOf(Color(0xff0f766e), Color(0xff0a1f1d)),
    )

/** High-Energy, Late Night Chill and Forgotten Bangers, built from local features and history. */
@Composable
fun SmartMixes() {
    val vm = VM.current
    val nav = Nav.current
    val db = DB.current
    val rows by vm.features.collectAsStateWithLifecycle()
    // Null until loaded, so the hint doesn't flash before Forgotten Bangers can qualify.
    val history by vm.history.collectAsStateWithLifecycle(null)
    val date = LocalDate.now().toEpochDay()
    var mixes by remember { mutableStateOf(emptyList<SmartMix>()) }
    var progress by remember { mutableStateOf<Int?>(null) }
    // Set only once a computation finished with music in the library, so the hint can't flash.
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(db.tracks, rows, history, date) {
        withContext(Dispatchers.Default) {
            val features = rows.current(db.tracks)
            progress = analysisProgress(db.tracks, features)
            val heard = history.orEmpty()
            mixes = smartMixes(db.tracks, features, heard, System.currentTimeMillis(), date)
            hint =
                history != null &&
                    mixes.isEmpty() &&
                    progress == null &&
                    db.tracks.any { !it.podcast && it.available }
        }
    }
    if (mixes.isEmpty() && progress == null && !hint) return
    Column(Modifier.padding(top = 24.dp)) {
        Title("Smart mixes", Modifier.padding(start = 18.dp, bottom = 4.dp))
        progress?.let {
            Label("Analyzing your library… $it%", Modifier.padding(start = 18.dp, bottom = 6.dp))
            LinearProgressIndicator(
                { it / 100f },
                Modifier.padding(horizontal = 18.dp).fillMaxWidth().padding(bottom = 6.dp),
            )
        }
        if (mixes.isEmpty() && progress == null) {
            // Label's look, but wrapping: the hint is longer than one line.
            Text(
                "Smart mixes appear when at least $MIX_MINIMUM songs fit one. Add more music or " +
                    "check back after a scan.",
                Modifier.padding(horizontal = 18.dp),
                color = Dim,
                fontSize = 13.sp,
            )
            return@Column
        }
        Spacer(Modifier.height(7.dp))
        // A mix that appears ahead of the first visible card would otherwise leave the row
        // scrolled past it, since LazyRow keeps the first visible key in place.
        val row = rememberLazyListState()
        val titles = mixes.map { it.title }
        LaunchedEffect(titles) { if (row.firstVisibleItemIndex <= 1) row.scrollToItem(0) }
        LazyRow(
            state = row,
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(mixes, key = { _, m -> m.title }) { i, mix ->
                val colors = mixColors[mix.title] ?: listOf(Color(0xff414480), Color(0xff131c27))
                Column(
                    Modifier.width(196.dp)
                        .arrive(i + 2)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(colors))
                        .cardPress {
                            nav.detail = Shelf(mix.title, mix.tracks, "Mix", subtitle = mix.subtitle)
                        }
                        .padding(15.dp)
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Box(Modifier.weight(1f).height(70.dp)) {
                            mix.tracks.take(3).forEachIndexed { j, t ->
                                Art(
                                    t,
                                    Modifier.offset(x = (j * 22).dp)
                                        .size(62.dp)
                                        .shadow(5.dp, CardShape)
                                        .border(1.dp, Color.White.copy(.24f), CardShape),
                                    12,
                                )
                            }
                        }
                        FilledIconButton(
                            onClick = { vm.play(mix.tracks, explicit = true) },
                            colors =
                                IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.White,
                                    contentColor = colors.last(),
                                ),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, "Play " + mix.title)
                        }
                    }
                    Text(
                        mix.title,
                        Modifier.padding(top = 12.dp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Label(
                        mix.subtitle + "  ·  " + trackCount(mix.tracks.size),
                        color = Color.White.copy(.78f),
                        size = 12,
                    )
                }
            }
        }
    }
}
