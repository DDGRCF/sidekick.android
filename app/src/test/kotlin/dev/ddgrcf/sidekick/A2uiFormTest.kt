package dev.ddgrcf.sidekick.ui

import androidx.a2ui.model.protocol.A2uiClientEventMessage
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeQuestionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestKindUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestOptionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

internal fun surfaceExample(deadline: Long = System.currentTimeMillis() + 300_000): RuntimeRequestUi {
    val components = requireNotNull(A2uiFormTest::class.java.getResource("/a2ui.json")).readText()
        .let { Json.parseToJsonElement(it).jsonObject["components"] }
    val id = "0123456789abcdef0123456789abcdef"
    return RuntimeRequestUi(
        requestId = "docklet-ui-$id-1", kind = RuntimeRequestKindUi.USER_INPUT, toolName = "docklet.a2ui",
        title = "测试计划", deadlineMs = deadline, blocking = false,
        detail = """{"sidekickDeadlineMs":$deadline,"isBlocking":false,"a2ui":[
            {"version":"v0.9.1","createSurface":{"surfaceId":"$id","catalogId":"https://a2ui.org/specification/v0_9/catalogs/basic/catalog.json"}},
            {"version":"v0.9.1","updateComponents":{"surfaceId":"$id","components":$components}}]}""",
        questions = listOf(
            RuntimeQuestionUi("scope", question = "测试范围", multiSelect = true, allowCustomAnswer = false,
                options = listOf(RuntimeRequestOptionUi("chat", "会话"), RuntimeRequestOptionUi("files", "附件"))),
            RuntimeQuestionUi("branch", question = "目标分支"),
            RuntimeQuestionUi("_action", question = "测试计划", allowCustomAnswer = false,
                options = listOf(RuntimeRequestOptionUi("run", "提交计划"), RuntimeRequestOptionUi("save", "保存草稿"))),
        ),
    )
}

class A2uiFormTest {
    private val request = surfaceExample(500)
    private val form = requireNotNull(A2uiForm.parse(request))

    @Test fun agentDefinesOrderBindingsAndActions() {
        assertEquals(form.surface.surfaceId, form.layout.surfaceId)
        assertEquals(listOf("heading", "note", "scope", "separator", "branch", "run", "save"), form.ordered.map { it.id })
        assertNull(form.event("run", 100))
        request.selections["scope"] = linkedSetOf("chat", "files")
        request.custom["branch"] = "main"
        val event = requireNotNull(form.event("save", 100))
        assertEquals("draft", event.type)
        assertEquals(mapOf("scope" to listOf("chat", "files"), "branch" to "main"), event.context)
        assertNull(form.event("run", 500))
        assertNull(form.event("unknown", 100))
        val sent = mutableListOf<List<RuntimeAnswerInput>>()
        form.respond(event, 101) { answers, _ -> sent += answers }
        assertEquals(RuntimeAnswerInput("_action", listOf("save")), sent.single().last())
        val forged = A2uiClientEventMessage("plan", "other", "run", 100, event.context)
        form.respond(forged, 110) { _, _ -> error("wrong surface") }
        request.custom["branch"] = "changed"
        form.respond(event, 110) { _, _ -> error("stale answer") }
    }

    @Test fun ordinaryQuestionsAndUntrustedLayoutsCannotProduceActions() {
        assertNull(A2uiForm.parse(request.copy(toolName = "ask_user_question")))
        assertNull(A2uiForm.parse(request.copy(kind = RuntimeRequestKindUi.APPROVAL)))
        assertNull(A2uiForm.parse(request.copy(requestId = "docklet-ui-other-1")))
        assertNull(A2uiForm.parse(request.copy(questions = request.questions.reversed())))
        for ((from, to) in listOf(
            "Divider" to "WebView", "/scope" to "/branch", "v0.9.1" to "v1",
            "runLabel" to "saveLabel", "chat" to "altered", "event" to "functionCall",
        )) {
            assertNull(from, A2uiForm.parse(request.copy(detail = request.detail.replace(from, to))))
        }
        assertNull(A2uiForm.parse(request.copy(detail = "{}")))
    }
}
