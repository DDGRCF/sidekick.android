package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class ToolActivityKind {
    COMMAND,
    READ,
    EDIT,
    SEARCH,
    WEB,
    AGENT,
    OTHER,
}

internal fun toolActionName(raw: String, obj: JsonObject?): String {
    val path = (obj?.get("filePath") as? JsonPrimitive)?.contentOrNull
    if (path != null && (raw == path || raw == path.substringAfterLast('/'))) {
        return when {
            "oldString" in obj || "newString" in obj -> "edit"
            "content" in obj -> "write"
            else -> "read"
        }
    }
    return normalizeToolName(raw)
}

internal fun normalizeToolName(raw: String): String {
    var name = raw.trim().lowercase()
    if (name.startsWith("mcp_")) {
        name = name.substringAfterLast("__").substringAfterLast("_fast_")
    }
    return name.substringAfterLast('.')
}

internal val taskToolNames = setOf(
    "agent", "task", "sub_agent", "spawn_agent", "wait_agent", "delegate", "delegate_task",
    "launch_agent", "background_task", "taskoutput", "taskstop", "task_output", "task_stop",
    "background_task_state", "manage_task", "run_subagent",
)

internal fun classifyToolKind(normName: String): ToolActivityKind = when {
    normName in setOf("bash", "sh", "shell", "exec", "exec_command", "run_command", "run_checks", "terminal") ||
        normName.contains("command") || normName.contains("shell") || normName.contains("bash") -> ToolActivityKind.COMMAND

    normName in setOf("read", "read_file", "view_file", "view_file_outline", "read_slices", "quick_outline", "cat") ||
        normName.startsWith("read_") || normName.startsWith("view_") -> ToolActivityKind.READ

    normName in setOf("edit", "edit_file", "write", "write_file", "apply_patch", "apply_edits", "replace_file_content", "multi_replace_file_content", "patch") ||
        normName.contains("edit") || normName.contains("write") || normName.contains("patch") || normName.contains("replace") -> ToolActivityKind.EDIT

    normName in setOf("grep", "rg", "glob", "find", "search", "grep_search", "find_by_name", "list_dir", "batch_search", "ls") ||
        normName.contains("search") || normName.contains("grep") || normName.contains("glob") || normName.contains("find") || normName.contains("list_") -> ToolActivityKind.SEARCH

    normName.contains("web") || normName.contains("fetch") || normName.contains("browser") || normName.contains("url") -> ToolActivityKind.WEB

    normName.contains("subagent") || normName in taskToolNames -> ToolActivityKind.AGENT

    else -> ToolActivityKind.OTHER
}

internal fun parseJsonObject(raw: String): JsonObject? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return runCatching { Json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
}

internal fun extractStringArg(obj: JsonObject?, vararg keys: String): String? {
    if (obj == null) return null
    for (k in keys) {
        val v = obj[k] ?: obj.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value
        val s = (v as? JsonPrimitive)?.contentOrNull?.trim()
        if (!s.isNullOrEmpty()) return s
    }
    return null
}

