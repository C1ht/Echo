package dev.echo

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.session.MediaSessionService
import androidx.room.Room
import dev.echo.data.local.*
import dev.echo.playback.PlaybackService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-mdpi")
class AndroidTest {
    @get:Rule(order = 0)
    val media: ExternalResource =
        object : ExternalResource() {
            private lateinit var service:
                org.robolectric.android.controller.ServiceController<PlaybackService>

            override fun before() {
                val context = RuntimeEnvironment.getApplication()
                org.robolectric.shadows.ShadowBinder.setCallingUid(context.applicationInfo.uid)
                shadowOf(context.packageManager)
                    .setPackagesForUid(context.applicationInfo.uid, context.packageName)
                val name = ComponentName(context, PlaybackService::class.java)
                val intent = Intent(MediaSessionService.SERVICE_INTERFACE).setComponent(name)
                service = Robolectric.buildService(PlaybackService::class.java, intent).create()
                shadowOf(context)
                    .setComponentNameAndServiceForBindService(name, service.get().onBind(intent))
            }

            override fun after() {
                service.destroy()
            }
        }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun startupAndNavigation() {
        compose.waitForIdle()
        compose.onNodeWithText("Session rejected the connection request.").assertDoesNotExist()
        System.getenv("ECHO_TEST_CAPTURE")?.let { path ->
            java.io.File(path).outputStream().use { out ->
                compose.runOnIdle {
                    val view = compose.activity.window.decorView
                    val image =
                        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    view.draw(Canvas(image))
                    image.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
        compose.onNodeWithText("Set up library").performScrollTo().performClick()
        compose.onNodeWithText("Local library").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Artists, songs, lyrics…").assertExists()
        compose.onNodeWithText("Library").performClick()
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Favorites").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Favorites").assertExists()
    }

    @Test
    fun scanPreservesState() {
        val db =
            Room.inMemoryDatabaseBuilder(compose.activity, EchoDb::class.java)
                .allowMainThreadQueries()
                .build()
        try {
            runBlocking {
                val dao = db.library()
                val track =
                    Track(
                        "a",
                        "u",
                        "/a",
                        "/",
                        "title",
                        "artist",
                        "album",
                        "artist",
                        "album",
                        1,
                        1,
                        2026,
                        "",
                        60000,
                        0,
                        "",
                        "FLAC",
                        900,
                        48000,
                        24,
                        null,
                        null,
                        false,
                        null,
                        null,
                    )
                dao.synchronize(listOf(track), mapOf("a" to "Line"), emptyList())
                dao.heart("a")
                dao.played("a", 1234)
                dao.shift("a", 500)
                dao.playlist("List", listOf("a", "a"))
                dao.synchronize(emptyList(), emptyMap(), listOf("a"))
                assertTrue(dao.tracks().first().isEmpty())
                dao.synchronize(
                    listOf(track.copy(title = "New title")),
                    mapOf("a" to "New line"),
                    emptyList(),
                )
                val row = dao.tracks().first().single()
                assertEquals(1, row.plays)
                assertTrue(row.favorite)
                assertEquals(500L, dao.lyrics().first().single().offset)
                assertEquals(2, dao.entries().first().size)
            }
        } finally {
            db.close()
        }
    }
}
