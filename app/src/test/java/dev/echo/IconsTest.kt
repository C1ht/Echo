package dev.echo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import dev.echo.ui.icons.allGlyphs
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IconsTest {
    private fun VectorGroup.paths(): List<VectorPath> = flatMap {
        when (it) {
            is VectorPath -> listOf(it)
            is VectorGroup -> it.paths()
        }
    }

    @Test
    fun everyIconIsAFullSizeGlyph() {
        val names = allGlyphs.map { it.name }
        assertEquals("duplicate icons", names.size, names.toSet().size)
        for (icon in allGlyphs) {
            assertEquals(icon.name, 24f, icon.viewportWidth)
            assertEquals(icon.name, 24f, icon.viewportHeight)
            val paths = icon.root.paths()
            assertTrue(icon.name, paths.isNotEmpty())
            for (path in paths) {
                assertTrue(icon.name, path.pathData.size > 1)
                assertTrue(icon.name, path.fill != null || path.stroke != null)
                val bounds = path.pathData.toPath().getBounds()
                assertTrue("${icon.name} leaves the grid: $bounds", bounds.left >= 1.5f)
                assertTrue("${icon.name} leaves the grid: $bounds", bounds.top >= 1.5f)
                assertTrue("${icon.name} leaves the grid: $bounds", bounds.right <= 22.5f)
                assertTrue("${icon.name} leaves the grid: $bounds", bounds.bottom <= 22.5f)
            }
        }
    }

    private fun Canvas.icon(icon: ImageVector, x: Float, y: Float, size: Float, color: Int) {
        save()
        translate(x, y)
        scale(size / 24f, size / 24f)
        for (path in icon.root.paths()) {
            val shape = path.pathData.toPath().asAndroidPath()
            if (path.pathFillType == PathFillType.EvenOdd)
                shape.fillType = android.graphics.Path.FillType.EVEN_ODD
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
            if (path.fill is SolidColor) drawPath(shape, paint.apply { style = Paint.Style.FILL })
            if (path.stroke is SolidColor)
                drawPath(
                    shape,
                    paint.apply {
                        style = Paint.Style.STROKE
                        strokeWidth = path.strokeLineWidth
                        strokeCap =
                            if (path.strokeLineCap == StrokeCap.Round) Paint.Cap.ROUND
                            else Paint.Cap.BUTT
                        strokeJoin =
                            if (path.strokeLineJoin == StrokeJoin.Round) Paint.Join.ROUND
                            else Paint.Join.MITER
                    },
                )
        }
        restore()
    }

    /** Draws build/icons/contact-sheet.png: each icon large, at 24 and 18 px, and on dark. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun contactSheet() {
        val icons = allGlyphs
        val columns = 6
        val cellW = 300
        val cellH = 170
        val rows = (icons.size + columns - 1) / columns
        val sheet = Bitmap.createBitmap(columns * cellW, rows * cellH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)
        val label =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 16f
            }
        val grid = Paint().apply { color = 0xffeef0f2.toInt() }
        val dark = Paint().apply { color = 0xff181818.toInt() }
        icons.forEachIndexed { i, icon ->
            val x = (i % columns) * cellW.toFloat()
            val y = (i / columns) * cellH.toFloat()
            canvas.drawRect(x + 10, y + 10, x + 130, y + 130, grid)
            canvas.icon(icon, x + 10, y + 10, 120f, Color.BLACK)
            canvas.icon(icon, x + 145, y + 20, 48f, Color.BLACK)
            canvas.icon(icon, x + 205, y + 20, 24f, Color.BLACK)
            canvas.icon(icon, x + 240, y + 20, 18f, Color.BLACK)
            canvas.drawRect(x + 145, y + 80, x + 290, y + 130, dark)
            canvas.icon(icon, x + 155, y + 93, 24f, Color.WHITE)
            canvas.icon(icon, x + 195, y + 85, 40f, 0xffa6eacc.toInt())
            canvas.icon(icon, x + 245, y + 96, 18f, Color.WHITE)
            canvas.drawText(icon.name.removePrefix("Echo."), x + 10, y + 155, label)
        }
        val out = File("build/icons/contact-sheet.png")
        out.parentFile!!.mkdirs()
        out.outputStream().use { assertTrue(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        assertNotEquals(Color.WHITE, sheet.getPixel(70, 70))
    }
}
