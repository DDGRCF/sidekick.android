package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.service.NotificationVisuals
import dev.ddgrcf.sidekick.ui.ToolVisuals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotificationVisualsTest {
    @Test fun notificationUsesThePixelPiMarkAndSharesAliases() {
        val context = RuntimeEnvironment.getApplication()
        fun avatar(tool: String) = NotificationVisuals.agentAvatarBitmap(context, tool)
        assertEquals(R.drawable.ic_agent_pi, ToolVisuals.brandResource("Pi"))
        val pi = avatar(" Pi ")
        assertSame(pi, avatar("pi"))
        // 左上实心竖笔、中央镂空和右下独立方块。
        assertNotEquals(pi.getPixel(34, 52), pi.getPixel(54, 52))
        assertEquals(pi.getPixel(34, 52), pi.getPixel(94, 84))
        assertSame(avatar("claude"), avatar("claude-code"))
        assertSame(avatar("antigravity"), avatar("agy"))
        assertEquals("Pi", NotificationVisuals.agentPerson(context, "pi").name)
    }
}
