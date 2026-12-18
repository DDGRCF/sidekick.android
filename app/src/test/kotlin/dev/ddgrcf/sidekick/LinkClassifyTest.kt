package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.LinkKind
import dev.ddgrcf.sidekick.ui.classifyLink
import dev.ddgrcf.sidekick.ui.mediaLinkTargetsFor
import dev.ddgrcf.sidekick.ui.normalizeMediaKey
import dev.ddgrcf.sidekick.ui.pathBasename
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkClassifyTest {

    private val cwd = "/home/r/repo"

    @Test
    fun `normalizeMediaKey strips the file scheme and decodes escapes`() {
        assertEquals("/home/r/a b.png", normalizeMediaKey("file:///home/r/a%20b.png"))
        assertEquals("/home/r/repo/docs/a.png", normalizeMediaKey("file:///home/r/repo/docs/a.png/"))
        assertEquals("a.png", pathBasename("/home/r/repo/a.png"))
    }

    @Test
    fun `classifies web links`() {
        assertEquals(LinkKind.Web, classifyLink("https://example.com/x", cwd))
        assertEquals(LinkKind.Web, classifyLink("mailto:a@b.c", cwd))
    }

    @Test
    fun `classifies workspace files by relative path`() {
        assertEquals(
            LinkKind.WorkspaceFile("docs/a.pdf"),
            classifyLink("file:///home/r/repo/docs/a.pdf", cwd),
        )
    }

    @Test
    fun `classifies absolute files outside the workspace for bridge authorization`() {
        assertEquals(LinkKind.AbsoluteFile("/etc/passwd"), classifyLink("file:///etc/passwd", cwd))
        assertEquals(LinkKind.AbsoluteFile("/other/a.png"), classifyLink("file:///other/a.png", ""))
    }

    @Test
    fun `classifies windows paths as unresolvable`() {
        assertEquals(LinkKind.UnresolvableLocal, classifyLink("C:\\Users\\r\\a.png", cwd))
        assertEquals(LinkKind.UnresolvableLocal, classifyLink("\\\\server\\share\\a.png", cwd))
    }

    @Test
    fun `classifies internal media links`() {
        assertEquals(LinkKind.InternalMedia("m-1"), classifyLink("sidekick-media://m-1", cwd))
        assertEquals(LinkKind.Other, classifyLink("sidekick-media://", cwd))
    }

    @Test
    fun `classifies everything else as other`() {
        assertEquals(LinkKind.Other, classifyLink("javascript:alert(1)", cwd))
        assertEquals(LinkKind.Other, classifyLink("", cwd))
        assertEquals(LinkKind.WorkspaceFile("relative/path.png"), classifyLink("relative/path.png", cwd))
        assertEquals(LinkKind.UnresolvableLocal, classifyLink("%2e%2e/private", cwd))
        assertEquals(LinkKind.Web, classifyLink("//example.org/file", cwd))
    }

    private fun media(id: String, name: String, path: String = "") = UiPart.Media(
        mediaId = id,
        kind = "image",
        mimeType = "image/png",
        name = name,
        path = path,
    )

    @Test
    fun `media targets key full paths even when basenames collide`() {
        val targets = mediaLinkTargetsFor(
            listOf(
                media("m1", "a.png", path = "/home/x/out/a.png"),
                media("m2", "a.png", path = "/home/x/docs/a.png"),
            ),
        )
        assertEquals("m1", targets["/home/x/out/a.png"])
        assertEquals("m2", targets["/home/x/docs/a.png"])
        assertEquals(null, targets["a.png"])
    }

    @Test
    fun `media targets keep only uniquely named parts`() {
        val targets = mediaLinkTargetsFor(
            listOf(media("m1", "a.png"), media("m2", "b.png"), media("m3", "b.png"), media("m4", "")),
        )
        assertEquals(mapOf("a.png" to "m1"), targets)
        assertTrue(mediaLinkTargetsFor(emptyList()).isEmpty())
    }
}
