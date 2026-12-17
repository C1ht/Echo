package dev.echo.ui

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.echo.data.local.treePath

/**
 * The external storage document id of the folder holding [path], such as `primary:Music/Album`
 * for `/storage/emulated/0/Music/Album/song.mp3`, or null for paths outside shared storage.
 */
fun storageFolderId(path: String): String? {
    val folder = path.substringBeforeLast('/', "")
    Regex("""/storage/emulated/\d+(?:/(.*))?""").matchEntire(folder)?.let {
        return "primary:" + it.groupValues[1]
    }
    val (volume, rest) =
        Regex("""/storage/([^/]+)(?:/(.*))?""").matchEntire(folder)?.destructured ?: return null
    return if (volume == "emulated" || volume == "self") null else "$volume:$rest"
}

private fun inFolder(path: String, tree: Uri) =
    runCatching { treePath(tree) }.getOrNull()?.let { path.startsWith("$it/") } ?: true

/**
 * Shown when a lyric offset could not be written to a track's .lrc file. "Allow folder" opens the
 * folder picker at the song's folder; once granted, the folder is added to the library as in
 * Settings, and the offset Echo kept is written into the file. Cancelling keeps the offset in Echo.
 */
@Composable
fun LrcAccess() {
    val vm = VM.current
    val context = LocalContext.current
    val track by vm.lrcAccess.collectAsStateWithLifecycle()
    // The track id survives the activity being recreated while the picker is open.
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            val id = pending
            pending = null
            val path = id?.let { vm.db.value.tracks.firstOrNull { t -> t.id == it }?.path }
            when {
                id == null || uri == null -> Unit
                path != null && !inFolder(path, uri) ->
                    vm.messages.tryEmit(
                        "That folder doesn't hold this song. Offset kept in Echo."
                    )
                takeFolder(context, vm, uri) -> vm.allowLyricsFolder(id, uri)
            }
        }
    val t = track ?: return
    AlertDialog(
        onDismissRequest = { vm.lrcAccess.value = null },
        title = { Text("Can't write the .lrc file") },
        text = {
            Text(
                "The offset is kept in Echo for now. Allow access to this song's folder to save " +
                    "it into the .lrc file."
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    vm.lrcAccess.value = null
                    pending = t.id
                    val start =
                        storageFolderId(t.path)?.let {
                            DocumentsContract.buildDocumentUri(
                                "com.android.externalstorage.documents",
                                it,
                            )
                        }
                    runCatching { picker.launch(start) }
                        .onFailure {
                            pending = null
                            vm.messages.tryEmit("No folder picker available")
                        }
                }
            ) {
                Text("Allow folder")
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.lrcAccess.value = null }) { Text("Not now") }
        },
    )
}
