package dev.echo.domain.usecase

import dev.echo.data.local.*
import java.time.*

/** One ranked track or artist in a recap. */
data class Rank(val row: MonthlyPlay, val count: Long, val ms: Long)

/** Groups recap rows by [key] and ranks by plays, then listening time. */
fun List<MonthlyPlay>.ranking(limit: Int = 10, key: (MonthlyPlay) -> String) =
    groupBy(key)
        .values
        .map { group ->
            Rank(group.maxBy { it.plays }, group.sumOf { it.plays }, group.sumOf { it.millis })
        }
        .sortedWith(compareByDescending<Rank> { it.count }.thenByDescending { it.ms })
        .take(limit)

fun List<MonthlyPlay>.topTracks(limit: Int = 10) = ranking(limit) { it.trackId }

fun List<MonthlyPlay>.topArtists(limit: Int = 10) = ranking(limit) { it.artist.lowercase() }

/**
 * A recap period: a month ("2026-03"), a year ("2026") or all time (""). Recap months are
 * "yyyy-MM", so a prefix match selects both.
 */
fun List<MonthlyPlay>.within(period: String) = filter { it.month.startsWith(period) }

/** Listening time in hours, one decimal. */
fun hours(ms: Long) = Math.round(ms / 360_000.0) / 10.0

/** A codec's share of listening; [ms] falls back to plays when no time was logged. */
data class CodecShare(val codec: String, val ms: Long, val plays: Long, val fraction: Float)

/** Listening per audio codec, largest first. Weighted by time, or by plays if time is missing. */
fun List<MonthlyPlay>.codecs(index: Map<String, Track>): List<CodecShare> {
    val groups =
        groupBy { index[it.trackId]?.codec?.ifBlank { null }?.uppercase() ?: "Unknown" }
            .map { (codec, rows) -> Triple(codec, rows.sumOf { it.millis }, rows.sumOf { it.plays }) }
    val timed = groups.sumOf { it.second } > 0
    val total = groups.sumOf { if (timed) it.second else it.third }.coerceAtLeast(1)
    return groups
        .map { (codec, ms, plays) ->
            CodecShare(codec, ms, plays, (if (timed) ms else plays).toFloat() / total)
        }
        .filter { it.fraction > 0f }
        .sortedByDescending { it.fraction }
}

/** Plays per local day. */
fun List<PlayHistory>.days(zone: ZoneId): Map<LocalDate, Int> =
    groupingBy { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }.eachCount()

data class Streak(val current: Int, val longest: Int)

/**
 * Consecutive listening days. The current streak still counts when today has no plays yet but
 * yesterday did, so it does not reset first thing in the morning.
 */
fun streak(days: Set<LocalDate>, today: LocalDate): Streak {
    var longest = 0
    var run = 0
    var previous: LocalDate? = null
    for (day in days.sorted()) {
        run = if (previous != null && day == previous.plusDays(1)) run + 1 else 1
        longest = maxOf(longest, run)
        previous = day
    }
    var current = 0
    var day = if (today in days) today else today.minusDays(1)
    while (day in days) {
        current++
        day = day.minusDays(1)
    }
    return Streak(current, longest)
}
