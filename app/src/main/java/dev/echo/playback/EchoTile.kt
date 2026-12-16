package dev.echo.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.EntryPointAccessors
import dev.echo.MainActivity
import dev.echo.widget.WidgetDependencies
import dev.echo.widget.sendPlayback
import dev.echo.widget.widgetNow
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Quick Settings tile: shows the current track and toggles play/pause, or opens Echo. */
class EchoTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val playback =
            EntryPointAccessors.fromApplication(applicationContext, WidgetDependencies::class.java)
                .playback()
        listening?.cancel()
        // Reads state only. The service starts when the tile is tapped, not when the shade opens.
        listening =
            scope.launch {
                playback.state
                    .map { it.id to it.playing }
                    .distinctUntilChanged()
                    .collect { refresh() }
            }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            if (widgetNow().track == null) {
                if (isLocked) unlockAndRun { openEcho() } else openEcho()
            } else {
                runCatching { sendPlayback("toggle") }
                refresh()
            }
        }
    }

    // The Intent overload only runs below API 34, where it is still supported.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openEcho() {
        val intent =
            Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            )
        else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }

    private suspend fun refresh() {
        val now = widgetNow()
        val tile = qsTile ?: return
        tile.label = "Echo"
        tile.state =
            if (now.track != null && now.playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        val detail =
            now.track?.let { "${it.title} · ${it.artist}" } ?: "Nothing queued · Tap to open"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = detail
        tile.contentDescription =
            if (now.track == null) "Echo, nothing queued"
            else "Echo, ${if (now.playing) "playing" else "paused"}: $detail"
        tile.updateTile()
    }
}
