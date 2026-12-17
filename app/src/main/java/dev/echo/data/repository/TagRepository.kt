package dev.echo.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.echo.data.local.*
import java.io.*
import java.security.MessageDigest
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*

@Singleton
class TagRepository
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val scanner: Scanner,
    private val dao: LibraryDao,
) {
    private val cr = context.contentResolver
    private val lock = Mutex()

    private fun open(uri: Uri) = requireNotNull(cr.openInputStream(uri))

    suspend fun fields(t: Track) =
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(t.uri)
            val embedded =
                if (t.path.substringAfterLast('.').lowercase() in listOf("m4a", "m4b"))
                    runCatching { open(uri).use { Mp4Tags.read(it) }.tags["LYRICS"] }
                        .getOrNull()
                        .orEmpty()
                else Headers().apply { open(uri).use(::read) }.embedded(t.hz)
            // The catalog may show a guessed or cleaned-up artist; the editor shows what the
            // library stored.
            val stored = dao.get(t.id)
            val artist = stored?.artist ?: t.artist
            fun Int.field() = if (this == 0) "" else toString()
            editableFields.keys
                .zip(
                    listOf(
                        t.title,
                        artist,
                        t.album,
                        stored?.albumArtist ?: t.albumArtist,
                        t.number.field(),
                        t.disc.field(),
                        t.year.field(),
                        t.genre,
                        embedded,
                    )
                )
                .toMap()
        }

    /** Center-crop a picked image to a square of at most 1200 px and encode it as JPEG. */
    suspend fun cover(uri: Uri): Cover =
        withContext(Dispatchers.IO) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open(uri).use { BitmapFactory.decodeStream(it, null, opts) }
            require(opts.outWidth > 0 && opts.outHeight > 0) { "Invalid image" }
            opts.inSampleSize = SquareCrop.sample(opts.outWidth, opts.outHeight)
            opts.inJustDecodeBounds = false
            val image =
                requireNotNull(open(uri).use { BitmapFactory.decodeStream(it, null, opts) }) {
                    "Invalid image"
                }
            val crop = SquareCrop.of(image.width, image.height)
            val square = Bitmap.createBitmap(image, crop.left, crop.top, crop.side, crop.side)
            val scaled = Bitmap.createScaledBitmap(square, crop.size, crop.size, true)
            val bytes = ByteArrayOutputStream()
            check(scaled.compress(Bitmap.CompressFormat.JPEG, 90, bytes))
            listOf(image, square, scaled).distinct().forEach(Bitmap::recycle)
            Cover(bytes.toByteArray(), crop.size, crop.size)
        }

    private fun digest(stream: InputStream): ByteArray =
        stream.use {
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(65536)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
            hash.digest()
        }

    private fun replace(file: File, uri: Uri) {
        file.inputStream().use { src ->
            requireNotNull(cr.openOutputStream(uri, "wt")).use { src.copyTo(it) }
        }
        check(digest(file.inputStream()).contentEquals(digest(open(uri)))) {
            "Provider did not save the full file"
        }
    }

    suspend fun save(t: Track, changes: Map<String, String>, cover: Cover?) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                require(t.cueStart == null) { "Edit the CUE sheet to change this title" }
                val uri = Uri.parse(t.uri)
                val backup =
                    File.createTempFile(
                        "original",
                        "." + t.path.substringAfterLast('.'),
                        context.filesDir,
                    )
                val result = File.createTempFile("edited", ".audio", context.cacheDir)
                var keep = false
                try {
                    open(uri).use { src -> backup.outputStream().use { src.copyTo(it) } }
                    val writer = TagWriter(changes, cover)
                    backup.inputStream().use { src ->
                        result.outputStream().buffered().use {
                            writer.rewrite(backup.extension, src, it)
                        }
                    }
                    check(result.length() > 0)
                    if (backup.extension.lowercase() in listOf("m4a", "m4b"))
                        Mp4Tags.verify(backup, result, changes, cover)
                    ensureActive()
                    check(digest(backup.inputStream()).contentEquals(digest(open(uri)))) {
                        "File changed during editing"
                    }
                    try {
                        replace(result, uri)
                    } catch (e: Exception) {
                        if (
                            !runCatching {
                                    digest(backup.inputStream()).contentEquals(digest(open(uri)))
                                }
                                .getOrDefault(false)
                        ) {
                            try {
                                replace(backup, uri)
                            } catch (restore: Exception) {
                                keep = true
                                throw IOException(
                                    "Restore failed. Original retained in app storage as ${backup.name}",
                                    restore,
                                )
                            }
                        }
                        throw e
                    }
                    if (t.path.startsWith("/"))
                        MediaScannerConnection.scanFile(context, arrayOf(t.path), null, null)
                    scanner.scan(t.id)
                } finally {
                    if (!keep) backup.delete()
                    result.delete()
                }
            }
        }
}
