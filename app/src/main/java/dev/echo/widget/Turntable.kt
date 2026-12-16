package dev.echo.widget

import android.graphics.*

fun turntable(art: Bitmap?, playing: Boolean): Bitmap {
    val bitmap = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    with(Canvas(bitmap)) {
        paint.color = 0xff0a090f.toInt()
        drawCircle(150f, 160f, 149f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.shader =
            SweepGradient(
                150f,
                160f,
                intArrayOf(
                    0xff242129.toInt(),
                    0xff888091.toInt(),
                    0xff211d25.toInt(),
                    0xff675c74.toInt(),
                    0xff242129.toInt(),
                ),
                null,
            )
        for (i in 83..145 step 6) drawCircle(150f, 160f, i.toFloat(), paint)
        paint.style = Paint.Style.FILL
        paint.shader = null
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
