package dev.echo.ui.icons

import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.ImageVector

// Player actions: transport, modes, and the buttons around the now-playing screen.

private const val HEART =
    "M12,19.6 C9.4,17.9 3.6,13.9 3.6,9 C3.6,6.4 5.6,4.5 8,4.5 C9.7,4.5 11.1,5.4 12,6.9 " +
        "C12.9,5.4 14.3,4.5 16,4.5 C18.4,4.5 20.4,6.4 20.4,9 C20.4,13.9 14.6,17.9 12,19.6 Z"

private val play by lazy { glyph("PlayArrow") { blob("M8.6,5.9 V18.1 L18.4,12 Z", 2.6f) } }

private val pause by lazy {
    glyph("Pause") {
        solid(rect(5.6f, 4.6f, 4.8f, 14.8f, 2f))
        solid(rect(13.6f, 4.6f, 4.8f, 14.8f, 2f))
    }
}

private val next by lazy {
    glyph("SkipNext") {
        blob("M5.6,6.8 V17.2 L13.8,12 Z", 2.4f)
        line("M18,5.8 V18.2", 2.6f)
    }
}

private val previous by lazy {
    glyph("SkipPrevious") {
        blob("M18.4,6.8 V17.2 L10.2,12 Z", 2.4f)
        line("M6,5.8 V18.2", 2.6f)
    }
}

private val shuffle by lazy {
    glyph("Shuffle") {
        line("M3,17 H5.5 C11,17 13,7 18.5,7 H20.5")
        line("M3,7 H5.5 C11,7 13,17 18.5,17 H20.5")
        line(head(20.8f, 7f, 0f, 3.2f))
        line(head(20.8f, 17f, 0f, 3.2f))
    }
}

private fun Glyph.loop() {
    line("M4,11.5 V11 A4.5,4.5 0 0,1 8.5,6.5 H20")
    line(head(20f, 6.5f, 0f, 3.2f))
    line("M20,12.5 V13 A4.5,4.5 0 0,1 15.5,17.5 H4")
    line(head(4f, 17.5f, 180f, 3.2f))
}

private val repeat by lazy { glyph("Repeat") { loop() } }

private val repeatOne by lazy {
    glyph("RepeatOne") {
        loop()
        line("M10.7,10.4 L12.3,9.3 V14.7", 1.8f)
    }
}

private val favorite by lazy { glyph("Favorite") { blob(HEART) } }

private val favoriteBorder by lazy { glyph("FavoriteBorder") { line(HEART) } }

private val queue by lazy {
    glyph("QueueMusic", mirror = true) {
        line("M4,6 H15")
        line("M4,10.5 H15")
        line("M4,15 H10")
        solid(circle(15.6f, 17.6f, 2.5f))
        line("M17.9,17.6 V8.2 L20.6,9.2")
    }
}

private val list by lazy {
    glyph("List", mirror = true) {
        for (y in listOf(6.5f, 12f, 17.5f)) {
            solid(circle(4.6f, y, 1.4f))
            line("M9,$y H20")
        }
    }
}

private val lyrics by lazy {
    glyph("Lyrics") {
        line(
            "M6,4 H18 A3,3 0 0,1 21,7 V14 A3,3 0 0,1 18,17 H11.5 L7,20.5 V17 H6 " +
                "A3,3 0 0,1 3,14 V7 A3,3 0 0,1 6,4 Z"
        )
        line("M7.5,8.5 H11.5")
        line("M7.5,12.5 H10")
        solid(circle(14.6f, 12.7f, 1.7f))
        line("M16.2,12.7 V8 L18,8.6", 1.6f)
    }
}

private val timer by lazy {
    glyph("Timer") {
        line(circle(12f, 13.5f, 7.5f))
        line("M12,13.5 V9.8")
        line("M9.8,2.8 H14.2")
        line("M18.3,7.2 L19.6,5.9")
    }
}

