package dev.echo.domain.usecase

import android.net.Uri
import dev.echo.data.local.Cover
import dev.echo.data.local.Track
import dev.echo.data.repository.TagRepository
import javax.inject.Inject

class EditTags @Inject constructor(private val repo: TagRepository) {
    suspend fun read(t: Track) = repo.fields(t)

    suspend fun cover(uri: Uri) = repo.cover(uri)

    suspend fun save(
        t: Track,
        original: Map<String, String>,
        values: Map<String, String>,
        artwork: Cover?,
    ) {
        val changes = values.filter { (k, v) -> v != original[k] }
        for (k in listOf("TRACKNUMBER", "DISCNUMBER", "DATE")) changes[k]?.let {
            require(it.isBlank() || (it.toIntOrNull() ?: -1) in 0..9999) {
                "Enter a number between 0 and 9999"
            }
        }
        if (changes.isNotEmpty() || artwork != null) repo.save(t, changes, artwork)
    }

    /** Write only the given fields, as the batch cleaner does. */
    suspend fun write(t: Track, changes: Map<String, String>) {
        if (changes.isNotEmpty()) repo.save(t, changes, null)
    }

    companion object {
        /** TITLE and ARTIST changes the cleaner proposes for a library track, or none. */
        fun cleanup(t: Track): Map<String, String> {
            val artist = t.artist.takeUnless { it == "Unknown artist" || it == "<unknown>" }
            val result = TagCleaner.clean(t.title, artist.orEmpty())
            return buildMap {
                if (result.title != t.title) put("TITLE", result.title)
                if (result.artist.isNotBlank() && result.artist != t.artist)
                    put("ARTIST", result.artist)
            }
        }
    }
}
