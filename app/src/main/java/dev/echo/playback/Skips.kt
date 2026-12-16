package dev.echo.playback

import androidx.media3.common.Player

/** Leaving a track before this many milliseconds counts as an early skip for Skip Radar. */
const val EARLY_SKIP_MS = 10_000L

/**
 * Whether moving from one queue item to another was the listener skipping the old one early.
 *
 * Only a seek (next, previous or a jump in the queue) to a different item counts, and only while
 * the old item was under [EARLY_SKIP_MS] and playing. Moving between two copies of the same
 * track in the queue is not a skip. Auto transitions (a track ending, repeat
 * one), removals and podcasts never count. Crossfade swaps change the player, not its position,
 * so they never reach this check.
 */
fun earlySkip(
    reason: Int,
    oldId: String?,
    newId: String?,
    oldPosition: Long,
    podcast: Boolean,
    playing: Boolean,
) =
    reason == Player.DISCONTINUITY_REASON_SEEK &&
        oldId != null &&
        oldId != newId &&
        !podcast &&
        playing &&
        oldPosition in 0 until EARLY_SKIP_MS
