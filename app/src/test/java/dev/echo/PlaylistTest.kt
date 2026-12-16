package dev.echo

import dev.echo.data.repository.M3u
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PlaylistTest {
    private val paths = setOf("/sd/Music/One/a.mp3", "/sd/Music/Two/a.mp3", "/sd/Pod/b.opus")

    @Test
    fun resolvesLocalPaths() {
        val base = File("/sd/Music/Lists")
        for (path in paths) {
            assertEquals(path, M3u.resolve(M3u.line(path, base), base, paths))
            assertEquals(path, M3u.resolve(path, null, paths))
        }
        assertNull(M3u.resolve("a.mp3", null, paths))
        assertEquals("/sd/Pod/b.opus", M3u.resolve("b.opus", null, paths))
        assertNull(M3u.resolve("https://example.com/a.mp3", base, paths))
    }
}
