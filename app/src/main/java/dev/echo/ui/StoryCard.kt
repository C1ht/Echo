package dev.echo.ui

import android.content.*
import android.graphics.*
import android.text.*
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import dev.echo.data.local.*
import java.io.File
import kotlinx.coroutines.*

/** What a Wrapped story card shows for one month, year or all time. */
data class Story(
    val period: String,
    val minutes: Long,
    val plays: Long,
    val tracks: List<Pair<String, String>>,
    val artists: List<String>,
    val streak: Int,
    val days: Int,
    val codec: String?,
)

/** A 1080 x 1920 story-format card. */
internal fun renderStory(cover: Bitmap?, story: Story, tint: Int): Bitmap {
    val width = 1080
    val height = 1920
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val paint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
    fun line(value: String, size: Float, max: Int = 920): StaticLayout {
        val style = TextPaint(paint).apply { textSize = size }
        return StaticLayout.Builder.obtain(value, 0, value.length, style, max)
            .setIncludePad(false)
            .setMaxLines(1)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }
    with(Canvas(image)) {
        val start = ColorUtils.blendARGB(tint, 0xff12121c.toInt(), .45f)
        drawPaint(
            Paint().apply {
                shader =
                    LinearGradient(
                        0f,
                        0f,
                        width * .6f,
                        height.toFloat(),
                        start,
                        0xff0e0e14.toInt(),
                        Shader.TileMode.CLAMP,
                    )
            }
        )
        fun draw(block: StaticLayout, x: Float, y: Float, alpha: Int = 255) {
            save()
            translate(x, y)
            block.paint.alpha = alpha
            block.draw(this)
            restore()
        }
        paint.letterSpacing = .18f
        draw(line("ECHO WRAPPED", 34f), 80f, 110f, 200)
        paint.letterSpacing = 0f
        draw(line(story.period, 64f), 80f, 166f)
        if (cover != null) {
            val bounds = RectF(680f, 96f, 1000f, 416f)
            save()
            clipPath(Path().apply { addRoundRect(bounds, 36f, 36f, Path.Direction.CW) })
            val side = minOf(cover.width, cover.height)
            val x = (cover.width - side) / 2
            val y = (cover.height - side) / 2
            drawBitmap(cover, Rect(x, y, x + side, y + side), bounds, Paint(Paint.FILTER_BITMAP_FLAG))
            restore()
        }
        val minutes =
            if (story.minutes < 1) "< 1"
            else String.format(java.util.Locale.getDefault(), "%,d", story.minutes)
        draw(line(minutes, 190f), 72f, 420f)
        draw(line("minutes listened", 44f), 80f, 650f, 210)
        val facts =
            listOfNotNull(
                "${story.plays} plays",
                "${story.days} listening days",
                if (story.streak > 1) "${story.streak} day streak" else null,
                story.codec?.let { "Mostly $it" },
            )
        draw(line(facts.joinToString("   ·   "), 34f), 80f, 730f, 190)
        var y = 860f
        if (story.tracks.isNotEmpty()) {
            paint.letterSpacing = .14f
            draw(line("TOP TRACKS", 30f), 80f, y, 170)
            paint.letterSpacing = 0f
            y += 62f
            story.tracks.take(5).forEachIndexed { i, (title, artist) ->
                draw(line("${i + 1}", 46f, 70), 80f, y)
                draw(line(title, 46f, 840), 160f, y)
                draw(line(artist, 32f, 840), 160f, y + 60f, 170)
                y += 124f
            }
            y += 20f
        }
        if (story.artists.isNotEmpty()) {
            paint.letterSpacing = .14f
            draw(line("TOP ARTISTS", 30f), 80f, y, 170)
            paint.letterSpacing = 0f
            y += 62f
            story.artists.take(3).forEachIndexed { i, name ->
                draw(line("${i + 1}   $name", 46f), 80f, y)
                y += 74f
            }
        }
        paint.textSize = 30f
        paint.alpha = 160
        drawText("Made on this device with Echo", 80f, height - 90f, paint)
    }
    return image
}

suspend fun shareStory(context: Context, story: Story, cover: Track?, tint: Int) {
    val uri =
        withContext(Dispatchers.IO) {
            // share_paths.xml exposes cache/lyrics/ through the cards FileProvider.
            val directory = File(context.cacheDir, "lyrics").apply { mkdirs() }
            directory
                .listFiles()
                ?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }
                ?.forEach { it.delete() }
            val image = renderStory(cover?.art?.bitmap(context, 320), story, tint)
            val file = File.createTempFile("Echo-Wrapped-", ".png", directory)
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            image.recycle()
            FileProvider.getUriForFile(context, context.packageName + ".cards", file)
        }
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "Echo Wrapped", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    context.startActivity(Intent.createChooser(send, "Share story card"))
}
