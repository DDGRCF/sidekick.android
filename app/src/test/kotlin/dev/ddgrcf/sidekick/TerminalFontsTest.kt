package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.TerminalFonts
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalFontsTest {
    private fun fontBytes(magic: String, pad: Int = 64): ByteArray {
        val head = magic.toByteArray(Charsets.ISO_8859_1)
        return head + ByteArray(pad)
    }

    @Test
    fun acceptsTrueTypeOttoAndCollectionMagic() {
        assertTrue(TerminalFonts.looksLikeFont(fontBytes("\u0000\u0001\u0000\u0000")))
        assertTrue(TerminalFonts.looksLikeFont(fontBytes("true")))
        assertTrue(TerminalFonts.looksLikeFont(fontBytes("OTTO")))
        assertTrue(TerminalFonts.looksLikeFont(fontBytes("ttcf")))
    }

    @Test
    fun rejectsHtmlJsonAndShortPayloads() {
        assertFalse("an HTML error page saved as .ttf must be rejected", TerminalFonts.looksLikeFont(fontBytes("<!DO")))
        assertFalse(TerminalFonts.looksLikeFont(fontBytes("{\"er")))
        assertFalse(TerminalFonts.looksLikeFont(ByteArray(4)))
        assertFalse(TerminalFonts.looksLikeFont(ByteArray(0)))
    }
}
