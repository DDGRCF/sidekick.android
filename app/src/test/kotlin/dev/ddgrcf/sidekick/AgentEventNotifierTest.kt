package dev.ddgrcf.sidekick.service

import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SessionActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentEventNotifierTest {
    @Test
    fun sessionUpdatedIdleClearsStuckRunningState() {
        val registry = LiveSessionActivityRegistry()
        registry.seedFromSessions(
            "b1",
            listOf(
                Session(
                    id = "agy:1",
                    tool = "agy",
                    live = true,
                    activity = SessionActivity.SESSION_ACTIVITY_WORKING,
                    status_text = "运行 bash",
                ),
            ),
        )
        assertEquals(
            SessionActivityState.WORKING,
            registry.liveActivities.value["b1:agy:1"]?.state,
        )

        val completed = registry.onSessionUpdated(
            "b1:agy:1",
            Session(
                id = "agy:1",
                tool = "agy",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_IDLE,
                status_text = "",
            ),
        )
        assertTrue(completed)
        val after = registry.liveActivities.value["b1:agy:1"]
        assertEquals(SessionActivityState.IDLE, after?.state)
        assertEquals("", after?.statusText)
    }

    @Test
    fun draftActiveAndInactiveTransitionsUpdateExternalActivityImmediately() {
        val registry = LiveSessionActivityRegistry()
        registry.seedFromSessions(
            "b1",
            listOf(
                Session(
                    id = "claude:1",
                    tool = "claude",
                    live = true,
                    activity = SessionActivity.SESSION_ACTIVITY_IDLE,
                ),
            ),
        )
        assertEquals(
            SessionActivityState.IDLE,
            registry.liveActivities.value["b1:claude:1"]?.state,
        )

        registry.onDraft("b1:claude:1", active = true, status = "正在运行 edit_file…")
        val working = registry.liveActivities.value["b1:claude:1"]
        assertEquals(SessionActivityState.WORKING, working?.state)
        assertEquals("正在运行 edit_file…", working?.statusText)

        registry.onDraft("b1:claude:1", active = false, status = "")
        val idle = registry.liveActivities.value["b1:claude:1"]
        assertEquals(SessionActivityState.IDLE, idle?.state)
        assertEquals("", idle?.statusText)

        assertFalse(
            registry.onSessionUpdated(
                "b1:claude:1",
                Session(id = "claude:1", live = true, activity = SessionActivity.SESSION_ACTIVITY_IDLE),
            ),
        )
    }
}
