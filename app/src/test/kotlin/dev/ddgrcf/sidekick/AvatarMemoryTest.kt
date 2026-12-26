package dev.ddgrcf.sidekick

import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.motion.Scene
import dev.ddgrcf.sidekick.motion.behavior.*
import dev.ddgrcf.sidekick.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AvatarMemoryTest {
    @Test fun draftIsIsolatedAndBondsSurviveRenameMigrationAndRestart() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val store = AgentIdentities(app, "one")
        val avatar = AgentIdentity("pi", 5, "Leaf")
        val guest = "peer/|:人"
        val session = AvatarSession("pi", "conv", "sid")
        val pending = session.pending
        val stable = session.key
        store.save(pending, avatar)
        store.save(guest, avatar)
        val draft = store.friendships.visit(pending, "")
        draft.complete(pending, guest, Scene.CHAT)
        assertEquals(Bond(), store.friendships.visit(pending, "").bond(pending, guest))
        store.save(pending, avatar, visit = draft)
        store.promote(session)
        val second = store.friendships.visit(stable, "")
        assertEquals(Bond(1), second.bond(guest, stable))
        second.complete(guest, stable, Scene.SPAR)
        store.save(stable, avatar.copy(name = "New"), second)
        val fresh = AgentIdentities(app, "one")
        assertEquals(Bond(1, 1), fresh.friendships.visit(guest, "").bond(guest, stable))
        assertEquals(Bond(), fresh.friendships.visit(guest, "").bond(guest, pending))
        assertEquals(Bond(), AgentIdentities(app, "two").friendships.visit(guest, "").bond(guest, stable))
        fresh.clear(guest)
        assertEquals(Bond(), store.friendships.visit(stable, "").bond(stable, guest))
    }

    @Test fun resultsOnlyAffectMemoryOnceAndFatigueDoesNotOverrideUrgentStates() {
        val director = AvatarDirector()
        val work = AvatarWork()
        val fail = listOf(UiPart.ToolCall("id", "build", "{}", ""), UiPart.ToolResult("id", "", true, false))
        work.accept(1, emptyList(), director)
        repeat(4) { work.accept(2, fail, director) }
        val now = SystemClock.uptimeMillis()
        assertEquals(1, director.mind.recent(Experience.FAIL, now))
        assertEquals(Feeling.WORRIED, director.mind.feeling(now))
        director.mind.work(true, now)
        assertEquals(Feeling.TIRED, director.mind.feeling(now + 120_000))
        assertEquals("approval", director.resolveAndStep("approval", now + 120_000))
        director.onInterrupted(now + 121_000)
        assertEquals(Feeling.CALM, director.mind.feeling(now + 450_000))
    }
}
