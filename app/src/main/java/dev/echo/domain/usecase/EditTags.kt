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
}
