package dev.ddgrcf.sidekick.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class PasteSuggestionTest {
    private val now = 200_000L

    @Test fun recentCopyRequiresSupportedNonSensitiveMetadata() {
        assertNull(clipCandidate(now, true, false, true))
        assertNull(clipCandidate(now, true, true, false))
        assertNull(clipCandidate(now, false, false, false))
        assertNull(clipCandidate(0, false, false, true))
        assertEquals(PasteKind.IMAGE, clipCandidate(now, false, true, true)?.kind)
        assertEquals(PasteKind.TEXT, clipCandidate(now, false, false, true)?.kind)
    }

    @Test fun showOnlyMostRecentIntentAndNeverResurfaceOlderItems() {
        val copied = PasteCandidate(PasteKind.TEXT, now - 3_000L)
        val shot = PasteCandidate(PasteKind.SCREENSHOT, now - 1_000L, 1)
        assertEquals(shot, recentPaste(now, 0, copied, shot))
        assertEquals(shot, recentPaste(now, copied.time, shot, copied))
        assertNull(recentPaste(now, shot.time, copied, shot))
        assertNull(recentPaste(now + 89_000L, 0, shot))
        assertNull(recentPaste(now - 10_000L, 0, shot))
    }

    @Test fun recognizeScreenshotsByNameOrAlbumOnly() {
        assertTrue(screenshotName("Screenshot_2026.png", "Pictures"))
        assertTrue(screenshotName("截屏2026.png", "Camera"))
        assertTrue(screenshotName("image.png", "Screenshots"))
        assertTrue(screenshotName("Screen_Shot_01.png", "Camera"))
        assertTrue(screenshotName("IMG.png", "Screen captures"))
        assertTrue(screenshotName("螢幕快照 01.png", "Camera"))
        assertFalse(screenshotName("IMG.png", "Camera"))
    }

    @Test fun pasteReplacesSelectionAndKeepsRestOfDraft() {
        val draft = TextFieldValue("检查这个问题", TextRange(4, 2))
        val result = draft.insertPaste("恢复")
        assertEquals("检查恢复问题", result.text)
        assertEquals(TextRange(4), result.selection)
        assertEquals("检查恢复会话问题", result.insertPaste("会话").text)
    }
}