private fun extractIntArg(obj: JsonObject?, vararg keys: String): Int? {
    if (obj == null) return null
    for (k in keys) {
        val v = obj[k] ?: obj.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value
        val n = (v as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        if (n != null) return n
    }
    return null
}

internal fun extractToolTargetSummary(toolName: String, inputJson: String): String {
    val obj = parseJsonObject(inputJson)
    val normName = toolActionName(toolName, obj)
    val kind = classifyToolKind(normName)
    return extractToolTarget(kind, normName, obj, inputJson)
}

internal fun extractToolTarget(kind: ToolActivityKind, normName: String, obj: JsonObject?, rawInput: String): String {
    val candidate = when (kind) {
        ToolActivityKind.COMMAND -> {
            extractStringArg(obj, "toolSummary", "command", "cmd", "CommandLine", "script")
                ?: (obj?.get("commands") as? JsonArray)?.firstOrNull()?.let { el ->
                    extractStringArg(el as? JsonObject, "name", "command")
                }
        }
        ToolActivityKind.READ -> {
            val p = extractStringArg(obj, "path", "Path", "file_path", "filePath", "AbsolutePath", "file")
                ?: (obj?.get("paths") as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }
            val start = extractIntArg(obj, "StartLine", "start_line", "offset")
            val end = extractIntArg(obj, "EndLine", "end_line")
            val base = p?.substringAfterLast('/')
            when {
                base != null && start != null && end != null -> "$base · L$start-$end"
                base != null && start != null -> "$base · L$start"
                base != null -> base
                else -> extractStringArg(obj, "toolSummary")
            }
        }
        ToolActivityKind.EDIT -> {
            val p = extractStringArg(obj, "path", "Path", "file_path", "filePath", "TargetFile", "file")
                ?: (obj?.get("edits") as? JsonArray)?.mapNotNull { el ->
                    extractStringArg(el as? JsonObject, "path")?.substringAfterLast('/')
                }?.distinct()?.take(2)?.joinToString(", ")
                ?: (extractStringArg(obj, "patch", "diff") ?: rawInput)
                    .lineSequence()
                    .map { it.trim() }
                    .firstNotNullOfOrNull { line ->
                        when {
                            line.startsWith("*** Update File:") -> line.removePrefix("*** Update File:").trim()
                            line.startsWith("*** Add File:") -> line.removePrefix("*** Add File:").trim()
                            line.startsWith("*** Delete File:") -> line.removePrefix("*** Delete File:").trim()
                            else -> null
                        }
                    }
            p?.substringAfterLast('/')
        }
        ToolActivityKind.SEARCH -> {
            extractStringArg(obj, "pattern", "query", "Query", "Pattern", "glob", "toolSummary")
                ?: (obj?.get("queries") as? JsonArray)?.firstOrNull()?.let { el ->
                    extractStringArg(el as? JsonObject, "pattern")
                }
                ?: extractStringArg(obj, "path", "SearchPath", "DirectoryPath")?.substringAfterLast('/')
        }
        ToolActivityKind.WEB -> extractStringArg(obj, "query", "url", "Url")
        ToolActivityKind.AGENT -> when (normName) {
            "manage_task" -> extractStringArg(obj, "Action", "action") ?: tr(R.string.docklet_view_status)
            "background_task_state" -> extractStringArg(obj, "taskId")?.take(12)
            else -> extractStringArg(obj, "Role", "role", "description", "agentPath", "prompt", "Prompt", "message", "task", "agent")
        }
        ToolActivityKind.OTHER -> when (normName) {
            "update_steps" -> {
                val stepArr = obj?.get("steps") as? JsonArray
                val inProg = stepArr?.firstNotNullOfOrNull { el ->
                    val sObj = el as? JsonObject ?: return@firstNotNullOfOrNull null
                    if (extractStringArg(sObj, "status")?.equals("in_progress", ignoreCase = true) == true) {
                        extractStringArg(sObj, "title")
                    } else {
                        null
                    }
                }
                val lastDone = stepArr?.lastOrNull()?.let { el ->
                    extractStringArg(el as? JsonObject, "title")
                }
                inProg ?: lastDone ?: tr(R.string.docklet_update_progress)
            }
            "exit_plan_mode" -> tr(R.string.docklet_start_task)
            "enter_plan_mode" -> tr(R.string.docklet_analyze_and_design)
            else -> extractStringArg(obj, "toolSummary", "path", "query", "command", "name")
        }
    }

    val cleaned = candidate
        ?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.isNotEmpty() }
        ?: rawInput.trim().takeIf { it.isNotEmpty() && !it.startsWith("{") }
        ?: normName
    return if (cleaned.length <= 72) cleaned else cleaned.take(71) + "…"
}
