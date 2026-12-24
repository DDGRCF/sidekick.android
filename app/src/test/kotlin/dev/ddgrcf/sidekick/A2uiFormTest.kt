package dev.ddgrcf.sidekick.ui

import androidx.a2ui.model.protocol.A2uiClientEventMessage
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeQuestionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestKindUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestOptionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A2uiFormTest {
    private val labels = A2uiForm.Labels("Submit", "Cancel", "Answer", "Other")
    private val choice = RuntimeQuestionUi(
        "q/~0", question = "Channel", allowCustomAnswer = false,
        options = listOf(RuntimeRequestOptionUi("local/1", "本地"), RuntimeRequestOptionUi("test", "测试")),
    )
    private val request = RuntimeRequestUi(
        "same-id", RuntimeRequestKindUi.USER_INPUT, deadlineMs = 500,
        questions = listOf(
            choice,
            choice.copy(id = "multi", multiSelect = true, allowCustomAnswer = true),
            RuntimeQuestionUi("note", question = "Note"),
        ),
    )
    private val form = requireNotNull(A2uiForm.create(request, labels))

    @Test fun selectionAndFreeTextUseOriginalIdsAndOnlyDeclaredBindings() {
        assertFalse(form.surface.shouldSendDataModel)
        assertEquals(form.surface.surfaceId, form.layout.surfaceId)
        assertEquals("Submit", form.submitLabel)
        assertEquals("Cancel", form.cancelLabel)
        assertEquals("Channel", form.fields[0].prompt)
        assertEquals(choice.options, form.fields[0].options)
        assertFalse(form.fields[0].multiple)
        assertNull(form.fields[0].inputLabel)
        assertTrue(form.fields[1].multiple)
        assertEquals("Other", form.fields[1].inputLabel)
        assertEquals("Answer", form.fields[2].inputLabel)
        request.selections["q/~0"] = setOf("local/1")
        request.selections["multi"] = linkedSetOf("test", "local/1")
        request.custom["multi"] = "另一个选项"
        request.custom["note"] = "hello"
        request.custom["q/~0"] = "not a custom field"
        val event = requireNotNull(form.event(false, 100))
        assertEquals(setOf("choice0", "choice1", "text1", "text2"), event.context.keys)
        val results = mutableListOf<List<RuntimeAnswerInput>>()
        form.respond(event, 110) { answers, cancelled ->
            assertFalse(cancelled)
            results += answers
        }
        assertEquals(listOf(
            RuntimeAnswerInput("q/~0", listOf("local/1")),
            RuntimeAnswerInput("multi", listOf("test", "local/1"), "另一个选项"),
            RuntimeAnswerInput("note", customText = "hello"),
        ), results.single())
    }

    @Test fun anotherSurfaceExpiredAndInvalidEventsCannotRespond() {
        val next = requireNotNull(A2uiForm.create(request.copy(), labels))
        assertNotEquals(form.surface.surfaceId, next.surface.surfaceId)
        val cancel = requireNotNull(form.event(true, 200))
        next.respond(cancel, 200) { _, _ -> error("stale surface") }
        form.respond(cancel, 500) { _, _ -> error("expired") }
        form.respond(requireNotNull(form.event(false, 200)), 200) { _, _ -> error("incomplete") }
        val single = requireNotNull(A2uiForm.create(
            request.copy(questions = listOf(choice), dismissible = false), labels,
        ))
        assertNull(single.event(true, 200))
        for (value in listOf(listOf("本地"), listOf("test", "local/1"), listOf(1), "test")) {
            val bad = A2uiClientEventMessage(
                "submit_answers", single.surface.surfaceId, "submit", 100, mapOf("choice0" to value),
            )
            single.respond(bad, 120) { _, _ -> error("invalid option") }
        }
        var cancelled = false
        form.respond(cancel, 200) { answers, isCancelled ->
            assertTrue(answers.isEmpty())
            cancelled = isCancelled
        }
        assertTrue(cancelled)
    }

    @Test fun approvalsAndUnrepresentableRequestsNeverBecomeForms() {
        assertNull(A2uiForm.create(request.copy(kind = RuntimeRequestKindUi.APPROVAL), labels))
        assertNull(A2uiForm.create(request.copy(questions = emptyList()), labels))
        assertNull(A2uiForm.create(request.copy(questions = listOf(choice, choice)), labels))
        assertNull(A2uiForm.create(request.copy(questions = List(65) { choice.copy(id = it.toString()) }), labels))
        val repeated = choice.copy(options = choice.options + choice.options)
        assertNull(A2uiForm.create(request.copy(questions = listOf(repeated)), labels))
    }
}
