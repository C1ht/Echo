package dev.echo.domain.usecase

import dev.echo.data.local.Track
import dev.echo.data.repository.*
import dev.echo.playback.episodeQueue
import javax.inject.Inject

class Listen @Inject constructor(private val engine: PlaybackRepository) :
    PlaybackRepository by engine {
    fun start(data: Catalog, list: List<Track>, index: Int, shuffle: Boolean, explicit: Boolean) {
        val t = list.getOrNull(index) ?: return
        when {
            t.podcast && !explicit ->
                engine.play(
                    episodeQueue(t, data.tracks, data.progress.filterValues { it.done }.keys)
                )
            shuffle -> engine.play(list, list.indices.random(), true)
            else -> engine.play(list, index)
        }
    }
}
