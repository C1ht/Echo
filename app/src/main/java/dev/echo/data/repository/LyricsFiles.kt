package dev.echo.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract as Docs
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.echo.data.local.*
import dev.echo.domain.usecase.Lrc
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*

/**
 * Writes lyrics back to .lrc files. A sidecar is either a SAF document under a granted folder or a
 * plain file path; MediaStore does not index .lrc files, so it never grants write access to them.
 */
@Singleton
class LyricsFiles
@Inject
constructor(
    @ApplicationContext context: Context,
    private val dao: LibraryDao,
    private val scanner: Scanner,
) {
    private val cr = context.contentResolver
    private val lock = Mutex()

    private fun bytes(uri: Uri): ByteArray =
        if (uri.scheme == "file") File(requireNotNull(uri.path)).readBytes()
        else requireNotNull(cr.openInputStream(uri)).use { it.readBytes() }

    // Refuse files that are not UTF-8, so rewriting never mangles other encodings.
    private fun read(uri: Uri): String =
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes(uri)))
            .toString()

    private fun put(uri: Uri, data: ByteArray) {
        if (uri.scheme == "file") File(requireNotNull(uri.path)).writeBytes(data)
        else requireNotNull(cr.openOutputStream(uri, "wt")).use { it.write(data) }
        check(bytes(uri).contentEquals(data)) { "The .lrc file did not save" }
    }

    // Writing truncates in place, so a failed write puts the original bytes back.
    private fun write(uri: Uri, text: String, original: ByteArray? = null) {
        try {
            put(uri, text.toByteArray())
        } catch (e: Exception) {
            if (original != null) runCatching { put(uri, original) }
            throw e
        }
    }

    /**
     * Moves the lyrics by [delta] ms. With a writable sidecar the whole offset goes into the file
     * and the stored offset returns to 0, so it is never applied twice. Returns false when only the
     * stored offset changed.
     */
    suspend fun shift(t: Track, delta: Long): Boolean =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val total = (dao.lyricsOf(t.id)?.offset ?: 0) + delta
                val sidecar = t.sidecar?.let(Uri::parse)
                val written =
                    sidecar != null &&
                        runCatching {
                                val original = bytes(sidecar)
                                val text = Lrc.shift(read(sidecar), total)
                                write(sidecar, text, original)
                                dao.storeLyrics(Lyrics(t.id, text, 0))
                            }
                            .isSuccess
                if (!written) dao.shift(t.id, delta)
                written
            }
        }

    /**
     * Retries the offset write-back for track [id] after its folder was granted: rescans so the
     * track picks up its .lrc through the new folder, then folds the stored offset into the file.
     * The forced scan always runs, even when a plain rescan is already queued.
     */
    suspend fun retry(id: String): Boolean {
        scanner.scan(id)
        return shift(dao.get(id) ?: return false, 0)
    }

    /**
     * Saves [text] as the track's .lrc: its sidecar when there is one, otherwise a new file next
     * to the audio. Returns false when that file can't be written.
     */
    suspend fun save(t: Track, text: String): Boolean {
        if (t.cueStart != null) return false
        val created =
            withContext(Dispatchers.IO) {
                lock.withLock {
                    val sidecar = t.sidecar?.let(Uri::parse)
                    val created =
                        if (sidecar != null)
                            runCatching { write(sidecar, text, bytes(sidecar)) }
                                .map { false }
                                .getOrElse {
                                    return@withContext null
                                }
                        else if (create(t, text) != null) true else return@withContext null
                    dao.storeLyrics(Lyrics(t.id, text, 0))
                    created
                }
            } ?: return false
        // A new file needs a rescan so the track records its sidecar.
        if (created) scanner.scan(t.id)
        return true
    }

    /** Records lyrics saved some other way, such as the embedded tag. */
    suspend fun store(t: Track, text: String) = dao.storeLyrics(Lyrics(t.id, text, 0))

    private fun create(t: Track, text: String): Uri? {
        val audio = Uri.parse(t.uri)
        val name = t.path.substringAfterLast('/').substringBeforeLast('.') + ".lrc"
        if (audio.scheme == "content" && audio.pathSegments.firstOrNull() == "tree") {
            return runCatching {
                    val tree = Docs.getTreeDocumentId(audio)
                    val id = Docs.getDocumentId(audio)
                    val parent = id.substringBeforeLast('/', "")
                    require(parent == tree || parent.startsWith("$tree/"))
                    val folder = Docs.buildDocumentUriUsingTree(audio, parent)
                    val made =
                        requireNotNull(
                            Docs.createDocument(cr, folder, "application/octet-stream", name)
                        )
                    try {
                        val column = arrayOf(Docs.Document.COLUMN_DISPLAY_NAME)
                        val actual =
                            cr.query(made, column, null, null, null)?.use {
                                if (it.moveToFirst()) it.getString(0) else null
                            }
                        check(actual == name) { "Provider renamed the file" }
                        write(made, text)
                    } catch (e: Exception) {
                        runCatching { Docs.deleteDocument(cr, made) }
                        throw e
                    }
                    made
                }
                .getOrNull()
        }
        val file = File(File(t.path).parentFile ?: return null, name)
        if (!t.path.startsWith("/") || file.exists()) return null
        return runCatching {
                write(Uri.fromFile(file), text)
                Uri.fromFile(file)
            }
            .onFailure { file.delete() }
            .getOrNull()
    }
}
