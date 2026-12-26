package dev.ddgrcf.sidekick

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.motion.Cue
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AvatarWorkTest {
    private fun call(id: String, name: String) = UiPart.ToolCall(id, name, "{}", "")
    private fun result(id: String, failed: Boolean) = UiPart.ToolResult(id, "", failed, false)

    @Test fun replayIsSilentAndReadDoesNotResolveBuildFailure() {
        val work = AvatarWork()
        val director = AvatarDirector()
        work.accept(5, listOf(call("a", "test"), result("a", true)), director)
        assertFalse(director.hasRunningSequence())
        val failure = listOf(call("b", "build"), result("b", true))
        work.accept(6, failure, director)
        assertEquals(Cue.SETBACK, work.cue)
        work.accept(6, failure + call("c", "read_file") + result("c", false), director)
        assertEquals("surprised", director.activeAction)
        assertEquals(Activity.STUDY, work.habit)
        work.accept(7, listOf(call("d", "run_tests")), director)
        work.accept(8, listOf(result("d", false)), director)
        assertEquals("jump", director.activeAction)
        assertEquals(Cue.SUCCESS, work.cue)
        work.accept(9, failure, director)
        assertEquals("jump", director.activeAction)
        director.onDoubleTap(1000L)
        assertEquals("approval", director.resolveAndStep("approval", 1100L))
    }

    @Test fun neighborsStayLocalAndTrainingOnlyChangesTheChosenSession() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val store = AgentIdentities(app, "room-A")
        val guest = AgentIdentity("pi", 5, "Leaf")
        store.save("self", guest)
        store.save("guest:1", guest)
        AgentIdentities(app, "room-B").save("other", guest)
        assertEquals(listOf("guest:1"), store.neighbors("self").map { it.first })
        val seed = store.getOrNull("self")!!.motionGrowth!!.seed
        assertNotEquals(seed, store.getOrNull("guest:1")!!.motionGrowth!!.seed)
        store.learn("self", "pi", Activity.TRAIN)
        assertEquals(seed, store.getOrNull("self")!!.growth!!.seed)
        assertEquals(Activity.TRAIN, store.getOrNull("self")?.growth?.preference)
        assertNull(store.getOrNull("guest:1")?.growth)
        store.learn("unset", "pi", Activity.TRAIN)
        assertNull(store.getOrNull("unset"))
    }

    @Test fun elapsedDaysSurvivePromotionRestartAndChangingPortraitButNotReset() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        var day = 21000L
        val store = AgentIdentities(app, "growing") { day }
        val session = AvatarSession("pi", "final", "draft")
        val first = AgentIdentity("pi", 1, "龙")
        store.save(session.pending, first)
        day += 13
        store.promote(session)
        store.learn(session.key, "pi", Activity.STUDY)
        val other = AgentIdentities(app, "growing") { day }
        val current = checkNotNull(other.getOrNull(session.key, "pi"))
        assertEquals(13, current.growth?.ageDays)
        assertEquals(1, current.growth?.tasks)
        other.save(session.key, current.copy(portrait = 9))
        day += 10
        val aged = checkNotNull(store.getOrNull(session.key, "pi")?.motionGrowth)
        assertEquals(23, aged.ageDays)
        assertEquals(1, aged.tasks)
        assertEquals(1, aged.studies)
        other.clear(session.key)
        other.save(session.key, first)
        assertEquals(0, store.getOrNull(session.key)?.motionGrowth?.ageDays)
    }

    @Test fun legacyIdentityWithoutBirthdayBeginsOnUpgradeDay() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val prefs = app.getSharedPreferences(AgentIdentities.PREFS_NAME, Context.MODE_PRIVATE)
        val key = "3:old:conv:3:one"
        prefs.edit().remove("evolution-start-day").putInt("$key/avatar", 9)
            .putString("$key/growth", "1:123:13:250:301:11").apply()
        val upgraded = AgentIdentities(app, "old") { 20100L }
        assertEquals(0, upgraded.getOrNull("one")?.growth?.ageDays)
        val after = AgentIdentities(app, "old") { 20120L }
        after.learn("one", "pi", Activity.BOND)
        val growth = checkNotNull(after.getOrNull("one")?.growth)
        assertEquals(20, growth.ageDays)
        assertEquals(123, growth.seed)
        assertEquals(14, growth.steps)
        assertEquals(1, growth.tasks)
    }

    @Test fun longTasksKeepWorkRelatedMovements() {
        val director = AvatarDirector()
        repeat(600) { i ->
            val action = director.resolveAndStep("working", 30000L + i * 100L)
            assertTrue(action in setOf("working", "read", "nod", "stretch"))
        }
    }
}
