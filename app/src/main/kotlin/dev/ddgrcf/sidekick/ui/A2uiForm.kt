package dev.ddgrcf.sidekick.ui

import androidx.a2ui.model.protocol.A2uiClientEventMessage
import androidx.a2ui.model.protocol.A2uiComponentPayload
import androidx.a2ui.model.protocol.A2uiCreateSurfaceMessage
import androidx.a2ui.model.protocol.A2uiUpdateComponentsMessage
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeRequestKindUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestOptionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import java.util.UUID

/**
 * Local A2UI Basic Catalog subset. Only a live USER_INPUT can create a surface.
 * Component IDs and paths are positional. Agent-supplied IDs are opaque answer values,
 * never component references, paths, actions or executable content.
 */
internal class A2uiForm private constructor(
    val surface: A2uiCreateSurfaceMessage,
    val layout: A2uiUpdateComponentsMessage,
    val request: RuntimeRequestUi,
) {
    private val components = layout.components.associateBy { it.id }
    private fun children(parent: String): List<A2uiComponentPayload> =
        (components.getValue(parent).properties.getValue("children") as List<*>)
            .map { components.getValue(it as String) }

    data class Labels(val submit: String, val cancel: String, val answer: String, val other: String)

    private val root = children("root")
    private val groups = root.filter { it.type == "Column" }.map { children(it.id) }
    private val buttons = root.filter { it.type == "Button" }

    class Field(
        val prompt: String,
        val options: List<RuntimeRequestOptionUi>,
        val multiple: Boolean,
        val inputLabel: String?,
    )

    // Decode only our own template. Keep casts and catalog keys out of composition.
    val fields = groups.mapIndexed { index, nodes ->
        val source = request.questions[index]
        val picker = nodes.firstOrNull { it.type == "ChoicePicker" }?.properties
        val input = nodes.firstOrNull { it.type == "TextField" }
        val options = (picker?.get("options") as? List<*>).orEmpty().mapIndexed { i, item ->
            val option = item as Map<*, *>
            // Descriptions and long-press previews belong to the host.
            source.options[i].copy(id = option["value"] as String, label = option["label"] as String)
        }
        Field(
            prompt = nodes.first { it.type == "Text" }.properties.getValue("text") as String,
            options = options,
            multiple = picker?.get("variant") == "multipleSelection",
            inputLabel = input?.properties?.get("label") as? String,
        )
    }

    private fun label(id: String): String? {
        val child = components[id]?.properties?.get("child") as? String ?: return null
        return components[child]?.properties?.get("text") as? String
    }

    val submitLabel = requireNotNull(label("submit"))
    val cancelLabel = label("cancel")

    private val paths = buildMap {
        groups.forEachIndexed { index, field ->
            for (component in field) {
                val binding = component.properties["value"] as? Map<*, *> ?: continue
                put(binding["path"] as String, index to component.type)
            }
        }
    }

    // The request owns the live data model, including replay and failed-submission drafts.
    // Only take a snapshot on explicit submission, never on every keystroke.
    fun event(cancel: Boolean, now: Long): A2uiClientEventMessage? {
        val button = buttons.firstOrNull { it.id == (if (cancel) "cancel" else "submit") } ?: return null
        val action = button.properties["action"] as Map<*, *>
        val event = action["event"] as Map<*, *>
        val context = buildMap<String, Any> {
            for ((key, binding) in event["context"] as Map<*, *>) {
                val path = (binding as Map<*, *>)["path"] as String
                val (index, type) = paths.getValue(path)
                val id = request.questions[index].id
                put(key as String, when (type) {
                    "ChoicePicker" -> request.selections[id].orEmpty().toList()
                    "TextField" -> request.custom[id].orEmpty()
                    else -> return null
                })
            }
        }
        return A2uiClientEventMessage(event["name"] as String, surface.surfaceId, button.id, now, context)
    }

    fun respond(
        event: A2uiClientEventMessage,
        now: Long,
        onSubmit: (List<RuntimeAnswerInput>, Boolean) -> Unit,
    ) {
        if (event.surfaceId != surface.surfaceId || request.deadlineMs?.let { it <= now } == true) return
        if (event.componentId == "cancel" && event.type == "cancel_answers" && request.dismissible) {
            onSubmit(emptyList(), true)
            return
        }
        if (event.componentId != "submit" || event.type != "submit_answers" ||
            event.context.size != paths.size
        ) return
        val answers = request.questions.mapIndexed { i, question ->
            val values = if (question.options.isEmpty()) emptyList<Any>()
                else event.context["choice$i"] as? List<*> ?: return
            val text = if (question.allowCustomAnswer || question.options.isEmpty())
                event.context["text$i"] as? String ?: return
            else ""
            RuntimeAnswerInput(question.id, values.map { it as? String ?: return }, text)
        }
        if (request.validAnswers(answers)) onSubmit(answers, false)
    }

    companion object {
        // The official v0.9.1 Basic Catalog keeps the v0_9 catalog ID.
        private const val CATALOG = "https://a2ui.org/specification/v0_9/catalogs/basic/catalog.json"

        fun create(request: RuntimeRequestUi, labels: Labels): A2uiForm? {
            if (request.kind != RuntimeRequestKindUi.USER_INPUT || request.requestId.isBlank() ||
                request.questions.size !in 1..64
            ) return null
            val ids = request.questions.map { it.id }
            if (ids.any { it.isBlank() } || ids.distinct().size != ids.size) return null
            if (request.questions.sumOf { it.options.size } > 256) return null
            val surface = A2uiCreateSurfaceMessage(UUID.randomUUID().toString(), CATALOG)
            val nodes = mutableListOf<A2uiComponentPayload>()
            fun node(id: String, type: String, vararg properties: Pair<String, Any>): String {
                nodes += A2uiComponentPayload(id, type, mapOf(*properties))
                return id
            }
            val root = mutableListOf<String>()
            val bindings = mutableMapOf<String, Map<String, String>>()
            fun bind(key: String) = mapOf("path" to "/$key").also { bindings[key] = it }
            for ((i, question) in request.questions.withIndex()) {
                val options = question.options
                if (options.size > 128 || options.any { it.id.isBlank() } ||
                    options.distinctBy { it.id }.size != options.size
                ) return null
                val children = mutableListOf(node("prompt$i", "Text", "text" to question.question))
                if (options.isNotEmpty()) {
                    children += node(
                        "picker$i", "ChoicePicker",
                        "options" to options.map { mapOf("label" to it.label, "value" to it.id) },
                        "variant" to if (question.multiSelect) "multipleSelection" else "mutuallyExclusive",
                        "value" to bind("choice$i"),
                    )
                }
                if (options.isEmpty() || question.allowCustomAnswer) {
                    val label = if (options.isEmpty()) labels.answer else labels.other
                    children += node("input$i", "TextField", "label" to label, "value" to bind("text$i"))
                }
                root += node("question$i", "Column", "children" to children)
            }
            fun button(id: String, title: String, context: Map<String, Any>) {
                val label = node("${id}Label", "Text", "text" to title)
                val event = mapOf("name" to "${id}_answers", "context" to context)
                root += node(id, "Button", "child" to label, "action" to mapOf("event" to event))
            }
            if (request.dismissible) button("cancel", labels.cancel, emptyMap())
            button("submit", labels.submit, bindings)
            node("root", "Column", "children" to root)
            return A2uiForm(surface, A2uiUpdateComponentsMessage(surface.surfaceId, nodes), request)
        }
    }
}
