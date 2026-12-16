package dev.echo.ui

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import dev.echo.data.local.*
import java.io.File
import kotlinx.coroutines.*

enum class CardTheme(val label: String) {
    Blur("Blurred art"),
    Amoled("AMOLED dark"),
    Vibrant("Vibrant gradient"),
    Vinyl("Retro vinyl"),
}

private const val WIDTH = 1080

/**
 * Draws a lyric card at 1080 px wide times [scale]. The layout works in 1080-wide units, so every
 * scale gives the same card at a different resolution.
 */
internal fun renderCard(
    cover: Bitmap?,
    track: Track,
    quote: String,
    tint: Int,
    theme: CardTheme = CardTheme.Vibrant,
    footer: Boolean = true,
    scale: Float = 1f,
): Bitmap {
    val vinyl = theme == CardTheme.Vinyl
    val ink = if (vinyl) 0xfff3e6cf.toInt() else Color.WHITE
    val text =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            typeface =
                if (vinyl) Typeface.create(Typeface.SERIF, Typeface.BOLD)
                else Typeface.create("sans-serif", Typeface.BOLD)
        }
    fun layout(value: String, size: Float, max: Int, lines: Int = Int.MAX_VALUE): StaticLayout {
        val style = TextPaint(text).apply { textSize = size }
        return StaticLayout.Builder.obtain(value, 0, value.length, style, max)
            .setIncludePad(false)
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setLineSpacing(6f, 1f)
            .build()
    }
    require(quote.length <= 1600) { "Select fewer lyrics for the card" }
    val left = if (theme == CardTheme.Amoled) 112f else 80f
    val measure = (WIDTH - left - 80f).toInt()
    var size = 68f
    var words = layout(quote, size, measure)
    while (words.height > 868 && size > 36) {
        size -= 2f
        words = layout(quote, size, measure)
    }
    require(words.height <= 1100) { "Select fewer lyrics for the card" }
    val top = if (vinyl) 420 else 200
    val bottom = if (footer) 280 else 140
    val height = maxOf(1080, words.height + top + bottom + 80)
    val image =
        Bitmap.createBitmap(
            (WIDTH * scale).toInt(),
            (height * scale).toInt(),
            Bitmap.Config.ARGB_8888,
        )
    with(Canvas(image)) {
        scale(scale, scale)
        val w = WIDTH.toFloat()
        val h = height.toFloat()
        when (theme) {
            CardTheme.Amoled -> drawColor(Color.BLACK)
            CardTheme.Vibrant -> {
                val palette = cover?.let { Palette.from(it).maximumColorCount(16).generate() }
                val bright = palette?.getVibrantColor(palette.getDominantColor(tint)) ?: tint
                val deep =
                    palette?.getDarkMutedColor(palette.getDarkVibrantColor(0xff101015.toInt()))
                        ?: 0xff101015.toInt()
                val colors =
                    intArrayOf(
                        ColorUtils.blendARGB(bright, Color.BLACK, .2f),
                        ColorUtils.blendARGB(deep, Color.BLACK, .35f),
                        0xff0c0c10.toInt(),
                    )
                drawPaint(
                    Paint().apply {
                        shader =
                            LinearGradient(0f, 0f, w * .7f, h, colors, null, Shader.TileMode.CLAMP)
                    }
                )
            }
            CardTheme.Blur -> {
                drawColor(ColorUtils.blendARGB(tint, Color.BLACK, .5f))
                if (cover != null) {
                    // Shrinking and stretching back softens the art on every API level.
                    val tiny = Bitmap.createScaledBitmap(cover, 12, 12, true)
                    val small = Bitmap.createScaledBitmap(tiny, 48, 48, true)
                    val side = maxOf(w, h)
                    drawBitmap(
                        small,
                        null,
                        RectF((w - side) / 2, (h - side) / 2, (w + side) / 2, (h + side) / 2),
                        Paint(Paint.FILTER_BITMAP_FLAG),
                    )
                    if (tiny !== cover) tiny.recycle()
                    small.recycle()
                }
                drawPaint(
                    Paint().apply {
                        shader =
                            LinearGradient(
                                0f,
                                0f,
                                0f,
                                h,
                                0x66000000,
                                0xcc000000.toInt(),
                                Shader.TileMode.CLAMP,
                            )
                    }
                )
            }
            CardTheme.Vinyl -> {
                drawPaint(
                    Paint().apply {
                        shader =
                            LinearGradient(
                                0f,
                                0f,
                                w,
                                h,
                                0xff4b3324.toInt(),
                                0xff1f1610.toInt(),
                                Shader.TileMode.CLAMP,
                            )
                    }
                )
                val cx = w - 150f
                val cy = 170f
                val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff141110.toInt() }
                drawCircle(cx, cy, 300f, disc)
                disc.style = Paint.Style.STROKE
                disc.strokeWidth = 2f
                disc.color = 0x22ffffff
                var r = 290f
                while (r > 120f) {
                    drawCircle(cx, cy, r, disc)
                    r -= 14f
                }
                val label = RectF(cx - 110f, cy - 110f, cx + 110f, cy + 110f)
                save()
                clipPath(Path().apply { addOval(label, Path.Direction.CW) })
                if (cover != null) drawSquare(cover, label) else drawColor(tint)
                restore()
                disc.style = Paint.Style.FILL
                disc.color = 0xff1f1610.toInt()
                drawCircle(cx, cy, 10f, disc)
            }
        }
        fun draw(block: StaticLayout, x: Float, y: Float) {
            save()
            translate(x, y)
            block.draw(this)
            restore()
        }
        val quoteTop = top + (h - top - bottom - words.height) / 2f
        if (theme == CardTheme.Amoled)
            drawRoundRect(
                RectF(72f, quoteTop, 82f, quoteTop + words.height),
                5f,
                5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.blendARGB(tint, Color.WHITE, .35f)
                },
            )
        draw(words, left, quoteTop)
        text.textSize = 34f
        text.letterSpacing = .18f
        text.alpha = 220
        drawText("ECHO", 80f, 120f, text)
        text.letterSpacing = 0f
        text.alpha = 255
        if (footer) {
            val bounds = RectF(80f, h - 220f, 220f, h - 80f)
            save()
            clipPath(Path().apply { addRoundRect(bounds, 24f, 24f, Path.Direction.CW) })
            if (cover != null) drawSquare(cover, bounds)
            else {
                drawColor(0x33ffffff)
                text.textSize = 70f
                drawText("♪", 128f, h - 126f, text)
            }
            restore()
            draw(layout(track.title, 44f, 748, 1), 252f, h - 206f)
            text.alpha = 190
            val byline = listOf(track.artist, track.album).filter { it.isNotBlank() }
            draw(layout(byline.joinToString(" · "), 34f, 748, 1), 252f, h - 140f)
            text.alpha = 255
        }
    }
    return image
}

