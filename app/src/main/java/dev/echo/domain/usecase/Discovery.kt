package dev.echo.domain.usecase

import dev.echo.data.local.*
import java.time.*
import kotlin.math.*

data class SplitPolicy(
    val artists: String = "",
    val genres: String = "",
    val featuring: Boolean = false,
) {
    private val guests = Regex("""(?i)\s+[\[(]?(?:feat(?:uring)?|ft)\.?\s+""")

    fun names(raw: String, genre: Boolean = false): List<String> {
        val s =
            if (!genre && featuring && guests.containsMatchIn(raw))
                raw.replace(guests, "\u0001").trimEnd(')', ']')
            else raw
        val separators = ((if (genre) genres else artists) + "\u0001").toCharArray()
        return s.split(*separators)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
    }
}

private val ignored = Regex("""\[[\d:.]+]|<[\d:.]+>""")
private val separators = Regex("""[^\p{L}\p{N}]+""")

fun normalized(s: String) = s.lowercase().replace(ignored, "").replace(separators, " ").trim()

/** One insertion, deletion, substitution or adjacent transposition. */
fun near(a: String, b: String): Boolean {
    if (a == b) return true
    if (abs(a.length - b.length) > 1 || min(a.length, b.length) < 3) return false
    val p = a.commonPrefixWith(b).length
    if (a.length != b.length)
        return if (a.length > b.length) a.drop(p + 1) == b.drop(p) else a.drop(p) == b.drop(p + 1)
    return a.drop(p + 1) == b.drop(p + 1) ||
        (p + 1 < a.length && a[p] == b[p + 1] && a[p + 1] == b[p] && a.drop(p + 2) == b.drop(p + 2))
}

fun matches(text: String, q: String): Boolean {
    if (text.contains(q, true)) return true
    val query = normalized(q)
    if (query.isEmpty()) return false
    val clean = normalized(text)
    if (query in clean) return true
    val words = clean.split(' ')
    return query.split(' ').all { a -> words.any { b -> a == b || a.length >= 4 && near(a, b) } }
}

fun duplicates(tracks: List<Track>): List<Shelf> {
    val sorted = tracks.filter { it.duration > 0 && it.cueStart == null }.sortedBy { it.duration }
    val used = hashSetOf<String>()
    val titles = sorted.map { normalized(it.title) }
    return buildList {
        for ((i, t) in sorted.withIndex()) {
            if (!used.add(t.id)) continue
            val group = mutableListOf(t)
            var j = i + 1
            while (j < sorted.size && sorted[j].duration - t.duration <= 1500) {
                val other = sorted[j]
                if (other.id !in used && near(titles[i], titles[j])) {
                    group += other
                    used += other.id
                }
                j++
            }
            if (group.size > 1)
                add(
                    Shelf(t.title, group, "Duplicates", t.id, "Compare paths before removing files")
                )
        }
    }
}

fun together(seed: Track, history: List<PlayHistory>, index: Map<String, Track>): List<Track> {
    val sorted = history.sortedBy { it.time }
    val score = mutableMapOf<String, Int>()
    sorted.forEachIndexed { i, p ->
        if (p.trackId == seed.id) {
            for (j in max(0, i - 3)..min(i + 3, sorted.lastIndex)) {
                val n = sorted[j]
                if (n.trackId != seed.id && abs(p.time - n.time) <= 1800000)
                    score[n.trackId] = (score[n.trackId] ?: 0) + 4 - abs(j - i)
            }
        }
    }
    return listOf(seed) +
        score.keys.sortedByDescending { score[it] }.mapNotNull { index[it] }.take(49)
}

fun memories(
    history: List<PlayHistory>,
    today: LocalDate,
    zone: ZoneId = ZoneId.systemDefault(),
): Set<String> =
    history
        .asSequence()
        .filter {
            val d = Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate()
            d.isBefore(today.withDayOfMonth(1)) && abs(d.dayOfMonth - today.dayOfMonth) <= 1
        }
        .map { it.trackId }
        .toSet()
