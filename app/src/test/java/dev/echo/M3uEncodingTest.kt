package dev.echo

import dev.echo.data.repository.M3u
import org.junit.Assert.*
import org.junit.Test

class M3uEncodingTest {
    @Test
    fun decodesUtf8AndLegacyPlaylists() {
        val path = "/sd/Music/Beyoncé/Déjà Vu.mp3"
        assertEquals(path, M3u.decode(path.toByteArray(Charsets.UTF_8)))
        assertEquals(path, M3u.decode(path.toByteArray(charset("windows-1252"))))
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "a.mp3".toByteArray()
        assertEquals("a.mp3", M3u.decode(bom).trimStart('\uFEFF'))
    }
}
