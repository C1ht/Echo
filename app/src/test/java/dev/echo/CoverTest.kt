package dev.echo

import dev.echo.data.local.*
import java.io.*
import org.junit.Assert.*
import org.junit.Test

class CoverTest {
    @Test
    fun ffmpegAttachmentsAndVorbisPictures() {
        val dir = System.getenv("ECHO_TEST_AUDIO") ?: return
        val bytes = File(dir, "cover.jpg").readBytes()
        File(dir, "art.m4a").inputStream().use {
            assertArrayEquals("M4A", bytes, CoverTags.read(it))
        }
        val writer = TagWriter(emptyMap(), Cover(bytes, 320, 180))
        listOf("mp3", "flac", "opus", "ogg").forEach { ext ->
            val result = ByteArrayOutputStream()
            File(dir, "test.$ext").inputStream().use { writer.rewrite(ext, it, result) }
            assertArrayEquals(ext, bytes, CoverTags.read(result.toByteArray().inputStream()))
        }
    }

    @Test
    fun id3WithWideCover() {
        val cover = ByteArray(130000) { (it * 19).toByte() }
        val out = ByteArrayOutputStream()
        TagWriter(emptyMap(), Cover(cover, 1280, 720))
            .rewrite("mp3", (byteArrayOf(-1, -5) + ByteArray(80)).inputStream(), out)
        assertArrayEquals(cover, CoverTags.read(out.toByteArray().inputStream()))
    }

    @Test
    fun unknownContainerDoesNotUseUnrelatedBytes() {
        assertNull(CoverTags.read(ByteArray(120).inputStream()))
    }
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [35])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class AndroidCoverTest {
    @Test
    fun decodeAllContainers() {
        val dir = System.getenv("ECHO_TEST_AUDIO") ?: return
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val writer = TagWriter(emptyMap(), Cover(File(dir, "cover.jpg").readBytes(), 320, 180))
        for (ext in listOf("flac", "mp3", "ogg", "opus", "m4a")) {
            val file = File(context.cacheDir, "track.$ext")
            if (ext == "m4a") File(dir, "art.m4a").copyTo(file, overwrite = true)
            else
                File(dir, "test.$ext").inputStream().use { src ->
                    file.outputStream().use { writer.rewrite(ext, src, it) }
                }
            val art = Artwork(android.net.Uri.fromFile(file).toString(), null, "embedded")
            val bitmap = kotlinx.coroutines.runBlocking { art.bitmap(context, 160) }
            assertNotNull(ext, bitmap)
            assertEquals(320, bitmap!!.width)
            assertEquals(180, bitmap.height)
        }
    }

    @Test
    fun brokenAttachmentFallsBackToFolderJpeg() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val audio = File(context.cacheDir, "track.mp3")
        val image = File(context.cacheDir, "folder.jpg")
        audio.outputStream().use {
            TagWriter(emptyMap(), Cover(ByteArray(128), 40, 80))
                .rewrite("mp3", (byteArrayOf(-1, -5) + ByteArray(30)).inputStream(), it)
        }
        val tile =
            android.graphics.Bitmap.createBitmap(480, 270, android.graphics.Bitmap.Config.ARGB_8888)
        tile.eraseColor(android.graphics.Color.RED)
        image.outputStream().use {
            assertTrue(tile.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it))
        }
        val art = Artwork(audio.toURI().toString(), image.toURI().toString(), "1")
        val decoded = kotlinx.coroutines.runBlocking { art.bitmap(context, 160) }
        assertNotNull(decoded)
        assertEquals(480, decoded!!.width)
        assertEquals(270, decoded.height)
        assertNull(
            kotlinx.coroutines.runBlocking {
                art.copy(fallback = null, stamp = "2").bitmap(context, 160)
            }
        )
    }
}
