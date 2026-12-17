package dev.echo.widget

import android.graphics.*
import android.view.View
import android.widget.RemoteViews
import dev.echo.R

/**
 * The still parts of the turntable widget on a clear 320 px square: the cover label, the
 * spindle and the tonearm, which rests on the record while [playing]. The grooved record under
 * it is `R.drawable.turntable_record`, drawn on the same grid, so it can spin on its own.
 */
fun turntable(art: Bitmap?, playing: Boolean): Bitmap {
    val bitmap = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    with(Canvas(bitmap)) {
        paint.color = 0xff8bf1c1.toInt()
        drawCircle(150f, 160f, 80f, paint)
        if (art != null) {
            save()
            clipPath(Path().apply { addCircle(150f, 160f, 77f, Path.Direction.CW) })
            val r = minOf(art.width, art.height) / 2
            val x = art.width / 2
            val y = art.height / 2
            drawBitmap(art, Rect(x - r, y - r, x + r, y + r), Rect(73, 83, 227, 237), paint)
            restore()
        }
        paint.color = Color.WHITE
        drawCircle(150f, 160f, 7f, paint)
        drawCircle(288f, 33f, 22f, paint)
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 9f
        val tip = if (playing) 242f else 307f
        drawLine(288f, 33f, tip, 128f, paint)
        paint.strokeWidth = 18f
        drawLine(tip, 128f, tip - 10, 149f, paint)
    }
    return bitmap
}

/** The record as RemoteViews: it spins only while [playing], so a paused widget costs nothing. */
fun turntableViews(packageName: String, top: Bitmap, playing: Boolean) =
    RemoteViews(packageName, R.layout.widget_turntable_record).apply {
        setViewVisibility(R.id.record_spin, if (playing) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.record_still, if (playing) View.GONE else View.VISIBLE)
        setImageViewBitmap(R.id.record_top, top)
    }
