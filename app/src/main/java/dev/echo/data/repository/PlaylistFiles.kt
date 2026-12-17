package dev.echo.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.echo.data.local.*
import java.io.File
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.*

object M3u {
    fun resolve(line: String, base: File?, paths: Set<String>): String? {
        val path =
            if (line.startsWith("file:"))
                runCatching { File(URI(line)).path }.getOrNull() ?: return null
            else line.replace('\\', '/')
        if ("://" in path) return null
        val file = File(path)
        val full = if (file.isAbsolute) file else base?.resolve(file)
        full?.normalize()?.path?.let { if (it in paths) return it }
        if (file.isAbsolute) return null
        val suffix =
            "/" + file.normalize().path.removePrefix("./").replace(Regex("""^(\.\./)+"""), "")
        return paths.singleOrNull { it.endsWith(suffix, true) }
    }

    /** Reads UTF-8 text, or Windows-1252 for legacy .m3u files written by desktop players. */
    fun decode(bytes: ByteArray): String =
        try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            String(bytes, charset("windows-1252"))
        }

    fun line(path: String, base: File?): String {
        if (base == null || !File(path).isAbsolute) return path
        val local = File(path).relativeToOrNull(base)?.path ?: return path
        return if (local.startsWith("#")) "./$local" else local
    }
}

class PlaylistFiles
@Inject
constructor(@ApplicationContext private val context: Context, private val dao: LibraryDao) {
    private val cr = context.contentResolver

    private fun parent(uri: Uri): File? {
        if (uri.scheme == "file") return uri.path?.let { File(it).parentFile }
        if (uri.authority != "com.android.externalstorage.documents") return null
        val id = DocumentsContract.getDocumentId(uri)
        val volume = id.substringBefore(':')
        val root =
            if (volume == "primary") android.os.Environment.getExternalStorageDirectory()
            else File("/storage/$volume")
        return root.resolve(id.substringAfter(':')).parentFile
    }

    suspend fun read(uri: Uri, db: Catalog) =
        withContext(Dispatchers.IO) {
            val base = parent(uri)
            val name =
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null
                } ?: "Imported playlist"
            val paths = db.index.keys
            var missing = 0
            val ids = mutableListOf<String>()
            val text = M3u.decode(requireNotNull(cr.openInputStream(uri)).use { it.readBytes() })
            for (raw in text.lineSequence()) {
                val line = raw.trim().trimStart('\uFEFF')
                if (line.isEmpty() || line.startsWith('#')) continue
                val id = M3u.resolve(line, base, paths)
                if (id == null) missing++ else ids += id
            }
            require(ids.isNotEmpty()) { "No matching tracks. Scan the referenced folders first." }
            val same =
                db.playlists.any { list ->
                    list.name == name &&
                        db.entries.filter { it.playlistId == list.id }.map { it.trackId } == ids
                }
            if (same) return@withContext "Already imported as $name"
            dao.playlist(name, ids)
            "Imported ${ids.size} tracks · $missing unmatched"
        }

    suspend fun write(uri: Uri, items: List<Track>, relative: Boolean) =
        withContext(Dispatchers.IO) {
            val base = if (relative) parent(uri) else null
            requireNotNull(cr.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use { out
                ->
                out.appendLine("#EXTM3U")
                for (t in items) {
                    val description = "${t.artist} - ${t.title}".replace(Regex("[\\r\\n]+"), " ")
                    out.appendLine("#EXTINF:${t.duration/1000},$description")
                    out.appendLine(M3u.line(t.path, base))
                }
            }
            if (relative && base == null) "Provider hid the folder. Saved absolute paths."
            else "Playlist exported"
        }
}
