package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.inferMediaMime
import dev.ddgrcf.sidekick.ui.uniqueMediaFilename
import org.junit.Assert.assertEquals
import org.junit.Test
import dev.ddgrcf.sidekick.ui.DownloadRequest
import dev.ddgrcf.sidekick.ui.DownloadRecord
import dev.ddgrcf.sidekick.ui.safeDisplayName
import dev.ddgrcf.sidekick.ui.localCopy
import dev.ddgrcf.sidekick.ui.matchesLink
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertNotEquals

class MediaExportTest {
    @Test
    fun apkPrefersCompletePrivateCopyAndFallsBackToReadableDownload() {
        val file = java.io.File.createTempFile("install", ".apk")
        try {
            file.writeText("data")
            val req = DownloadRequest("bridge", "history", "app.APK", path = "/app.APK")
            val row = DownloadRecord(req, uri = "content://download/1", cache = file.path, savedBytes = 4)
            assertEquals("private", row.localCopy({ error("无需访问公共文件") }, { "private" }))
            assertEquals(row.uri, row.localCopy({ 4L }, { null }))
            file.writeText("x")
            assertEquals(row.uri, row.localCopy({ 4L }, { error("不完整") }))
            assertNull(row.localCopy({ null }, { error("不完整") }))
        } finally {
            file.delete()
        }
    }

    @Test
    fun downloadIdentitySurvivesRestoreAndSeparatesDirectories() {
        val req = DownloadRequest("bridge", "session", "file.pdf", path = "file.pdf", cwd = "/one")
        val record = DownloadRecord(req, uri = "content://test/1")
        val restored = Json.decodeFromString<DownloadRecord>(Json.encodeToString(record))
        assertEquals(record.key, restored.key)
        assertNotEquals(req.key, req.copy(bridge = "other").key)
        assertNotEquals(req.key, req.copy(cwd = "/two").key)
        assertNotEquals(req.key, req.copy(session = "other").key)
    }

    @Test
    fun linkMatchesRestoredConversationButNeverAnotherWorkspaceFile() {
        val req = DownloadRequest("bridge", "s", "report.pdf", path = "out/report.pdf", cwd = "/repo/")
        val resumed = req.copy(session = "new", remoteSid = "new")
        assertTrue(req.matchesLink(resumed))
        assertTrue(req.matchesLink(resumed.copy(path = "/repo/out/report.pdf", cwd = "")))
        assertFalse(req.matchesLink(resumed.copy(cwd = "/other")))
        assertFalse(req.matchesLink(resumed.copy(bridge = "other")))
        assertFalse(req.matchesLink(resumed.copy(path = "other/report.pdf")))
        assertFalse(req.matchesLink(resumed.copy(path = "", mediaId = "media")))
        assertFalse(req.copy(cwd = "").matchesLink(resumed.copy(cwd = "")))
    }

    @Test
    fun savedLinkSurvivesRestartAndCacheCleanup() {
        val req = DownloadRequest("bridge", "s", "a", path = "/a")
        val saved = DownloadRecord(req, uri = "content://test/1", savedBytes = 123)
        val restored = Json.decodeFromString<DownloadRecord>(Json.encodeToString(saved))
        assertEquals(saved.uri, restored.localCopy({ 123L }, { error("不应访问缓存") }))
        assertNull(restored.localCopy({ null }, { error("无缓存") }))
        assertNull(restored.localCopy({ 12L }, { error("无缓存") }))
        assertNull(restored.localCopy({ 0L }, { error("无缓存") }))
    }

    @Test
    fun missingPublicFileFallsBackToCompleteLocalCopyOnly() {
        val file = java.io.File.createTempFile("workspace-link", ".txt")
        try {
            file.writeText("data")
            val req = DownloadRequest("bridge", "s", "a", path = "/a")
            val row = DownloadRecord(req, uri = "content://test/1", cache = file.path, savedBytes = 4)
            fun open() = row.localCopy({ null }, { "cached" })
            assertEquals("cached", open())
            file.writeText("x")
            assertNull(open())
            file.delete()
            assertNull(open())
        } finally {
            file.delete()
        }
    }

    @Test
    fun downloadedNamesStayInsideTarget() {
        assertEquals("a.pdf", safeDisplayName("../../a.pdf"))
        assertEquals("attachment", safeDisplayName(".."))
        assertEquals("a.txt", safeDisplayName("docs\\a.txt"))
        assertEquals("application/pdf", inferMediaMime("a.PDF", "application/octet-stream"))
    }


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
