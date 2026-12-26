package dev.ddgrcf.sidekick

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.service.NotificationVisuals
import dev.ddgrcf.sidekick.ui.AgentIdentities
import dev.ddgrcf.sidekick.ui.AvatarSession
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
        val session = AvatarSession("pi", "conv", "sid")
        store.save(session.pending, sprout)
        val before = NotificationVisuals.sessionAvatarBitmap(app, "garden", "", "sid", "pi")
        val grown = sprout.copy(growth = seed.experience(Activity.BOND))
        store.promote(session)
        store.save(session.key, grown)
        assertNull(store.getOrNull(session.pending))
        assertNull(AgentIdentities(app, "other").getOrNull(session.key))
        assertEquals(grown, AgentIdentities.lookup(app, "garden", "conv", "sid", "pi"))
        val after = NotificationVisuals.sessionAvatarBitmap(app, "garden", "conv", "sid", "pi")
        assertFalse(before.sameAs(after))
        assertSame(after, NotificationVisuals.sessionAvatarBitmap(app, "garden", "conv", "sid", "pi"))
        store.clear(session.key)
        store.save(session.key, sprout.copy(growth = null))
        assertEquals(0, store.getOrNull(session.key)!!.growth!!.steps)
    }
}
