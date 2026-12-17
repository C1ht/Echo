package dev.echo

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.RotateDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import dev.echo.widget.turntable
import dev.echo.widget.turntableViews
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TurntableWidgetTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun inflate(playing: Boolean): View {
        val top = turntable(null, playing)
        return turntableViews(context.packageName, top, playing)
            .apply(context, FrameLayout(context))
    }

    @Test
    fun spinsOnlyWhilePlaying() {
        val playing = inflate(true)
        val spin = playing.findViewById<ProgressBar>(R.id.record_spin)
        assertEquals(View.VISIBLE, spin.visibility)
        assertEquals(View.GONE, playing.findViewById<View>(R.id.record_still).visibility)
        assertTrue(spin.isIndeterminate)
        assertTrue(spin.indeterminateDrawable is RotateDrawable)

        val paused = inflate(false)
        assertEquals(View.GONE, paused.findViewById<View>(R.id.record_spin).visibility)
        assertEquals(View.VISIBLE, paused.findViewById<View>(R.id.record_still).visibility)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun labelLeavesTheRecordClear() {
        val cover =
            Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
        val top = turntable(cover, false)
        assertEquals(Color.CYAN, top.getPixel(180, 160))
        // The grooves come from the spinning drawable, so the overlay is clear over them.
        assertEquals(Color.TRANSPARENT, top.getPixel(150, 160 - 120))
    }
}
