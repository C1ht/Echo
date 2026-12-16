package dev.echo.ui

import android.content.*
import android.graphics.*
import android.text.*
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import dev.echo.data.local.*
import java.io.File
import kotlinx.coroutines.*

internal fun renderCard(cover: Bitmap?, track: Track, quote: String, tint: Int): Bitmap {
    val text =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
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
    var size = 68f
    var words = layout(quote, size, 920)
    while (words.height > 868 && size > 36) {
        size -= 2f
        words = layout(quote, size, 920)
    }
    require(words.height <= 1100) { "Select fewer lyrics for the card" }
    val height = maxOf(1080, words.height + 500)
    val image = Bitmap.createBitmap(1080, height, Bitmap.Config.ARGB_8888)
    with(Canvas(image)) {
        val start = ColorUtils.blendARGB(tint, 0xff12121c.toInt(), .53f)
        drawPaint(
            Paint().apply {
                shader =
                    LinearGradient(
                        0f,
                        0f,
                        800f,
                        height.toFloat(),
                        start,
                        0xff101015.toInt(),
                        Shader.TileMode.CLAMP,
                    )
            }
        )
        val bounds = RectF(80f, 84f, 256f, 260f)
        save()
        clipPath(Path().apply { addRoundRect(bounds, 28f, 28f, Path.Direction.CW) })
        if (cover != null) {
            val side = minOf(cover.width, cover.height)
            val x = (cover.width - side) / 2
            val y = (cover.height - side) / 2
            drawBitmap(
                cover,
                Rect(x, y, x + side, y + side),
                bounds,
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
        } else {
            drawColor(0x33ffffff)
            text.textSize = 86f
            drawText("♪", 134f, 202f, text)
        }
        restore()
        fun draw(block: StaticLayout, x: Float, y: Float) {
            save()
            translate(x, y)
            block.draw(this)
            restore()
        }
        draw(layout(track.title, 46f, 698, 1), 296f, 110f)
        text.alpha = 190
        draw(layout(track.artist, 36f, 698, 1), 296f, 180f)
        text.alpha = 255
        draw(words, 80f, 320f + (height - 456 - words.height) / 2f)
        text.textSize = 34f
        text.letterSpacing = .18f
        drawText("ECHO", 80f, height - 70f, text)
    }
    return image
}

suspend fun shareLyrics(context: Context, track: Track, quote: String, tint: Int) {
    val uri =
        withContext(Dispatchers.IO) {
            val directory = File(context.cacheDir, "lyrics").apply { mkdirs() }
            directory
                .listFiles()
                ?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }
                ?.forEach { it.delete() }
            val image = renderCard(track.art.bitmap(context, 280), track, quote, tint)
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
