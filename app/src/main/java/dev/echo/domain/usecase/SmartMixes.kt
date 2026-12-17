package dev.echo.domain.usecase

import dev.echo.data.local.*

/** Smart mixes with fewer tracks than this stay hidden. */
const val MIX_MINIMUM = 6
private const val DAY = 86_400_000L

val moods = listOf("Calm", "Steady", "Energetic")

private fun Track.music() = !podcast && available

/**
 * The audio file's part of a track stamp. The rest covers the .lrc sidecar and cover art, which
 * don't change tempo or energy, so editing lyrics must not send a track back for analysis.
 */
fun audioStamp(stamp: String) = stamp.substringBefore(FAILED).substringBefore(':')

/** Appended to the stamp of a row whose file could not be analyzed: "#fail:version:time". */
private const val FAILED = "#fail:"
private const val RETRY_MS = 7 * DAY

/** The stamp saved for a file that could not be decoded, so later passes know when to retry. */
fun failedStamp(stamp: String, version: Long, now: Long) = "$stamp$FAILED$version:$now"

/**
 * Whether a track with [stamp] needs (another) analysis, given its saved [row]. A failed row is
 * retried once the app version changes, and otherwise at most once every 7 days. Rows saved as 0/0
 * before failures were marked count as failed by an unknown version, so they get one retry.
 */
fun needsAnalysis(stamp: String, row: TrackFeatures?, version: Long, now: Long): Boolean {
    if (row == null || audioStamp(row.stamp) != audioStamp(stamp)) return true
    val marker = row.stamp.substringAfterLast(FAILED, "")
    if (marker.isEmpty()) return row.bpm <= 0f && row.energy <= 0f
    val failedVersion = marker.substringBefore(':').toLongOrNull()
    val failedAt = marker.substringAfter(':', "").toLongOrNull() ?: 0L
    return failedVersion != version || now - failedAt >= RETRY_MS || now < failedAt
}

/**
 * Features that still describe the file on disk: rows for an older stamp count as missing. Energy
 * is replaced by its rank among analyzed tracks (0 quietest, 1 loudest), so the cut-offs below
 * adapt to how loudly a library is mastered. Undecodable files keep 0.
 */
fun List<TrackFeatures>.current(tracks: List<Track>): Map<String, TrackFeatures> {
    val stamps = tracks.associate { it.id to audioStamp(it.stamp) }
    val fresh = filter { stamps[it.trackId] == audioStamp(it.stamp) }
    val levels = fresh.map { it.energy }.filter { it > 0f }.sorted()
    return fresh.associate { f ->
        f.trackId to if (f.energy > 0f) f.copy(energy = rank(levels, f.energy)) else f
    }
}

/** Mid-rank of [value] in [sorted], scaled to 0..1. */
private fun rank(sorted: List<Float>, value: Float): Float {
    if (sorted.size < 2) return .5f
    val below = sorted.count { it < value }
    val equal = sorted.count { it == value }
    return ((below + (equal - 1) / 2f) / (sorted.size - 1)).coerceIn(0f, 1f)
}

/** Percent of music tracks analyzed, or null when nothing is left to analyze. */
fun analysisProgress(tracks: List<Track>, features: Map<String, TrackFeatures>): Int? {
    val music = tracks.filter { it.music() }
    val done = music.count { it.id in features }
    return if (done == music.size) null else done * 100 / music.size
}

/** A rough mood from tempo and ranked energy; null for files that could not be analyzed. */
fun mood(f: TrackFeatures): String? =
    when {
        f.bpm <= 0f && f.energy <= 0f -> null
        f.energy >= .7f || f.bpm >= 130f && f.energy >= .4f -> "Energetic"
        f.energy < .35f || f.bpm in 1f..95f && f.energy < .5f -> "Calm"
        else -> "Steady"
    }

/** True when [folder] is [root] or inside it. */
fun inFolder(folder: String, root: String) =
    folder == root || folder.startsWith(root.trimEnd('/') + "/")

/**
 * The Daily mix, limited to [folders] and [moods] when either is set. Falls back to the whole
 * library when the filters match nothing, so the card (and its settings button) never vanishes.
 */
fun List<Track>.daily(
    seed: Long,
    folders: Set<String> = emptySet(),
    moods: Set<String> = emptySet(),
    features: Map<String, TrackFeatures> = emptyMap(),
): List<Track> = dailyPool(folders, moods, features).mix(seed).ifEmpty { mix(seed) }

/** Tracks the Daily mix may draw from with the given filters. */
fun List<Track>.dailyPool(
    folders: Set<String>,
    moods: Set<String>,
    features: Map<String, TrackFeatures>,
): List<Track> = filter { t ->
    t.music() &&
        (folders.isEmpty() || folders.any { inFolder(t.folder, it) }) &&
        (moods.isEmpty() || features[t.id]?.let(::mood) in moods)
}

/** 130 BPM and up. The quietest tracks are left out, since a 65 BPM ballad can fold to 130. */
fun List<Track>.highEnergy(features: Map<String, TrackFeatures>, seed: Long, count: Int = 40) =
    filter { t -> t.music() && features[t.id]?.let { it.bpm >= 130f && it.energy >= .4f } == true }
        .mix(seed, count = count)

/** Under 95 BPM and in the quieter half of the library. */
fun List<Track>.lateNight(features: Map<String, TrackFeatures>, seed: Long, count: Int = 40) =
    filter { t ->
            t.music() &&
                features[t.id]?.let { it.bpm > 0f && it.bpm < 95f && it.energy < .5f } == true
        }
        .mix(seed, count = count)

/**
 * Tracks played at least [minimum] times before the last 30 days but not since, most played
 * first.
 */
fun List<Track>.forgotten(
    history: List<PlayHistory>,
    now: Long,
    minimum: Int = 3,
    count: Int = 40,
): List<Track> {
    val cutoff = now - 30 * DAY
    val recent = HashSet<String>()
    val before = HashMap<String, Int>()
    for (h in history) {
        if (h.time >= cutoff) recent += h.trackId else before.merge(h.trackId, 1, Int::plus)
    }
    return filter { t ->
            t.music() && t.id !in recent && t.lastPlayed < cutoff && (before[t.id] ?: 0) >= minimum
        }
        .sortedWith(compareByDescending<Track> { before[it.id] }.thenBy { it.id })
        .take(count)
}

/** A smart mix shown on Home. */
data class SmartMix(val title: String, val subtitle: String, val tracks: List<Track>)

/** The smart mixes with enough tracks to be worth showing. */
fun smartMixes(
    tracks: List<Track>,
    features: Map<String, TrackFeatures>,
    history: List<PlayHistory>,
    now: Long,
    seed: Long,
): List<SmartMix> =
    listOf(
            SmartMix("High-Energy", "130+ BPM", tracks.highEnergy(features, seed)),
            SmartMix("Late Night Chill", "Slow and soft", tracks.lateNight(features, seed)),
            SmartMix("Forgotten Bangers", "Loved before, quiet lately", tracks.forgotten(history, now)),
        )
        .filter { it.tracks.size >= MIX_MINIMUM }
