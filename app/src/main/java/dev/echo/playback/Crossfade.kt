package dev.echo.playback

import androidx.datastore.preferences.core.Preferences
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.echo.data.local.*
import kotlin.math.*

fun overlap(seconds: Int, gapless: Boolean, from: Track, to: Track): Long {
    if (from.podcast || to.podcast || from.id == to.id || (gapless && from.albumId == to.albumId))
        return 0
    return minOf(seconds.coerceIn(0, 12) * 1000L, from.duration / 2, to.duration / 2)
}

fun mixLevels(fraction: Double, curve: String?): Pair<Float, Float> {
    val x = fraction.coerceIn(0.0, 1.0)
    if (curve == "Linear") return (1 - x).toFloat() to x.toFloat()
    val angle = (if (curve == "DJ") x * x * (3 - 2 * x) else x) * PI / 2
    return cos(angle).toFloat() to sin(angle).toFloat()
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Crossfade(private val factory: () -> ExoPlayer) {
    private var incoming: ExoPlayer? = null
    private var effects = Effects()
    private var length = 0L

    fun cancel() {
        incoming?.release()
        incoming = null
        effects.release()
    }

    // Warm up the second decoder before starting an equal-power overlap.
    fun tick(
        out: ExoPlayer,
        remaining: Long,
        from: Track,
        to: Track,
        p: Preferences,
        level: Float,
        timer: Float,
    ): Pair<ExoPlayer, Effects>? {
        val speed = out.playbackParameters.speed
        val duration =
            minOf(
                overlap(p[Keys.fade] ?: 0, p[Keys.gapless] != false, from, to),
                (minOf(from.duration, to.duration) / (2 * speed)).toLong(),
            )
        if (incoming?.playWhenReady != true) out.volume = level
        if (duration <= 0 || remaining > duration + 2500) {
            cancel()
            return null
        }
        val next =
            incoming
                ?: factory().also { player ->
                    player.volume = 0f
                    player.repeatMode = out.repeatMode
                    player.shuffleModeEnabled = out.shuffleModeEnabled
                    player.skipSilenceEnabled = out.skipSilenceEnabled
                    player.setMediaItems(
                        List(out.mediaItemCount) { out.getMediaItemAt(it) },
                        out.nextMediaItemIndex,
                        0,
                    )
                    // Same order as the outgoing player, so "next" after the fade is unchanged.
                    player.keepShuffleOrder(out)
                    player.pauseAtEndOfMediaItems = out.pauseAtEndOfMediaItems
                    player.prepare()
                    incoming = player
                }
        if (next.playbackParameters != out.playbackParameters)
            next.playbackParameters = out.playbackParameters
        if (next.skipSilenceEnabled != out.skipSilenceEnabled)
            next.skipSilenceEnabled = out.skipSilenceEnabled
        if (remaining > duration || next.playbackState != Player.STATE_READY) return null
        if (!next.playWhenReady) {
            length = remaining.coerceAtLeast(1)
            next.play()
        }
        val (down, up) = mixLevels(1.0 - remaining.toDouble() / length, p[Keys.curve])
        out.volume = level * down
        next.volume = timer * effects.apply(next, p, to) * up
        if (remaining > 90 || !next.isPlaying) return null
        val rack = effects
        effects = Effects()
        incoming = null
        return next to rack
    }
}
