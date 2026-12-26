package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.inferMediaMime
import dev.ddgrcf.sidekick.ui.uniqueMediaFilename
import org.junit.Assert.assertEquals
import org.junit.Test
import dev.ddgrcf.sidekick.ui.DownloadRequest
import dev.ddgrcf.sidekick.ui.DownloadRecord
import dev.ddgrcf.sidekick.ui.DownloadRow
import dev.ddgrcf.sidekick.ui.openWorkspaceCopy
import dev.ddgrcf.sidekick.vm.FileDownloadUi
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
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
    private val report = DownloadRequest("bridge", "session", "report.pdf", path = "out/report.pdf", cwd = "/repo")

    @Test
    fun equivalentLinksShareOnePendingTransferThenOpenTheSavedCopy() = runBlocking {
        var rows = emptyList<DownloadRow>()
        var starts = 0
        val task = Job()
        val jobs = mutableMapOf<String, Job>()
        suspend fun open(req: DownloadRequest) = req.openWorkspaceCopy({ rows }, jobs, { requested ->
            starts++
            jobs[requested.key] = task
            rows = listOf(DownloadRow(DownloadRecord(requested), FileDownloadUi(active = true), ""))
        }) { it.uri.ifBlank { null } }
        val first = async(start = CoroutineStart.UNDISPATCHED) { open(report) }
        val alias = report.copy(session = "resumed", path = "/repo/out//./report.pdf")
        val second = async(start = CoroutineStart.UNDISPATCHED) { open(alias) }
        rows = listOf(DownloadRow(DownloadRecord(report, uri = "saved"), FileDownloadUi(), ""))
        task.complete()
        assertEquals("saved", first.await())
        assertEquals("saved", second.await())
        assertEquals("saved", open(alias))
        assertEquals(1, starts)
        assertFalse(report.matchesLink(alias.copy(path = "/repo/symlink/../out/report.pdf")))
    }

    @Test
    fun unusableHistoryDoesNotHideOlderCompleteCopyOrAnActiveJob() = runBlocking {
        val failed = DownloadRow(DownloadRecord(report), FileDownloadUi(error = "failed"), "")
        val expired = DownloadRow(DownloadRecord(report.copy(session = "expired"), uri = "gone"), FileDownloadUi(), "")
        val valid = DownloadRow(DownloadRecord(report.copy(session = "older"), uri = "saved"), FileDownloadUi(), "")
        val job = Job()
        var rows = listOf(failed, expired, valid)
        suspend fun open() = report.openWorkspaceCopy({ rows }, mapOf(valid.key to job), {
            error("已有副本或下载任务")
        }) { it.uri.takeIf { uri -> uri == "saved" } }
        assertEquals("saved", open())
        rows = listOf(failed, valid.copy(progress = FileDownloadUi(active = true)))
        val pending = async(start = CoroutineStart.UNDISPATCHED) { open() }
        assertFalse(pending.isCompleted)
        job.cancel()
        assertNull(pending.await())
    }

    @Test
    fun localValidationDoesNotRecreateRemovedTaskAndRedownloadsOnlyWhenMissing() = runBlocking {
        val row = DownloadRow(DownloadRecord(report, cache = "cache"), FileDownloadUi(error = "save failed"), "")
        var rows = listOf(row)
        var starts = 0
        suspend fun open(local: (DownloadRecord) -> String?) =
            report.openWorkspaceCopy({ rows }, emptyMap(), { starts++ }) { local(it) }
        assertEquals("cache", open { it.cache })
        assertNull(open { rows = emptyList(); null })
        assertEquals(0, starts)
        rows = listOf(row)
        assertNull(open { null })
        assertEquals(1, starts)
    }

    @Test
    fun aSecondClickDuringCacheLookupJoinsTheNewTransfer() = runBlocking {
        val stale = DownloadRow(DownloadRecord(report, uri = "gone"), FileDownloadUi(), "")
        var rows = listOf(stale)
        val task = Job()
        var starts = 0
        suspend fun click(duringLookup: () -> Unit = {}) = report.openWorkspaceCopy({ rows }, mapOf(report.key to task), {
            starts++
            rows = listOf(DownloadRow(DownloadRecord(report), FileDownloadUi(active = true), ""))
        }) {
            if (it.uri == "gone") duringLookup()
            it.uri.takeIf { uri -> uri == "saved" }
        }
        lateinit var second: kotlinx.coroutines.Deferred<String?>
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            click { second = async(start = CoroutineStart.UNDISPATCHED) { click() } }
        }
        rows = listOf(DownloadRow(DownloadRecord(report, uri = "saved"), FileDownloadUi(), ""))
        task.complete()
        assertEquals("saved", first.await())
        assertEquals("saved", second.await())
        assertEquals(1, starts)
    }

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
