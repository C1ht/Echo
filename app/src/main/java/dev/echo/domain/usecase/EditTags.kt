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
        private fun known(artist: String) =
            artist.takeUnless { it == "Unknown artist" || it == "<unknown>" }.orEmpty()

        /**
         * TITLE and ARTIST values the cleaner proposes, only for fields that change. "Unknown
         * artist", which the library shows for a missing tag, counts as empty.
         */
        fun cleanup(title: String, artist: String): Map<String, String> {
            val result = TagCleaner.clean(title, known(artist))
            // An "Artist - Title" split always writes ARTIST: the shown artist may only be a
            // guess from that title, and the file must not lose it along with the dash.
            val split = result.title != TagCleaner.title(title)
            return buildMap {
                if (result.title != title) put("TITLE", result.title)
                if (result.artist.isNotBlank() && (result.artist != artist || split))
                    put("ARTIST", result.artist)
            }
        }

        fun cleanup(t: Track) = cleanup(t.title, t.artist)
    }
}
