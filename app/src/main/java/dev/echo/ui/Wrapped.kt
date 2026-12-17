package dev.echo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.echo.data.local.*
import dev.echo.domain.usecase.*
import dev.echo.ui.icons.KeyboardArrowLeft
import dev.echo.ui.icons.KeyboardArrowRight
import dev.echo.ui.icons.Share
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Echo Wrapped: the listening stats hub, by month, year or all time. */
@Composable
fun WrappedScreen() {
    val vm = VM.current
    val nav = Nav.current
    val db = DB.current
    val context = LocalContext.current
    val tint = Tint.current
    val history by vm.recap.collectAsStateWithLifecycle(emptyList())
    val plays by vm.history.collectAsStateWithLifecycle(emptyList())
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val now = YearMonth.from(today)
    val first =
        remember(history) { history.minOfOrNull { it.month }?.let(YearMonth::parse) ?: now }
    var scope by remember { mutableStateOf("Month") }
    // Open on the latest month with listening, so a quiet first day still shows a recap.
    var month by remember(history.isEmpty()) {
        mutableStateOf(history.maxOfOrNull { it.month }?.let(YearMonth::parse) ?: now)
    }
    var year by remember { mutableIntStateOf(now.year) }
    val period =
        when (scope) {
            "Month" -> month.toString()
            "Year" -> year.toString()
            else -> ""
        }
    val label =
        when (scope) {
            "Month" -> month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
            "Year" -> year.toString()
            else -> "All time"
        }
    val rows = remember(history, period) { history.within(period) }
    val tracks = remember(rows) { rows.topTracks() }
    val artists = remember(rows) { rows.topArtists() }
    val codecs = remember(rows, db.index) { rows.codecs(db.index) }
    val days = remember(plays) { plays.days(zone) }
    val streak = remember(days, today) { streak(days.keys, today) }
    val activeDays = remember(days, period) { days.keys.count { it.toString().startsWith(period) } }
    val ms = rows.sumOf { it.millis }
    BackHandler { nav.wrapped = false }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()
    ) {
        Top("Echo Wrapped", { nav.wrapped = false }) {
            if (rows.isNotEmpty())
                Btn(Icons.Rounded.Share, "Share story card") {
                    val story =
                        Story(
                            label,
                            ms / 60000,
                            rows.sumOf { it.plays },
                            tracks.take(5).map { it.row.title to it.row.artist },
                            artists.take(3).map { it.row.artist },
                            streak.current,
                            activeDays,
                            codecs.firstOrNull()?.codec,
                        )
                    val cover = tracks.firstOrNull()?.let { db.index[it.row.trackId] }
                    vm.run { shareStory(context, story, cover, tint.toArgb()) }
                }
        }
        Chips(listOf("Month", "Year", "All time"), scope) { scope = it }
        if (scope != "All time")
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val earlier = if (scope == "Month") month > first else year > first.year
                val later = if (scope == "Month") month < now else year < now.year
                IconButton(
                    onClick = { if (scope == "Month") month = month.minusMonths(1) else year-- },
                    enabled = earlier,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous period")
                }
                Text(
                    label,
                    Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(
                    onClick = { if (scope == "Month") month = month.plusMonths(1) else year++ },
                    enabled = later,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next period")
                }
            }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(CardShape)
                    .background(Brush.linearGradient(listOf(tint, Raised)))
                    .padding(22.dp)
            ) {
                Label(label.uppercase(), color = Accent)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        if (ms in 1..359_999) "< 0.1" else hours(ms).toString(),
                        fontSize = 60.sp,
                        lineHeight = 72.sp,
                        fontWeight = FontWeight.Black,
                    )
                    Text(" hours", Modifier.padding(bottom = 14.dp), fontSize = 20.sp)
                }
                Text(
                    "${ms / 60000} minutes  ·  " +
                        rows.sumOf { it.plays } +
                        " plays  ·  " +
                        rows.distinctBy { it.trackId }.size +
                        " tracks"
                )
                Label("Listening time starts with Echo 1.1", Modifier.padding(top = 10.dp))
            }
            Section("Listening streak")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Current", days(streak.current), Modifier.weight(1f))
                Stat("Longest", days(streak.longest), Modifier.weight(1f))
                Stat("This period", days(activeDays), Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            when (scope) {
                "Month" -> MonthCalendar(month, days, today)
                "Year" -> Heatmap(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), days)
                else -> Heatmap(today.minusWeeks(52).plusDays(1), today, days)
            }
            if (rows.isEmpty())
                Empty(
                    "Play something to start your first recap. Your listening history stays on this device."
                )
            listOf("Top tracks" to tracks, "Top artists" to artists).forEach { (title, ranks) ->
                if (ranks.isEmpty()) return@forEach
                Section(title)
                ranks.forEachIndexed { i, rank ->
                    val artist = title == "Top artists"
                    val t = db.index[rank.row.trackId]
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = t != null) { if (t != null) vm.play(listOf(t)) }
                            .padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Label((i + 1).toString(), Modifier.width(28.dp), Accent, 16)
                        Art(t, Modifier.size(50.dp), if (artist) 25 else 10)
                        Names(
                            if (artist) rank.row.artist else rank.row.title,
                            if (artist) "${rank.ms / 60000} min" else rank.row.artist,
                            Modifier.weight(1f).padding(horizontal = 12.dp),
                        )
                        Label("${rank.count} " + if (rank.count == 1L) "play" else "plays")
                    }
                }
            }
            if (codecs.isNotEmpty()) {
                Section("Audio formats")
                codecs.forEach { share ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row {
                            Text(share.codec, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Label(
                                "${Math.round(share.fraction * 100)}%  ·  " +
                                    if (share.ms > 0) "${share.ms / 60000} min"
                                    else "${share.plays} plays"
                            )
                        }
                        LinearProgressIndicator(
                            { share.fraction },
                            Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

@Composable
private fun Stat(title: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(CardShape).background(Raised).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Label(title, size = 12)
        Text(value, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

/** One month as a week grid, each day shaded by how many tracks were started. */
@Composable
private fun MonthCalendar(month: YearMonth, days: Map<LocalDate, Int>, today: LocalDate) {
    val accent = Accent
    val busiest = (1..month.lengthOfMonth()).maxOf { days[month.atDay(it)] ?: 0 }.coerceAtLeast(1)
    val lead = month.atDay(1).dayOfWeek.value - 1
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DayOfWeek.entries.forEach {
                Label(
                    it.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    Modifier.weight(1f),
                    size = 11,
                )
            }
        }
        (0 until (lead + month.lengthOfMonth() + 6) / 7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0 until 7).forEach { column ->
                    val n = week * 7 + column - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (n in 1..month.lengthOfMonth()) {
                            val date = month.atDay(n)
                            val count = days[date] ?: 0
                            Box(
                                Modifier.matchParentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (count == 0) Raised
                                        else accent.copy(.3f + .7f * count / busiest)
                                    )
                                    .then(
                                        if (date == today)
                                            Modifier.border(2.dp, accent, RoundedCornerShape(8.dp))
                                        else Modifier
                                    )
                            )
                            Text(
                                n.toString(),
                                fontSize = 12.sp,
                                color =
                                    if (count > 0) MaterialTheme.colorScheme.onPrimary else Dim,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Weeks as columns, Monday to Sunday as rows, from [from] to [to]. */
@Composable
private fun Heatmap(from: LocalDate, to: LocalDate, days: Map<LocalDate, Int>) {
    val accent = Accent
    val empty = Raised
    val start = from.minusDays(from.dayOfWeek.value - 1L)
    val weeks = (ChronoUnit.DAYS.between(start, to) / 7 + 1).toInt()
    val busiest =
        days.filterKeys { !it.isBefore(from) && !it.isAfter(to) }.values.maxOrNull() ?: 1
    Canvas(Modifier.fillMaxWidth().aspectRatio(weeks / 7f)) {
        val cell = size.width / weeks
        val gap = cell * .18f
        for (w in 0 until weeks) for (d in 0 until 7) {
            val date = start.plusDays(w * 7L + d)
            if (date.isBefore(from) || date.isAfter(to)) continue
            val count = days[date] ?: 0
            drawRoundRect(
                if (count == 0) empty else accent.copy(.3f + .7f * count / busiest),
                Offset(w * cell, d * cell),
                Size(cell - gap, cell - gap),
                CornerRadius(gap),
            )
        }
    }
}
