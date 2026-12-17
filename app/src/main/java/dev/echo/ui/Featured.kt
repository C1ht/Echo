package dev.echo.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.echo.data.local.Track
import dev.echo.ui.icons.Pause
import dev.echo.ui.icons.PlayArrow

@Composable
fun FeaturedEpisode(t: Track, multiple: Boolean, index: Int) {
    val vm = VM.current
    val current = Active.current?.id == t.id
    val saved = DB.current.progress[t.id]?.position ?: 0L
    val live = if (current) vm.audio.state.collectAsStateWithLifecycle() else null
    // Read only by TimeLeft and EpisodeProgress, so position updates skip the rest of the card.
    val position = { live?.value?.position ?: saved }
    val playing = current && LocalPlaying.current
    val width = LocalConfiguration.current.screenWidthDp - (if (multiple) 54 else 36)
    val action = {
        if (current) vm.audio.toggle() else vm.play(listOf(t))
        Unit
    }
    Box(
        Modifier.width(width.dp)
            .arrive(index)
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xff263537))
            .cardPress(onClick = action)
    ) {
        SoftCover(t, Modifier.matchParentSize(), .78f)
        Box(
            Modifier.matchParentSize()
                .background(Brush.linearGradient(listOf(Color(0x95121a23), Color(0xcd111119))))
        )
        Column(Modifier.fillMaxWidth().padding(17.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Art(t, Modifier.size(if (width < 325) 58.dp else 76.dp), 16)
                Column(
                    Modifier.weight(1f).padding(horizontal = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        t.title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 18.sp,
                        lineHeight = 22.sp,
                    )
                    Label(t.artist, color = Color.White.copy(.76f))
                }
                val source = remember { MutableInteractionSource() }
                FilledIconButton(
                    onClick = action,
                    modifier = Modifier.size(52.dp).pressMotion(source),
                    interactionSource = source,
                    colors =
                        IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xff161820),
                        ),
                ) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (playing) "Pause episode" else "Resume episode",
                        Modifier.size(32.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 15.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (playing) PlayingBars(color = Color.White)
                CodecBadge(t, overlay = true)
                Label(clock(t.duration), Modifier.weight(1f), Color.White.copy(.80f), 12)
                TimeLeft(t, position)
            }
            EpisodeProgress(t, position)
        }
    }
}

@Composable
private fun TimeLeft(t: Track, position: () -> Long) {
    Label(
        clock(t.duration - position()) + " left",
        Modifier.clip(CircleShape)
            .background(Color.White.copy(.15f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        Color.White,
        12,
    )
}

@Composable
private fun EpisodeProgress(t: Track, position: () -> Long) {
    val progress by
        animateFloatAsState(
            (position().toFloat() / t.duration.coerceAtLeast(1)).coerceIn(0f, 1f),
            tween(320),
            label = "Episode progress",
        )
    Box(
        Modifier.fillMaxWidth().height(9.dp).clip(CircleShape).background(Color.White.copy(.20f))
    ) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().clip(CircleShape).background(Mint))
    }
}

@Composable
fun RecordIllustration() {
    val primary = Accent
    val shade = Raised
    Canvas(Modifier.fillMaxWidth().height(128.dp)) {
        val r = size.minDimension * .445f
        val middle = center
        val vinyl = middle + Offset(.50f * r, 0f)
        drawCircle(Color(0xff101116), r, vinyl)
        for (i in 4..12) drawCircle(
            Color.White.copy(.12f),
            r * i / 13,
            vinyl,
            style = Stroke(1.dp.toPx()),
        )
        drawCircle(primary, r * .35f, vinyl)
        drawCircle(shade, r * .075f, vinyl)
        rotate(-10f, middle) {
            val origin = middle + Offset(-1.43f * r, -.92f * r)
            drawRoundRect(
                Brush.linearGradient(
                    listOf(primary, Color(0xff428f91)),
                    origin,
                    middle + Offset(.5f * r, r),
                ),
                origin,
                androidx.compose.ui.geometry.Size(r * 1.84f, r * 1.84f),
                androidx.compose.ui.geometry.CornerRadius(.22f * r),
            )
            for (i in 0..5) {
                val p = origin + Offset((.38f + i * .21f) * r, .92f * r)
                val half = listOf(.15f, .34f, .57f, .24f, .43f, .19f)[i] * r
                drawLine(
                    Color(0xff15242b),
                    p - Offset(0f, half),
                    p + Offset(0f, half),
                    .105f * r,
                    StrokeCap.Round,
                )
            }
        }
        listOf(Offset(-1.87f, .29f), Offset(1.63f, -.79f), Offset(1.94f, -.36f)).forEachIndexed {
            i,
            p ->
            val o = middle + p * r
            val v = r * (if (i == 1) .19f else .10f)
            drawPath(
                Path().apply {
                    moveTo(o.x, o.y - v)
                    quadraticTo(o.x, o.y, o.x + v, o.y)
                    quadraticTo(o.x, o.y, o.x, o.y + v)
                    quadraticTo(o.x, o.y, o.x - v, o.y)
                    quadraticTo(o.x, o.y, o.x, o.y - v)
                },
                primary,
            )
        }
    }
}
