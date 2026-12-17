package dev.echo.ui

import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.echo.data.local.Track
import dev.echo.data.local.writable
import dev.echo.domain.usecase.EditTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

private class Proposal(val track: Track, val changes: Map<String, String>)

/** Batch "Clean up YTDLnis tags": review proposed title and artist fixes, then write them. */
@Composable
fun CleanerScreen(close: () -> Unit) {
    val vm = VM.current
    val catalog = DB.current
    val context = LocalContext.current
    // A snapshot: every save rescans the track, which would reshuffle a live list mid-run.
    val proposals by
        produceState<List<Proposal>?>(null) {
            // Stored tags, not the catalog: its artists are adjusted for display.
            val stored = vm.storedTracks()
            value =
                withContext(Dispatchers.Default) {
                    stored
                        .filter { it.available && writable(it.path) }
                        .mapNotNull { t ->
                            EditTags.cleanup(t).takeIf { it.isNotEmpty() }?.let { Proposal(t, it) }
                        }
                        .sortedBy { it.track.title.lowercase() }
                }
        }
    // Runs the cleanup rules over the library, so keep it off the main thread like proposals.
    var skipped by remember { mutableIntStateOf(0) }
    LaunchedEffect(catalog) {
        val stored = vm.storedTracks()
        skipped =
            withContext(Dispatchers.Default) {
                stored.count {
                    it.available && !writable(it.path) && EditTags.cleanup(it).isNotEmpty()
                }
            }
    }
    var selected by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(proposals) {
        if (selected == null) proposals?.let { list -> selected = list.map { it.track.id }.toSet() }
    }
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var written by remember { mutableStateOf(setOf<String>()) }
    var failures by remember { mutableStateOf(listOf<String>()) }
    val chosen =
        proposals.orEmpty().filter { it.track.id in selected.orEmpty() && it.track.id !in written }

    var job by remember { mutableStateOf<Job?>(null) }
    // Android 10 asks per file: the loop waits on [answer] while the system dialog shows [ask].
    var ask by remember { mutableStateOf<IntentSender?>(null) }
    var answer by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val perFile =
        rememberLauncherForActivityResult(StartIntentSenderForResult()) {
            answer?.complete(it.resultCode == android.app.Activity.RESULT_OK)
        }
    LaunchedEffect(ask) {
        ask?.let {
            perFile.launch(IntentSenderRequest.Builder(it).build())
            ask = null
        }
    }
    // The run lives in the ViewModel; don't leave it waiting on a dialog nobody will answer.
    DisposableEffect(Unit) {
        onDispose {
            job?.cancel()
            answer?.complete(false)
        }
    }

    fun write() {
        val batch = chosen
        if (batch.isEmpty()) return
        busy = true
        done = 0
        total = batch.size
        failures = emptyList()
        var cleaned = 0
        job = vm.run {
            try {
                for (p in batch) {
                    suspend fun save() {
                        vm.tags.write(p.track, p.changes)
                        written = written + p.track.id
                        cleaned++
                    }
                    try {
                        try {
                            save()
                        } catch (e: RecoverableSecurityException) {
                            if (Build.VERSION.SDK_INT != 29) throw e
                            val reply = CompletableDeferred<Boolean>()
                            answer = reply
                            ask = e.userAction.actionIntent.intentSender
                            val granted =
                                try {
                                    reply.await()
                                } finally {
                                    answer = null
                                }
                            if (granted) save() else error("Write access declined")
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        val reason = e.message ?: "Unable to write file"
                        failures = failures + "${p.track.title}: $reason"
                    }
                    done++
                }
                vm.messages.tryEmit(
                    if (cleaned == batch.size) "Cleaned ${batch.size} tracks"
                    else "Cleaned $cleaned of ${batch.size} tracks"
                )
            } catch (e: CancellationException) {
                vm.messages.tryEmit("Stopped after cleaning $cleaned of ${batch.size} tracks")
                throw e
            } finally {
                busy = false
                job = null
            }
        }
    }
    val consent =
        rememberLauncherForActivityResult(StartIntentSenderForResult()) {
            if (it.resultCode == android.app.Activity.RESULT_OK) write()
            else vm.messages.tryEmit("Write access declined")
        }
    val legacy =
        rememberLauncherForActivityResult(RequestPermission()) {
            if (it) write() else vm.messages.tryEmit("Write access declined")
        }
    fun start() {
        val media = chosen.map { Uri.parse(it.track.uri) }.filter { it.authority == "media" }
        when {
            media.isEmpty() -> write()
            Build.VERSION.SDK_INT >= 30 ->
                consent.launch(
                    IntentSenderRequest.Builder(
                            MediaStore.createWriteRequest(context.contentResolver, media)
                                .intentSender
                        )
                        .build()
                )
            Build.VERSION.SDK_INT <= 28 ->
                legacy.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            else -> write()
        }
    }

    BackHandler { if (!busy) close() }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()
    ) {
        Top("Clean up YTDLnis tags", { if (!busy) close() }) {
            if (busy)
                TextButton(enabled = job != null, onClick = { job?.cancel() }) { Text("Stop") }
            else
                TextButton(enabled = chosen.isNotEmpty(), onClick = ::start) {
                    Text("Write ${chosen.size}")
                }
        }
        val list = proposals
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(
                "Removes video tags such as (Official Video) and splits \"Artist - Title\" when " +
                    "the artist is a channel name. Review the changes before writing.",
                color = Dim,
                fontSize = 13.sp,
            )
            if (skipped > 0)
                Text(
                    "$skipped read-only tracks (such as WAV or AAC) are skipped.",
                    color = Dim,
                    fontSize = 13.sp,
                )
            if (busy || total > 0) {
                LinearProgressIndicator(
                    { if (total == 0) 0f else done / total.toFloat() },
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                Text("$done of $total written", color = Dim, fontSize = 13.sp)
            }
            if (failures.isNotEmpty())
                Text(
                    "${failures.size} tracks could not be written. They are listed below.",
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                )
            if (list != null && list.isNotEmpty())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = !busy,
                        onClick = { selected = list.map { it.track.id }.toSet() },
                    ) {
                        Text("Select all")
                    }
                    TextButton(enabled = !busy, onClick = { selected = emptySet() }) {
                        Text("Select none")
                    }
                }
        }
        when {
            list == null ->
                Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Empty("No tags need cleaning")
            else ->
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
                    items(failures) {
                        Text(
                            it,
                            Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                        )
                    }
                    items(list, key = { it.track.id }) { p ->
                        val id = p.track.id
                        val checked = id in selected.orEmpty()
                        val saved = id in written
                        fun toggle() {
                            val now = selected.orEmpty()
                            selected = if (checked) now - id else now + id
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = !busy && !saved, onClick = ::toggle)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked || saved,
                                { toggle() },
                                enabled = !busy && !saved,
                            )
                            Column(Modifier.weight(1f)) {
                                Change("Title", p.track.title, p.changes["TITLE"])
                                Change("Artist", p.track.artist, p.changes["ARTIST"])
                                if (saved) Text("Saved", color = Accent, fontSize = 12.sp)
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun Change(label: String, before: String, after: String?) {
    // ARTIST can be rewritten unchanged when a title split confirms it; nothing to show then.
    if (after == null || after == before) return
    Text(
        "$label: $before",
        color = Dim,
        fontSize = 13.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Text("→ $after", fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
}
