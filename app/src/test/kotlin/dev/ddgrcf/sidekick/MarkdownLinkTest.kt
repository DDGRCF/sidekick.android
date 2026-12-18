package dev.ddgrcf.sidekick

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.net.Uri
import dev.ddgrcf.sidekick.ui.openWithFallback
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.ui.MarkdownLinkHandler
import dev.ddgrcf.sidekick.ui.fileLinkPath
import dev.ddgrcf.sidekick.ui.isExternalLinkScheme
import dev.ddgrcf.sidekick.ui.linkScheme
import dev.ddgrcf.sidekick.ui.workspaceRelativeLinkPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Regression for the crash where an agent-written `file:///…` link in prose was handed to
 * `Intent(ACTION_VIEW)` by Compose's default UriHandler and the system threw
 * `FileUriExposedException` out of `Instrumentation.execStartActivity`.
 */
@RunWith(RobolectricTestRunner::class)
class MarkdownLinkTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun nextStartedActivity(): Intent? =
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).nextStartedActivity

    private val fallbackContext = object : ContextWrapper(context) {
        override fun startActivity(intent: Intent) {
            if (intent.action == Intent.ACTION_VIEW) throw ActivityNotFoundException()
            super.startActivity(intent)
        }
    }

    @Test
    fun galleryLinksWithoutSchemeUseTheSameWorkspaceDownload() {
        val opened = mutableListOf<String>()
        val handler = MarkdownLinkHandler(workspaceCwd = "/repo", onOpenWorkspaceFile = { opened += it })
        handler.open(context, "/repo/docs/gallery%20page.html#slide1")
        handler.open(context, "./docs/gallery%20page.html")
        handler.open(context, "docs/gallery%20page.html")
        handler.open(context, "file:///repo/docs/gallery%20page.html")
        assertEquals(List(4) { "docs/gallery page.html" }, opened)
        assertNull(nextStartedActivity())
    }

    @Test
    fun galleryOpensInReadOnlyChooserEvenWithDefaultViewer() {
        val uri = Uri.parse("content://workstation/gallery.html")
        val mime = dev.ddgrcf.sidekick.ui.inferMediaMime("gallery.html", "")
        assertNull(openWithFallback(context, uri, mime, chooseApp = true))
        val chooser = requireNotNull(nextStartedActivity())
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val view = chooser.extras?.get(Intent.EXTRA_INTENT) as Intent
        assertEquals("text/html", view.type)
        assertEquals(uri, view.data)
        assertTrue(view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, view.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    @Test
    fun missingFileViewerOffersReadOnlyChooser() {
        val uri = Uri.parse("content://workstation/report.pdf")
        assertNull(openWithFallback(fallbackContext, uri, "application/pdf"))
        val chooser = requireNotNull(nextStartedActivity())
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val target = chooser.extras?.get(Intent.EXTRA_INTENT) as Intent
        assertEquals(Intent.ACTION_VIEW, target.action)
        assertEquals("*/*", target.type)
        assertEquals(uri, target.data)
        assertTrue(target.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, target.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val share = chooser.getParcelableArrayExtra(Intent.EXTRA_ALTERNATE_INTENTS)!!.single() as Intent
        assertEquals(Intent.ACTION_SEND, share.action)
        assertEquals("application/pdf", share.type)
        assertEquals(uri, share.clipData?.getItemAt(0)?.uri)
    }

    @Test
    fun missingBrowserOffersSystemChooserWithLinkSharing() {
        val url = "https://example.com/guide"
        MarkdownLinkHandler().open(fallbackContext, url)
        val chooser = requireNotNull(nextStartedActivity())
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val target = chooser.extras?.get(Intent.EXTRA_INTENT) as Intent
        assertEquals(url, target.dataString)
        val share = chooser.getParcelableArrayExtra(Intent.EXTRA_ALTERNATE_INTENTS)!!.single() as Intent
        assertEquals(url, share.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun noGenericChooserForApksOrRejectedSchemes() {
        assertEquals("未找到系统安装器", openWithFallback(fallbackContext,
            Uri.parse("content://workstation/app.apk"), "application/vnd.android.package-archive"))
        assertEquals("不支持此链接", openWithFallback(fallbackContext, Uri.parse("file:///secret")))
        assertNull(nextStartedActivity())
    }

    @Test
    fun `scheme parsing separates http from everything else`() {
        assertEquals("http", linkScheme("http://example.com/a"))
        assertEquals("https", linkScheme("HTTPS://example.com"))
        assertEquals("file", linkScheme("file:///home/r/x.txt"))
        assertEquals("sidekick", linkScheme("sidekick://session/s-1"))
        assertEquals("mailto", linkScheme("mailto:me@example.com"))
        assertNull(linkScheme("/home/r/relative.txt"))
        assertNull(linkScheme("foo/bar:baz"))
        assertNull(linkScheme("C:/Users/x"))
    }

    @Test
    fun `only http mail and tel are handed to another app`() {
        assertTrue(isExternalLinkScheme("http"))
        assertTrue(isExternalLinkScheme("https"))
        assertTrue(isExternalLinkScheme("mailto"))
        assertTrue(isExternalLinkScheme("tel"))
        assertFalse(isExternalLinkScheme("file"))
        assertFalse(isExternalLinkScheme("sidekick"))
        assertFalse(isExternalLinkScheme("javascript"))
        assertFalse(isExternalLinkScheme("intent"))
        assertFalse(isExternalLinkScheme("data"))
        assertFalse(isExternalLinkScheme(null))
    }

    @Test
    fun `file link paths are percent-decoded`() {
        assertEquals("/home/r/build log.txt", fileLinkPath("file:///home/r/build%20log.txt"))
        assertEquals("/home/r/x.apk", fileLinkPath("file:///home/r/x.apk"))
    }

    @Test
    fun `only paths inside the workspace become relative`() {
        val cwd = "/home/r/Scripts/sidekick.nvim"
        assertEquals(
            "app/server/bin/sidekick-bridge",
            workspaceRelativeLinkPath("file://$cwd/app/server/bin/sidekick-bridge", cwd),
        )
        assertEquals("", workspaceRelativeLinkPath("file://$cwd", cwd))
        assertNull(workspaceRelativeLinkPath("file:///etc/passwd", cwd))
        assertNull(workspaceRelativeLinkPath("file://$cwd-sibling/x", cwd))
        assertNull(workspaceRelativeLinkPath("file://$cwd/x", ""))
    }

    @Test
    fun `a file link inside the workspace opens the viewer and starts no system activity`() {
        val opened = mutableListOf<String>()
        val handler = MarkdownLinkHandler(
            workspaceCwd = "/home/r/Scripts/sidekick.nvim",
            onOpenWorkspaceFile = { opened += it },
        )
        handler.open(context, "file:///home/r/Scripts/sidekick.nvim/app/server/bin/sidekick-bridge")
        assertEquals(listOf("app/server/bin/sidekick-bridge"), opened)
        assertNull(nextStartedActivity())
    }

    @Test
    fun `an absolute file link outside the session root is passed through for the bridge to authorize`() {
        // The bridge reads it only when the path is inside a configured workspace;
        // anything else (e.g. /etc/passwd) is refused server-side, never exposed here.
        val opened = mutableListOf<String>()
        val handler = MarkdownLinkHandler(
            workspaceCwd = "/home/r/Scripts/sidekick.nvim",
            onOpenWorkspaceFile = { opened += it },
        )
        handler.open(context, "file:///etc/passwd")
        assertEquals(listOf("/etc/passwd"), opened)
        assertNull(nextStartedActivity())
    }

    @Test
    fun `a custom scheme link is dropped`() {
        val handler = MarkdownLinkHandler(workspaceCwd = "/repo")
        handler.open(context, "javascript:alert(1)")
        handler.open(context, "intent://scan/#Intent;scheme=zxing;end")
        handler.open(context, "data:text/html,<script>alert(1)</script>")
        assertNull(nextStartedActivity())
    }

    @Test
    fun `an http link is handed to another app with a new task flag`() {
        val handler = MarkdownLinkHandler(workspaceCwd = "/repo")
        handler.open(context, "https://example.com/docs")
        val intent = nextStartedActivity()
        assertEquals(Intent.ACTION_VIEW, intent?.action)
        assertEquals("https://example.com/docs", intent?.data?.toString())
        assertTrue(intent!!.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun `an internal media link jumps instead of opening an intent`() {
        val jumped = mutableListOf<String>()
        val handler = MarkdownLinkHandler(
            workspaceCwd = "/repo",
            onOpenMediaLink = { jumped += it },
        )
        handler.open(context, "sidekick-media://m-42")
        assertEquals(listOf("m-42"), jumped)
        assertNull(nextStartedActivity())
    }
}
