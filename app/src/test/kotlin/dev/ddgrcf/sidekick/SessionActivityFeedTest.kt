package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.SessionActivityFeed
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionWorkDetail
import dev.ddgrcf.sidekick.data.SessionWorkPhase
import dev.ddgrcf.sidekick.proto.v1.Conversation
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequest
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequestKind
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SessionActivity
import dev.ddgrcf.sidekick.service.LiveSessionActivityRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class SessionActivityFeedTest {
    private val registry = LiveSessionActivityRegistry()
    private val feed = SessionActivityFeed(registry.liveActivities)
    private val work = Session(id = "s", tool = "pi", instance_id = "one", conversation = Conversation(id = "c"),
        live = true, activity = SessionActivity.SESSION_ACTIVITY_WORKING, status_text = "执行")
    private val chat = feed.observe("b", "s", "pi", "c")
    private val reading = SessionWorkDetail("pi", "c", SessionWorkPhase.THINKING)
    private val question = RuntimeRequest(request_id = "q", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_USER_INPUT, title = "确认")

    @Test fun pendingOptionalQuestionDoesNotReopenAnEndedDraftOrHideAnError() = runTest {
        val optional = question.copy(request_id = "codex-async-1")
        registry.onDraft("b:s", true, "执行")
        registry.onRuntimeRequest("b:s", optional)
        registry.onDraft("b:s", false, "")
        val current = requireNotNull(chat.first())
        assertEquals(SessionActivityState.INPUT, current.state)
        assertFalse(current.blocking)
        assertFalse(current.running)
        registry.onRuntimeRequest("b:s", optional.copy(resolved = true))
        assertEquals(SessionActivityState.IDLE, chat.first()?.state)
        registry.onRuntimeRequest("b:s", optional)
        registry.onSessionUpdated("b:s", work.copy(activity = SessionActivity.SESSION_ACTIVITY_ERROR))
        assertEquals(SessionActivityState.ERROR, chat.first()?.state)
    }

    @Test fun listAndChatReadOnePhaseAndReturnToNotificationStateOnDetach() = runTest {
        registry.seedFromSessions("b", listOf(work))
        val signals = MutableStateFlow<SessionWorkDetail?>(reading)
        val first = launch { feed.publish("b", "s", signals) }
        for (phase in SessionWorkPhase.entries) {
            signals.value = reading.copy(phase = phase)
            runCurrent()
            val current = chat.first()
            assertEquals(phase, current?.phase)
            assertEquals(current, feed.snapshots.first()["b:s"])
            assertEquals(current, feed.observe("b", "_resume_c", "pi", "c").first())
        }
        val second = launch { feed.publish("b", "s", MutableStateFlow(reading)) }
        runCurrent()
        first.cancelAndJoin()
        assertEquals(reading.phase, chat.first()?.phase)
        second.cancelAndJoin()
        assertNull(chat.first()?.phase)
        assertEquals(SessionActivityState.WORKING, chat.first()?.state)
    }

    @Test fun optionalQuestionsPreserveWorkButBlockingRequestsAndErrorsPreemptIt() = runTest {
        registry.seedFromSessions("b", listOf(work))
        val job = launch { feed.publish("b", "s", MutableStateFlow(reading)) }
        runCurrent()
        val async = question.copy(request_id = "other", detail = """{"isBlocking":false}""")
        registry.onRuntimeRequest("b:s", async)
        val current = requireNotNull(chat.first())
        assertEquals(SessionActivityState.INPUT, current.state)
        assertFalse(current.blocking)
        assertTrue(current.running)
        assertEquals(reading.phase, current.phase)
        registry.onRuntimeRequest("b:s", question)
        registry.onRuntimeRequest("b:s", question.copy(request_id = "codex-async-1"))
        assertTrue(requireNotNull(chat.first()).blocking)
        assertNull(chat.first()?.phase)
        val approval = question.copy(request_id = "r", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL)
        registry.onRuntimeRequest("b:s", approval)
        assertEquals(SessionActivityState.APPROVAL, chat.first()?.state)
        registry.onRuntimeRequest("b:s", approval.copy(resolved = true))
        registry.onRuntimeRequest("b:s", question.copy(resolved = true))
        assertEquals(reading.phase, chat.first()?.phase)
        registry.onRuntimeRequest("b:s", async.copy(resolved = true))
        registry.onRuntimeRequest("b:s", question.copy(request_id = "codex-async-1", resolved = true))
        registry.onSessionUpdated("b:s", work.copy(activity = SessionActivity.SESSION_ACTIVITY_ERROR))
        assertEquals(SessionActivityState.ERROR, chat.first()?.state)
        assertNull(chat.first()?.phase)
        registry.onClosed("b:s")
        assertNull(chat.first())
        job.cancelAndJoin()
    }

    @Test fun promotionKeepsPendingRequestsButSidReuseDoesNotCarryThemToAnotherPartner() = runTest {
        registry.seedFromSessions("b", listOf(work.copy(conversation = null)))
        registry.onRuntimeRequest("b:s", question)
        registry.registerApprovalNotif("b:s", "q", 17)
        registry.onSessionUpdated("b:s", work)
        assertEquals(SessionActivityState.INPUT, chat.first()?.state)
        assertNull(feed.observe("other", "s", "pi", "c").first())
        assertNull(feed.observe("b", "s", "codex", "c").first())
        assertNull(feed.observe("b", "s", "pi", "unrelated").first())
        val job = launch { feed.publish("b", "s", MutableStateFlow(reading)) }
        runCurrent()
        val next = work.copy(conversation = Conversation(id = "next"))
        assertEquals(listOf(17), registry.onSessionUpdatedRich("b:s", next).replacedNotificationIds)
        assertNull(chat.first())
        val other = feed.observe("b", "s", "pi", "next")
        assertNull(other.first()?.phase)
        assertEquals(SessionActivityState.WORKING, other.first()?.state)
        registry.onRuntimeRequest("b:s", question)
        registry.seedFromSessions("b", listOf(next.copy(instance_id = "two")))
        assertEquals(SessionActivityState.WORKING, other.first()?.state)
        job.cancelAndJoin()
    }
}
