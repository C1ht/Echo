package dev.echo.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.*
import androidx.glance.appwidget.*
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import dev.echo.MainActivity
import dev.echo.R
import dev.echo.data.local.*

class AlbumCardReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = AlbumCardWidget()
}

/** Album Art Card Player: large cover with the track and transport controls underneath. */
class AlbumCardWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (track, playing) = context.widgetNow()
        val art = track?.art?.bitmap(context, 320)
        provideContent {
            Column(
                GlanceModifier.fillMaxSize()
                    .cornerRadius(28.dp)
                    .background(Color(0xff181818))
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    if (art == null) ImageProvider(R.drawable.echo) else ImageProvider(art),
                    "Open Echo",
                    GlanceModifier.fillMaxWidth()
                        .defaultWeight()
                        .cornerRadius(20.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                    contentScale = ContentScale.Crop,
                )
                Text(
                    track?.title ?: "Echo",
                    GlanceModifier.padding(top = 8.dp),
                    style =
                        TextStyle(
                            color = ColorProvider(Color.White),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                )
                Text(
                    track?.artist ?: "Open library",
                    style =
                        TextStyle(
                            color = ColorProvider(Color.LightGray),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                )
                if (track != null)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Control("previous", android.R.drawable.ic_media_previous, 44)
                        Control(
                            if (playing) "pause" else "play",
                            if (playing) android.R.drawable.ic_media_pause
                            else android.R.drawable.ic_media_play,
                            52,
                        )
                        Control("next", android.R.drawable.ic_media_next, 44)
                    }
            }
        }
    }
}