private val bedtime by lazy {
    glyph("Bedtime") {
        line("M11.5,4 A6.5,6.5 0 0,0 20,12.5 A8.6,8.6 0 1,1 11.5,4 Z")
        blob(sparkle(18.4f, 5.4f, 2.4f), 1f)
    }
}

private val tune by lazy {
    glyph("Tune") {
        line("M4,6 H12.5")
        line("M17.5,6 H20")
        line(circle(15f, 6f, 2.2f))
        line("M4,12 H5.5")
        line("M10.5,12 H20")
        line(circle(8f, 12f, 2.2f))
        line("M4,18 H10.5")
        line("M15.5,18 H20")
        line(circle(13f, 18f, 2.2f))
    }
}

private val minimize by lazy { glyph("KeyboardArrowDown") { line("M6.5,9.3 L12,14.8 L17.5,9.3") } }

private fun Glyph.rewind(forward: Boolean) {
    // A ring opened at the upper left (upper right when [forward]), arrow at the top.
    val (from, to) = if (forward) 270f to -20f else -90f to 200f
    line(arc(12f, 13f, 7.5f, from, to))
    line(head(12f, 5.5f, if (forward) 0f else 180f, 3.2f))
}

private val replay by lazy { glyph("Replay") { rewind(false) } }

private val forward by lazy { glyph("Update") { rewind(true) } }

private val replay5 by lazy {
    glyph("Replay5") {
        rewind(false)
        line("M14,10.2 H11 L10.6,12.9 A2.1,2.1 0 1,1 10.1,15.9", 1.6f)
    }
}

private val expand by lazy {
    glyph("OpenInFull") {
        line("M14,4 H20 V10")
        line("M20,4 L13.8,10.2")
        line("M10,20 H4 V14")
        line("M4,20 L10.2,13.8")
    }
}

private val radio by lazy {
    glyph("Radio") {
        solid(circle(12f, 12f, 2.2f))
        line(arc(12f, 12f, 5f, 135f, 225f))
        line(arc(12f, 12f, 5f, -45f, 45f))
        line(arc(12f, 12f, 9f, 140f, 220f))
        line(arc(12f, 12f, 9f, -40f, 40f))
    }
}

val Icons.Rounded.PlayArrow: ImageVector get() = play
val Icons.Rounded.Pause: ImageVector get() = pause
val Icons.Rounded.SkipNext: ImageVector get() = next
val Icons.Rounded.SkipPrevious: ImageVector get() = previous
val Icons.Rounded.Shuffle: ImageVector get() = shuffle
val Icons.Rounded.Repeat: ImageVector get() = repeat
val Icons.Rounded.RepeatOne: ImageVector get() = repeatOne
val Icons.Rounded.Favorite: ImageVector get() = favorite
val Icons.Rounded.FavoriteBorder: ImageVector get() = favoriteBorder
val Icons.AutoMirrored.Rounded.QueueMusic: ImageVector get() = queue
val Icons.AutoMirrored.Rounded.List: ImageVector get() = list
val Icons.Rounded.Lyrics: ImageVector get() = lyrics
val Icons.Rounded.Timer: ImageVector get() = timer
val Icons.Rounded.Bedtime: ImageVector get() = bedtime
val Icons.Rounded.Tune: ImageVector get() = tune
val Icons.Rounded.KeyboardArrowDown: ImageVector get() = minimize
val Icons.Rounded.Replay: ImageVector get() = replay
val Icons.Rounded.Update: ImageVector get() = forward
val Icons.Rounded.Replay5: ImageVector get() = replay5
val Icons.Rounded.OpenInFull: ImageVector get() = expand
val Icons.Rounded.Radio: ImageVector get() = radio

internal val playerGlyphs: List<ImageVector>
    get() =
        listOf(
            play, pause, previous, next, shuffle, repeat, repeatOne, favoriteBorder, favorite,
            queue, list, lyrics, timer, bedtime, tune, minimize, replay, replay5, forward,
            expand, radio,
        )
