package dev.ddgrcf.sidekick

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.service.NotificationVisuals
import dev.ddgrcf.sidekick.ui.AgentAvatarController
import dev.ddgrcf.sidekick.ui.AgentIdentities
import dev.ddgrcf.sidekick.ui.AgentIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AgentAvatarTest {
    @Test fun unsetStaysDefaultAndAppliesStrictlyPerConversation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(AgentIdentities.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()

        val storeA = AgentIdentities(context, "bridge-a")
        // 未设置时返回 null，保持原工具图标。
        assertNull(storeA.getOrNull("conv-1", "pi"))
        assertNull(storeA.getOrNull("conv-2", "pi"))

        // 只给 conv-1 设置，同工具的 conv-2 和其他工作站都不受影响。
        storeA.save("conv-1", AgentIdentity(tool = "pi", portrait = 7, name = "小狐狸", bio = "专属头像"))
        assertEquals(7, storeA.getOrNull("conv-1", "pi")?.portrait)
        assertEquals("小狐狸", storeA.getOrNull("conv-1", "pi")?.name)
        assertNull(storeA.getOrNull("conv-2", "pi"))
        assertNull(AgentIdentities(context, "bridge-b").getOrNull("conv-1", "pi"))

        // 通知栏：未设置的会话复用原工具图标，已设置的会话使用对应状态像素头像。
        val defaultPi = NotificationVisuals.agentAvatarBitmap(context, "pi")
        assertSame(
            defaultPi,
            NotificationVisuals.sessionAvatarBitmap(context, "bridge-a", "conv-2", "sid-2", "pi", mood = "done"),
        )
        val customDone = NotificationVisuals.sessionAvatarBitmap(context, "bridge-a", "conv-1", "sid-1", "pi", mood = "done")
        val customApproval = NotificationVisuals.sessionAvatarBitmap(context, "bridge-a", "conv-1", "sid-1", "pi", mood = "approval")
        assertNotSame(defaultPi, customDone)
        assertNotSame(customDone, customApproval)
        assertEquals(192, customDone.width)
        assertEquals(192, customDone.height)

        // 清除（恢复默认）后立即回到 null 和原工具图标。
        storeA.clear("conv-1")
        assertNull(storeA.getOrNull("conv-1", "pi"))
        assertSame(
            defaultPi,
            NotificationVisuals.sessionAvatarBitmap(context, "bridge-a", "conv-1", "sid-1", "pi", mood = "done"),
        )
    }

    @Test fun controllerTracksGazeTypingAndComboTap() {
        val controller = AgentAvatarController()
        controller.onType(delta = 5, text = "hello world", cursor = 11)
        val rightSample = controller.sample()
        assertTrue("cursor at end should look right", rightSample.lookX > 0f)
        assertTrue("typing raises energy", rightSample.typingEnergy > 0.5f)

        controller.onType(delta = -4, text = "hello", cursor = 5)
        assertTrue("big delete triggers surprise", controller.sample().surprised)

        controller.onType(delta = 1, text = "hi @", cursor = 4)
        assertTrue("typing @ triggers idea badge", controller.sample().triggerIdea)

        assertFalse(controller.tap())
        assertFalse(controller.tap())
        assertTrue("3rd quick tap triggers dizzy combo", controller.tap())
        val dizzySample = controller.sample()
        assertTrue(dizzySample.dizzy)
        assertTrue(dizzySample.enterProgress in 0f..1f)
    }
}
