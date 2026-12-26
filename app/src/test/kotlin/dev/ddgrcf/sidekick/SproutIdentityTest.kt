package dev.ddgrcf.sidekick

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.service.NotificationVisuals
import dev.ddgrcf.sidekick.ui.AgentIdentities
import dev.ddgrcf.sidekick.ui.AgentIdentity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SproutIdentityTest {
    @Test fun growthSurvivesSessionKeyMigrationAndInvalidatesNotification() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val store = AgentIdentities(app, "garden")
        val slot = PixelStack.characters.indexOfFirst { it.id == "sprout" }
        val seed = Growth(123)
        val sprout = AgentIdentity("pi", slot, "Leaf", growth = seed)
        store.save("sid", sprout)
        val before = NotificationVisuals.sessionAvatarBitmap(app, "garden", "", "sid", "pi")
        val grown = sprout.copy(growth = seed.experience(Activity.BOND))
        store.save("conv", grown, aliasKey = "sid")
        assertNull(store.getOrNull("sid"))
        assertNull(AgentIdentities(app, "other").getOrNull("conv"))
        assertEquals(grown, AgentIdentities.lookup(app, "garden", "conv", "sid", "pi"))
        val after = NotificationVisuals.sessionAvatarBitmap(app, "garden", "conv", "sid", "pi")
        assertFalse(before.sameAs(after))
        assertSame(after, NotificationVisuals.sessionAvatarBitmap(app, "garden", "conv", "sid", "pi"))
        store.clear("conv")
        store.save("conv", sprout.copy(growth = null))
        assertEquals(0, store.getOrNull("conv")!!.growth!!.steps)
    }
}
