package dev.echo

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.source.ShuffleOrder
import dev.echo.playback.shuffledOrder
import org.junit.Assert.*
import org.junit.Test

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ShuffleCarryTest {
    /** A playlist timeline that walks windows the way [order] says, like ExoPlayer's own. */
    private class Shuffled(private val order: ShuffleOrder) : Timeline() {
        override fun getWindowCount() = order.length

        override fun getFirstWindowIndex(shuffle: Boolean) =
            if (!shuffle) super.getFirstWindowIndex(false) else order.firstIndex

        override fun getNextWindowIndex(index: Int, repeatMode: Int, shuffle: Boolean): Int {
            if (!shuffle) return super.getNextWindowIndex(index, repeatMode, false)
            val next = order.getNextIndex(index)
            return if (next == C.INDEX_UNSET && repeatMode == Player.REPEAT_MODE_ALL)
                order.firstIndex
            else next
        }

        override fun getWindow(index: Int, window: Window, defaultPositionProjectionUs: Long) =
            window

        override fun getPeriodCount() = order.length

        override fun getPeriod(index: Int, period: Period, setIds: Boolean) = period

        override fun getIndexOfPeriod(uid: Any) = C.INDEX_UNSET

        override fun getUidOfPeriod(index: Int): Any = index
    }

    private fun walk(order: ShuffleOrder): List<Int> =
        generateSequence(order.firstIndex.takeIf { it != C.INDEX_UNSET }) {
                order.getNextIndex(it).takeIf { next -> next != C.INDEX_UNSET }
            }
            .toList()

    @Test
    fun readsTheShuffledOrder() {
        val order = ShuffleOrder.DefaultShuffleOrder(intArrayOf(3, 0, 4, 1, 2), 7)
        assertArrayEquals(intArrayOf(3, 0, 4, 1, 2), shuffledOrder(Shuffled(order), 5))
    }

    @Test
    fun roundTripKeepsEveryNext() {
        for (seed in 1L..20L) {
            val original = ShuffleOrder.DefaultShuffleOrder(12, seed)
            val copied = shuffledOrder(Shuffled(original), 12)!!
            // A new player with a different seed still plays the same order.
            val carried = ShuffleOrder.DefaultShuffleOrder(copied, seed + 100)
            assertEquals(walk(original), walk(carried))
            for (i in 0 until 12) assertEquals(original.getNextIndex(i), carried.getNextIndex(i))
        }
    }

    @Test
    fun repeatAllDoesNotLoopForever() {
        val order = ShuffleOrder.DefaultShuffleOrder(intArrayOf(2, 0, 1), 1)
        val timeline =
            object : Timeline() {
                val inner = Shuffled(order)

                override fun getWindowCount() = 3

                override fun getFirstWindowIndex(shuffle: Boolean) =
                    inner.getFirstWindowIndex(shuffle)

                override fun getNextWindowIndex(index: Int, repeatMode: Int, shuffle: Boolean) =
                    inner.getNextWindowIndex(index, Player.REPEAT_MODE_ALL, shuffle)

                override fun getWindow(index: Int, window: Window, projectionUs: Long) = window

                override fun getPeriodCount() = 3

                override fun getPeriod(index: Int, period: Period, setIds: Boolean) = period

                override fun getIndexOfPeriod(uid: Any) = C.INDEX_UNSET

                override fun getUidOfPeriod(index: Int): Any = index
            }
        assertArrayEquals(intArrayOf(2, 0, 1), shuffledOrder(timeline, 3))
    }

    @Test
    fun mismatchedOrEmptyGivesNothing() {
        val order = ShuffleOrder.DefaultShuffleOrder(intArrayOf(1, 0), 1)
        assertNull(shuffledOrder(Shuffled(order), 3))
        assertNull(shuffledOrder(Timeline.EMPTY, 0))
    }
}
