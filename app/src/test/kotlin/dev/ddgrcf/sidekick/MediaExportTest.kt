package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.inferMediaMime
import dev.ddgrcf.sidekick.ui.uniqueMediaFilename
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaExportTest {

    @Test
    fun `unique filename leaves free names alone`() {
        assertEquals("a.png", uniqueMediaFilename("a.png") { false })
    }

    @Test
    fun `unique filename suffixes collisions`() {
        val existing = setOf("a.png", "a (1).png")
        assertEquals("a (2).png", uniqueMediaFilename("a.png", existing::contains))
    }

    @Test
    fun `unique filename handles extensionless names`() {
        assertEquals("name (1)", uniqueMediaFilename("name") { it == "name" })
        assertEquals("archive.tar (1).gz", uniqueMediaFilename("archive.tar.gz") { it == "archive.tar.gz" })
    }

    @Test
    fun `mime inference prefers the declared type`() {
        assertEquals("image/webp", inferMediaMime("a.png", "image/webp"))
    }

    @Test
    fun `mime inference falls back to the extension`() {
        assertEquals("image/jpeg", inferMediaMime("photo.JPG", ""))
        assertEquals("image/png", inferMediaMime("photo.png", ""))
        assertEquals("application/octet-stream", inferMediaMime("data.bin", ""))
        assertEquals("application/octet-stream", inferMediaMime("noext", ""))
    }
}