private fun Canvas.drawSquare(cover: Bitmap, bounds: RectF) {
    val side = minOf(cover.width, cover.height)
    val x = (cover.width - side) / 2
    val y = (cover.height - side) / 2
    drawBitmap(cover, Rect(x, y, x + side, y + side), bounds, Paint(Paint.FILTER_BITMAP_FLAG))
}

private fun cardName() = "Echo-lyrics-${System.currentTimeMillis()}.png"

suspend fun shareCard(context: Context, image: Bitmap) {
    val uri =
        withContext(Dispatchers.IO) {
            val directory = File(context.cacheDir, "lyrics").apply { mkdirs() }
            directory
                .listFiles()
                ?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }
                ?.forEach { it.delete() }
            val file = File.createTempFile("Echo-", ".png", directory)
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            FileProvider.getUriForFile(context, context.packageName + ".cards", file)
        }
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "Echo", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    context.startActivity(Intent.createChooser(send, "Share lyric card"))
}

/** Saves the card to Pictures/Echo. Below API 29 the caller must hold the storage permission. */
suspend fun saveCard(context: Context, image: Bitmap) =
    withContext(Dispatchers.IO) {
        val name = cardName()
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = context.contentResolver
            val values =
                ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/Echo",
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            val uri =
                requireNotNull(cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)) {
                    "Pictures is unavailable"
                }
            try {
                requireNotNull(cr.openOutputStream(uri)).use {
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                cr.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
            } catch (e: Exception) {
                cr.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val folder =
                File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "Echo",
                )
            check(folder.isDirectory || folder.mkdirs()) { "Pictures is unavailable" }
            val file = File(folder, name)
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            MediaScannerConnection.scanFile(context, arrayOf(file.path), null, null)
        }
    }

/** Lyric card studio: pick a theme and footer, preview, then save or share a 2160 px PNG. */
@Composable
fun CardStudio(t: Track, quote: String, close: () -> Unit) {
    val vm = VM.current
    val context = LocalContext.current
    val prefs = Pref.current
    val tint = Tint.current.toArgb()
    val theme =
        CardTheme.entries.firstOrNull { it.name == prefs[Keys.cardTheme] } ?: CardTheme.Vibrant
    val footer = prefs[Keys.cardFooter] != false
    var cover by remember(t.id) { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(t.id) { cover = runCatching { t.art.bitmap(context, 720) }.getOrNull() }
    LaunchedEffect(cover, theme, footer, quote, tint) {
        preview =
            withContext(Dispatchers.Default) {
                runCatching { renderCard(cover, t, quote, tint, theme, footer, .5f) }.getOrNull()
            }
    }
    fun export(action: suspend (Bitmap) -> Unit) {
        busy = true
        vm.run {
            try {
                val image =
                    withContext(Dispatchers.Default) {
                        renderCard(cover, t, quote, tint, theme, footer, 2f)
                    }
                action(image)
            } finally {
                busy = false
            }
        }
    }
    fun save() =
        export {
            saveCard(context, it)
            vm.messages.emit("Saved to Pictures/Echo")
        }
    val legacy =
        rememberLauncherForActivityResult(RequestPermission()) {
            if (it) save() else vm.messages.tryEmit("Storage access declined")
        }
    BackHandler(onBack = close)
    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) {}
            .systemBarsPadding()
    ) {
        Top("Lyric card", close)
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            preview?.let {
                Image(
                    it.asImageBitmap(),
                    "Card preview",
                    Modifier.clip(CardShape),
                    contentScale = ContentScale.Fit,
                )
            } ?: CircularProgressIndicator()
        }
        Spacer(Modifier.height(12.dp))
        Chips(CardTheme.entries.map { it.label }, theme.label) { label ->
            CardTheme.entries.firstOrNull { it.label == label }?.let {
                vm.set(Keys.cardTheme, it.name)
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Toggle("Show track, artist and album", Keys.cardFooter, true)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    val write = Manifest.permission.WRITE_EXTERNAL_STORAGE
                    if (
                        Build.VERSION.SDK_INT < 29 &&
                            ContextCompat.checkSelfPermission(context, write) !=
                                PackageManager.PERMISSION_GRANTED
                    )
                        legacy.launch(write)
                    else save()
                },
                modifier = Modifier.weight(1f),
            ) {
                Text("Save to Pictures")
            }
            Button(
                enabled = !busy,
                onClick = { export { shareCard(context, it) } },
                modifier = Modifier.weight(1f),
            ) {
                Text("Share PNG")
            }
        }
    }
}
