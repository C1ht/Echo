package dev.echo.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder

/** The window indices of [timeline] in shuffled play order, or null unless it covers [count]. */
fun shuffledOrder(timeline: Timeline, count: Int): IntArray? {
    if (count <= 0 || timeline.windowCount != count) return null
    val order = IntArray(count)
    var size = 0
    var i = timeline.getFirstWindowIndex(true)
    while (i != C.INDEX_UNSET && size < count) {
        order[size++] = i
        i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
    }
    return order.takeIf { size == count }
}

/**
 * Give this player [from]'s shuffled order, so "up next" stays the same when one player takes
 * over from another. Call it after setMediaItems, which deals a fresh random order.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun ExoPlayer.keepShuffleOrder(from: Player) {
    if (!from.shuffleModeEnabled || mediaItemCount != from.mediaItemCount) return
    val order = shuffledOrder(from.currentTimeline, mediaItemCount) ?: return
    setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, SystemClock.elapsedRealtime()))
}
