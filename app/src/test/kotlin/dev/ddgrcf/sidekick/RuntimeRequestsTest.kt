package dev.ddgrcf.sidekick.vm.session

import dev.ddgrcf.sidekick.vm.RuntimeQuestionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestOptionUi
import dev.ddgrcf.sidekick.vm.toUi
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequest
import dev.ddgrcf.sidekick.vm.RuntimeRequestKindUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeRequestsTest {
    private val request = RuntimeRequestUi("question", RuntimeRequestKindUi.USER_INPUT)

    @Test fun deadlineSurvivesReplayAndRecoversUnsentText() = runTest {
        val state = RuntimeRequests(this) { 1000 + testScheduler.currentTime }
        val limited = request.copy(deadlineMs = 2000, questions = listOf(RuntimeQuestionUi("q")))
        state.receive(limited)
        limited.custom["q"] = "保留这段文字"
        testScheduler.advanceTimeBy(700)
        state.receive(limited.copy())
        testScheduler.advanceTimeBy(301)
        assertTrue(state.pending.value.isEmpty())
        assertEquals("保留这段文字", state.recoveredText.value)
        assertNull(state.begin(limited, true))
        state.reset()
        assertTrue(state.recoveredText.value.isEmpty())
    }

    @Test fun limitedAndOptionalQuestionsHaveIndependentSemantics() {
        val input = RuntimeRequest(detail = """{"sidekickDeadlineMs":9000,"isBlocking":false}""").toUi()
        assertEquals(9000L, input.deadlineMs)
        assertFalse(input.blocking)
        assertNull(RuntimeRequest(detail = """{"isBlocking":true}""").toUi().deadlineMs)
        assertFalse(RuntimeRequest(request_id = "codex-async-1").toUi().blocking)
    }

    @Test fun composerFillsOnlyTheLastFreeTextQuestion() {
        val choice = RuntimeQuestionUi("choice", options = listOf(RuntimeRequestOptionUi("a", "A")), allowCustomAnswer = false)
        val group = request.copy(questions = listOf(choice, RuntimeQuestionUi("note")))
        assertNull(group.withComposerText("text"))
        assertFalse(group.validAnswers(group.answers()))
        group.selections["choice"] = setOf("a")
        val answers = checkNotNull(group.withComposerText("text"))
        assertTrue(group.validAnswers(answers))
        assertEquals("text", answers.last().customText)
        assertEquals(listOf("a"), answers.first().selectedValues)
        assertNull(request.copy(questions = listOf(choice)).withComposerText("text"))
    }

    @Test fun reconnectRetiresCancelledQuestionsAndReattachesLiveDrafts() = runTest {
        val state = RuntimeRequests(this)
        val live = request.copy(questions = listOf(RuntimeQuestionUi("q")))
        val stale = live.copy(requestId = "cancelled")
        live.custom["q"] = "继续编辑"
        stale.custom["q"] = "已撤销"
        state.receive(live)
        state.receive(stale)
        state.startSnapshot()
        assertTrue(state.pending.value.isEmpty())
        state.receive(live.copy())
        assertEquals("继续编辑", state.pending.value.single().custom["q"])
        assertEquals("已撤销", state.recoveredText.value)
        state.consumeRecovery()
        assertTrue(state.recoveredText.value.isEmpty())
    }

    @Test fun acceptedBeforeTimeoutDoesNotRecoverTextOnLateAck() = runTest {
        val state = RuntimeRequests(this) { testScheduler.currentTime }
        val timed = request.copy(deadlineMs = 100, questions = listOf(RuntimeQuestionUi("q")))
        state.receive(timed)
        timed.custom["q"] = "已发送"
        val submission = checkNotNull(state.begin(timed, true))
        testScheduler.advanceTimeBy(101)
        assertTrue(state.finish(submission, true))
        assertTrue(state.recoveredText.value.isEmpty())
        state.reset()
    }

    @Test fun optionalQuestionDoesNotDisplaceBlockingRetry() = runTest {
        val state = RuntimeRequests(this)
        val optional = request.copy(requestId = "optional", blocking = false)
        state.receive(optional)
        state.receive(request)
        assertEquals(request, state.pending.value.first())
        val submission = checkNotNull(state.begin(optional, true))
        state.finish(submission, false)
        assertEquals(listOf(request, optional), state.pending.value)
    }

    @Test fun resolutionWinsOverLateTransportFailure() = runTest {
        val state = RuntimeRequests(this)
        state.receive(request)
        val submission = checkNotNull(state.begin(request, true))
        state.receive(request)
        assertNull(state.begin(request, true))
        assertEquals(setOf(request.requestId), state.answeredIds.value)
        state.resolve(request.requestId)
        assertFalse(state.finish(submission, false))
        assertTrue(state.answeredIds.value.isEmpty())
        assertTrue(state.pending.value.isEmpty())
    }

    @Test fun retryAndSessionSwitchDoNotShareSubmissions() = runTest {
        val state = RuntimeRequests(this)
        state.receive(request)
        val first = checkNotNull(state.begin(request, true))
        assertTrue(state.finish(first, false))
        assertEquals(listOf(request), state.pending.value)
        val retry = checkNotNull(state.begin(request, true))
        state.reset()
        state.receive(request)
        val next = checkNotNull(state.begin(request, true))
        assertFalse(state.finish(retry, false))
        assertTrue(state.finish(next, true))
        state.receive(request)
        assertTrue(state.pending.value.isEmpty())
        state.resolve(request.requestId)
    }
}
