package dev.echo.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import dev.echo.data.local.*
import kotlin.math.*

@Composable
fun Backdrop(t: Track, content: @Composable () -> Unit) {
    val p = Pref.current
    val blurred = p.playerStyle() == "Liquid Glass" || p[Keys.blur] == true
    val context = LocalContext.current
    val gradient =
        Brush.verticalGradient(listOf(Tint.current, MaterialTheme.colorScheme.background))
    Box(Modifier.fillMaxSize().background(gradient)) {
        if (blurred) {
            // Downsample first so even Android 8–11 gets a soft backdrop without RenderEffect.
            var art by remember(t.art) { mutableStateOf<ImageBitmap?>(null) }
            LaunchedEffect(t.art) {
                art = t.art.bitmap(context, 64)?.let {
                    android.graphics.Bitmap.createScaledBitmap(it, 16, 16, true).asImageBitmap()
                }
            }
            art?.let {
                Image(
                    it,
                    null,
                    Modifier.fillMaxSize().scale(1.17f).blur(26.dp),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                )
                Box(
                    Modifier.fillMaxSize()
                        .background(gradient, alpha = if (p.themeName() == "Light") .78f else .68f)
                )
            }
        }
        content()
    }
}

@Composable
fun Transport(icon: ImageVector, label: String, primary: Boolean = false, onClick: () -> Unit) {
    val style = Pref.current.playerStyle()
    val expressive = style == "Expressive"
    val glass = style == "Liquid Glass"
    val source = remember { MutableInteractionSource() }
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 380
    val w =
        when {
            primary && expressive && !compact -> 94
            primary -> if (compact) 62 else 72
            expressive && !compact -> 60
            else -> 48
        }
    val shape = RoundedCornerShape(if (expressive && primary && label == "Pause") 23.dp else 48.dp)
    val color =
        when {
            glass -> Ink.copy(if (primary) .24f else .12f)
            primary -> Accent
            expressive -> Accent.copy(.16f)
            else -> Color.Transparent
        }
    Box(
        Modifier.size(w.dp, if (primary) 68.dp else 52.dp)
            .pressMotion(source)
            .clip(shape)
            .background(color)
            .then(if (glass) Modifier.border(1.dp, Ink.copy(.20f), shape) else Modifier)
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            label,
            Modifier.size(if (primary) 44.dp else 32.dp),
            tint = if (primary && !glass) OnAccent else Ink,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineSlider(
    track: Track,
    playing: Boolean,
    position: Long,
    duration: Long,
    drag: (Float) -> Unit,
    finish: () -> Unit,
) {
    val style = Pref.current.playerStyle()
    val context = LocalContext.current
    val waveform = style == "SoundCloud"
    val wave = style == "Expressive"
    var peaks by remember(track.uri, track.stamp, waveform) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(track.uri, track.stamp, waveform) {
        if (waveform) peaks = Waveform.load(context, track)
    }
    val limit = duration.coerceAtLeast(1).toFloat()
    val progress = (position / limit).coerceIn(0f, 1f)
    if (!wave && (!waveform || peaks == null)) {
        Slider(position.toFloat(), drag, valueRange = 0f..limit, onValueChangeFinished = finish)
        return
    }
    val amplitude =
        animateFloatAsState(
            if (playing && wave) 1f else 0f,
            spring(.85f, 180f),
            label = "Wave height",
        )
    val phase =
        if (playing && wave)
            rememberInfiniteTransition(label = "Playback")
                .animateFloat(
                    0f,
                    2f * PI.toFloat(),
                    infiniteRepeatable(tween(1100, easing = LinearEasing)),
                    label = "Wave phase",
                )
        else null
    val active =
        if (waveform)
            (if (Pref.current.themeName() == "Light") Color(0xffbf4400) else Color(0xffff884b))
        else Accent
    val quiet = Ink.copy(.28f)
    Slider(
        position.toFloat(),
        drag,
        Modifier.height(if (waveform) 82.dp else 48.dp),
        valueRange = 0f..limit,
        onValueChangeFinished = finish,
        thumb = {
            Box(Modifier.size(5.dp, if (waveform) 74.dp else 25.dp).background(active, CircleShape))
        },
        track = {
            Canvas(Modifier.fillMaxWidth().height(if (waveform) 72.dp else 26.dp)) {
                val x = size.width * progress
                val y = center.y
                val data = peaks
                if (waveform && data != null) {
                    val n = (size.width / 3.5.dp.toPx()).toInt().coerceIn(1, data.size)
                    for (i in 0 until n) {
                        val px = (i + .5f) * size.width / n
                        var peak = 0f
                        for (j in (i * data.size / n) until ((i + 1) * data.size / n)) peak =
                            max(peak, data[j])
                        val h = max(1.dp.toPx(), peak * y * .94f)
                        drawLine(
                            if (px <= x) active else quiet,
                            Offset(px, y - h),
                            Offset(px, y + h),
                            2.dp.toPx(),
                            StrokeCap.Round,
                        )
                    }
                } else {
                    val gap = 8.dp.toPx()
                    if (x + gap < size.width)
                        drawLine(
                            quiet,
                            Offset(x + gap, y),
                            Offset(size.width, y),
                            4.dp.toPx(),
                            StrokeCap.Round,
                        )
                    if (x > gap) {
                        val path = Path()
                        val a = amplitude.value * 4.dp.toPx()
                        val angle = phase?.value ?: 0f
                        val k = (2 * PI / 32.dp.toPx()).toFloat()
                        for (i in 0..(x - gap).toInt() step 2) {
                            val dy = y + a * sin(k * i - angle)
                            if (i == 0) path.moveTo(0f, dy) else path.lineTo(i.toFloat(), dy)
                        }
                        drawPath(path, active, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
            }
        },
    )
}
