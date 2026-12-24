package dev.ddgrcf.sidekick.ui

import androidx.a2ui.model.protocol.A2uiClientEventMessage
import androidx.a2ui.model.protocol.A2uiComponentPayload
import androidx.a2ui.model.protocol.A2uiCreateSurfaceMessage
import androidx.a2ui.model.protocol.A2uiUpdateComponentsMessage
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeRequestOptionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** Only the dedicated runtime channel can supply a surface. Never interpret transcript text. */
internal class A2uiForm private constructor(
    val surface: A2uiCreateSurfaceMessage,
    val layout: A2uiUpdateComponentsMessage,
    val request: RuntimeRequestUi,
    val ordered: List<A2uiComponentPayload>,
    val actions: Map<String, String>,
) {
    fun answers(button: String): List<RuntimeAnswerInput> = request.answers().map {
        if (it.questionId == ACTION) it.copy(selectedValues = listOf(button)) else it
    }

    fun event(button: String, now: Long): A2uiClientEventMessage? {
        val action = actions[button] ?: return null
        val answers = answers(button)
        if (!request.validAnswers(answers) || now >= (request.deadlineMs ?: return null)) return null
        val values = answers.filterNot { it.questionId == ACTION }.associate {
            it.questionId to (if (it.selectedValues.isEmpty()) it.customText else it.selectedValues)
        }
        return A2uiClientEventMessage(action, surface.surfaceId, button, now, values)
    }

    fun respond(event: A2uiClientEventMessage, now: Long, submit: (List<RuntimeAnswerInput>, Boolean) -> Unit) {
        val current = event(event.componentId, now) ?: return
        if (current.surfaceId == event.surfaceId && current.type == event.type && current.context == event.context) {
            submit(answers(event.componentId), false)
        }
    }

    companion object {
        const val ACTION = "_action"
        private const val CATALOG = "https://a2ui.org/specification/v0_9/catalogs/basic/catalog.json"
        private val identifier = Regex("[A-Za-z][A-Za-z0-9_]{0,47}")

        fun parse(request: RuntimeRequestUi): A2uiForm? {
            if (!request.isAgentSurface || request.detail.length > 40_960 || request.deadlineMs == null) return null
            return try {
                decode(request)
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun string(value: JsonElement?) = requireNotNull((value as? JsonPrimitive)
            ?.takeIf { it.isString && it.content.isNotBlank() }?.content)

        private fun JsonObject.only(vararg keys: String) {
            require(this.keys.all { it in keys })
        }

        private fun property(value: JsonElement, depth: Int = 0): Any {
            require(depth <= 5)
            return when (value) {
                is JsonObject -> value.mapValues { property(it.value, depth + 1) }
                is JsonArray -> value.map { property(it, depth + 1) }
                else -> string(value)
            }
        }

        private fun decode(request: RuntimeRequestUi): A2uiForm {
            val messages = requireNotNull(Json.parseToJsonElement(request.detail).jsonObject["a2ui"]).jsonArray
            require(messages.size == 2 && messages.all { string(it.jsonObject["version"]) == "v0.9.1" })
            val create = requireNotNull(messages[0].jsonObject["createSurface"]).jsonObject
            val update = requireNotNull(messages[1].jsonObject["updateComponents"]).jsonObject
            create.only("surfaceId", "catalogId")
            update.only("surfaceId", "components")
            val surface = A2uiCreateSurfaceMessage(string(create["surfaceId"]), string(create["catalogId"]))
            require(surface.catalogId == CATALOG && string(update["surfaceId"]) == surface.surfaceId)
            require(surface.surfaceId.matches(Regex("[0-9a-f]{32}")))
            val revision = request.requestId.removePrefix("docklet-ui-${surface.surfaceId}-")
            require((revision.toLongOrNull() ?: 0) > 0)
            val nodes = mutableMapOf<String, JsonObject>()
            val components = requireNotNull(update["components"]).jsonArray
            require(components.size in 1..64)
            val payloads = components.map { entry ->
                val node = entry.jsonObject
                val id = string(node["id"])
                require(identifier.matches(id) && nodes.put(id, node) == null)
                A2uiComponentPayload(id, string(node["component"]), (node - "id" - "component").mapValues { property(it.value) })
            }
            val layout = A2uiUpdateComponentsMessage(surface.surfaceId, payloads)
            val byId = payloads.associateBy { it.id }
            val root = requireNotNull(nodes.remove("root"))
            root.only("id", "component", "children")
            require(string(root["component"]) == "Column")
            val fields = request.questions.dropLast(1)
            require(fields.size <= 12)
            val buttons = requireNotNull(request.questions.lastOrNull())
            require(buttons.id == ACTION && !buttons.multiSelect && !buttons.allowCustomAnswer && buttons.options.size in 1..4)
            val actions = linkedMapOf<String, String>()
            val bindings = mutableMapOf<String, JsonElement>()
            var hasTitle = false
            val ordered = requireNotNull(root["children"]).jsonArray.map { ref ->
                val id = string(ref)
                val node = requireNotNull(nodes.remove(id))
                val item = requireNotNull(byId[id])
                require(actions.isEmpty() || item.type == "Button")
                when (item.type) {
                    "Text" -> {
                        node.only("id", "component", "text", "variant")
                        require(string(node["text"]).length <= 2048)
                        require(node["variant"] == null || string(node["variant"]) in listOf("h2", "body", "caption"))
                        hasTitle = true
                    }
                    "Divider" -> node.only("id", "component")
                    "TextField", "ChoicePicker" -> {
                        val q = requireNotNull(fields.getOrNull(bindings.size))
                        require(q.id == id && q.question == string(node["label"]))
                        val binding = JsonObject(mapOf("path" to JsonPrimitive("/$id")))
                        require(node["value"] == binding)
                        bindings[id] = binding
                        if (item.type == "TextField") {
                            node.only("id", "component", "label", "value")
                            require(q.options.isEmpty() && q.allowCustomAnswer && !q.multiSelect)
                        } else {
                            node.only("id", "component", "label", "value", "variant", "options")
                            val variant = node["variant"]?.let(::string) ?: "mutuallyExclusive"
                            require(variant in listOf("multipleSelection", "mutuallyExclusive"))
                            require(!q.allowCustomAnswer && q.multiSelect == (variant == "multipleSelection"))
                            val options = requireNotNull(node["options"]).jsonArray.map {
                                it.jsonObject.only("value", "label")
                                RuntimeRequestOptionUi(string(it.jsonObject["value"]), string(it.jsonObject["label"]))
                            }
                            require(options.size in 1..24 && options == q.options && options.distinctBy { it.id }.size == options.size)
                        }
                    }
                    "Button" -> {
                        node.only("id", "component", "child", "action")
                        val label = requireNotNull(nodes.remove(string(node["child"])))
                        label.only("id", "component", "text", "variant")
                        require(string(label["component"]) == "Text")
                        val option = requireNotNull(buttons.options.getOrNull(actions.size))
                        require(id == option.id && string(label["text"]) == option.label)
                        val action = requireNotNull(node["action"]).jsonObject
                        action.only("event")
                        val event = requireNotNull(action["event"]).jsonObject
                        event.only("name", "context")
                        require(event["context"] == JsonObject(bindings))
                        actions[id] = string(event["name"]).also { require(identifier.matches(it)) }
                    }
                    else -> throw IllegalArgumentException("Unsupported component")
                }
                item
            }
            require(hasTitle && nodes.isEmpty() && actions.size == buttons.options.size && fields.size == bindings.size)
            return A2uiForm(surface, layout, request, ordered, actions)
        }
    }
}
