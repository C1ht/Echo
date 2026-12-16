package dev.echo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.echo.data.local.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private data class Rank(val row: MonthlyPlay, val count: Long, val ms: Long)

private fun List<MonthlyPlay>.ranking(key: (MonthlyPlay) -> String) =
    groupBy(key)
        .values
        .map { group ->
            Rank(group.maxBy { it.plays }, group.sumOf { it.plays }, group.sumOf { it.millis })
        }
        .sortedWith(compareByDescending<Rank> { it.count }.thenByDescending { it.ms })
        .take(10)

@Composable
fun WrappedScreen() {
    val vm = VM.current
    val nav = Nav.current
    val db = DB.current
    val history by vm.recap.collectAsStateWithLifecycle(emptyList())
    val months = remember(history) {
        val format = DateTimeFormatter.ofPattern("MMM yyyy")
        history.groupBy { it.month }.mapKeys { YearMonth.parse(it.key).format(format) }
    }
    val choices = listOf("All time") + months.keys
    var month by remember { mutableStateOf("All time") }
    val rows = months[month] ?: history
    val tracks = remember(rows) { rows.ranking { it.trackId } }
    val artists = remember(rows) { rows.ranking { it.artist.lowercase() } }
    BackHandler { nav.wrapped = false }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()
    ) {
        Top("Echo Wrapped", { nav.wrapped = false })
        Chips(choices, month) { month = it }
        if (rows.isEmpty())
            Empty(
                "Play something to start your first recap. Your listening history stays on this device."
            )
        else
            LazyColumn(contentPadding = PaddingValues(20.dp)) {
                item {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(CardShape)
                            .background(Brush.linearGradient(listOf(Tint.current, Raised)))
                            .padding(22.dp)
                    ) {
                        Label(month.uppercase(), color = Accent)
                        val ms = rows.sumOf { it.millis }
                        Text(
                            if (ms in 1..59999) "< 1" else (ms / 60000).toString(),
                            fontSize = 60.sp,
                            lineHeight = 72.sp,
                            fontWeight = FontWeight.Black,
                        )
                        Text("minutes listened  ·  " + rows.sumOf { it.plays } + " plays")
                        Label("Listening time starts with Echo 1.1", Modifier.padding(top = 10.dp))
                    }
                }
                listOf("Top tracks" to tracks, "Top artists" to artists).forEach { (title, ranks) ->
                    item { Section(title) }
                    itemsIndexed(ranks) { i, rank ->
                        val artist = title == "Top artists"
                        val t = db.index[rank.row.trackId]
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = t != null) {
                                    if (t != null) vm.play(listOf(t))
                                }
                                .padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Label((i + 1).toString(), Modifier.width(28.dp), Accent, 16)
                            Art(t, Modifier.size(50.dp), if (artist) 25 else 10)
                            Names(
                                if (artist) rank.row.artist else rank.row.title,
                                if (artist) "${rank.ms/60000} min" else rank.row.artist,
                                Modifier.weight(1f).padding(horizontal = 12.dp),
                            )
                            Label("${rank.count} " + if (rank.count == 1L) "play" else "plays")
                        }
                    }
                }
            }
    }
}
