package dev.echo.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import dev.echo.data.local.Keys
import dev.echo.ui.icons.DirectionsCar
import dev.echo.ui.icons.FileDownload
import dev.echo.ui.icons.FileUpload
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun DriveAndBackupSettings() {
    val nav = Nav.current
    val vm = VM.current
    val save = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) vm.backUp(uri)
    }
    val open = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) vm.restore(uri)
    }
    Section("Drive mode")
    Text(
        "A full-screen player with large text for the car or the pocket. Swipe left or right " +
            "to change tracks, drag up or down for volume, tap to play or pause and double-tap " +
            "to favorite.",
        color = Dim,
        fontSize = 14.sp,
    )
    Button(
        onClick = { nav.drive = true },
        modifier = Modifier.padding(top = 10.dp),
        enabled = Active.current != null,
    ) {
        Icon(Icons.Rounded.DirectionsCar, null)
        Text(" Open drive mode")
    }
    if (Active.current == null) Label("Play something first.", Modifier.padding(top = 6.dp))
    Toggle("Show the system volume panel", Keys.driveSystemVolume)
    Label("Drive mode always shows its own volume bar while you drag.")

    Section("Backup")
    Text(
        "Saves playlists, play history, listening time, episode positions, hot cues, lyric " +
            "offsets, favorites, the equalizer and every setting to a JSON file. Restoring " +
            "merges into this library and skips anything already here.",
        color = Dim,
        fontSize = 14.sp,
    )
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = {
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
                save.launch("echo-backup-$day.json")
            }
        ) {
            Icon(Icons.Rounded.FileUpload, null)
            Text(" Back up")
        }
        OutlinedButton(
            onClick = { open.launch(arrayOf("application/json", "text/plain", "*/*")) }
        ) {
            Icon(Icons.Rounded.FileDownload, null)
            Text(" Restore")
        }
    }
}
