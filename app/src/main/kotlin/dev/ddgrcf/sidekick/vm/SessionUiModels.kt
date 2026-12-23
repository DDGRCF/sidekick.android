package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import dev.ddgrcf.sidekick.data.SummaryStreamState
import dev.ddgrcf.sidekick.proto.v1.ContextUsage
import dev.ddgrcf.sidekick.proto.v1.DirEntry
import dev.ddgrcf.sidekick.proto.v1.HostDirEntry
import dev.ddgrcf.sidekick.proto.v1.QuotaInfo
import dev.ddgrcf.sidekick.proto.v1.RuntimeMode
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequest
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequestKind
import dev.ddgrcf.sidekick.proto.v1.SessionConfig
import dev.ddgrcf.sidekick.proto.v1.WorkspaceContext
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

enum class TranscriptLoadState {
    LOADING_CACHE,
    CONNECTING,
    SYNCING,
    READY,
}

@Serializable
data class QuotedMessage(
    val author: String,
    val excerpt: String,
    /** First image thumbnail of the quoted turn (base64), shown in the quote banner. */
    val mediaThumbnailB64: String? = null,
)

data class BtwTurnUi(
    val id: String,
    val question: String,
    val quoteAuthor: String = "",
    val quoteExcerpt: String = "",
    val answer: String = "",
    val model: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
)

data class BtwSheetState(
    val visible: Boolean = false,
    val pendingQuote: QuotedMessage? = null,
    val turns: List<BtwTurnUi> = emptyList(),
) {
    val isBusy: Boolean get() = turns.any { it.isLoading }
}

data class StreamingMessageState(
    val active: Boolean = false,
    val text: String = "",
    val thinking: String = "",
    val status: String = "",
    val model: String? = null,
    val timing: dev.ddgrcf.sidekick.vm.session.OutputTiming? = null,
    val ownerSeq: Long = 0L,
)

data class InteractiveDialogOptionUi(
    val label: String,
    val description: String = "",
    val selected: Boolean = false,
    val current: Boolean = false,
)

data class InteractiveDialogState(
    val open: Boolean = false,
    val kind: String = "select",
    val title: String = "",
    val subtitle: String = "",
    val query: String = "",
    val options: List<InteractiveDialogOptionUi> = emptyList(),
    val selectedIndex: Int = 0,
    val hint: String = "",
    val searchable: Boolean = false,
)

data class ModelOptionUi(
    val id: String,
    val provider: String = "",
    val name: String = "",
    val reasoning: Boolean = true,
    val thinkingLevels: List<String> = emptyList(),
    val current: Boolean = false,
)

enum class RuntimeModeUi(private val labelId: Int, private val descriptionId: Int) {
    UNSPECIFIED(R.string.docklet_unconfirmed, R.string.docklet_empty),
    APPROVAL_REQUIRED(R.string.docklet_default_approval, R.string.docklet_request_authorization_according_to_the_agent),
    AUTO_ACCEPT_EDITS(R.string.docklet_automatically_accept_edits, R.string.docklet_allow_automatic_file_edits_handle_other),
    AUTO(R.string.docklet_automatic_approval, R.string.docklet_let_the_agent_decide_which_operations),
    FULL_ACCESS(R.string.docklet_full_access, R.string.docklet_skip_standard_permission_prompts_allow_file);

    val label: String get() = tr(labelId)
    val description: String get() = tr(descriptionId)
}

data class ContextUsageUi(
    val usedTokens: Long = 0L,
    val maxTokens: Long = 0L,
    val percent: Int = -1,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val cacheReadTokens: Long = 0L,
    val cacheWriteTokens: Long = 0L,
    val costUsd: Double = 0.0,
    val hasCost: Boolean = false,
)

data class QuotaWindowUi(
    val label: String = "",
    val usedPercent: Int = 0,
    val windowMinutes: Long = 0L,
    val resetsAtUnixSec: Long = 0L,
) {
    val remainingPercent: Int get() = (100 - usedPercent).coerceIn(0, 100)
}

data class QuotaInfoUi(
    val plan: String = "",
    val windows: List<QuotaWindowUi> = emptyList(),
    val summary: String = "",
    val updatedUnixMs: Long = 0L,
) {
    /**
     * The window compact surfaces (start-session list, session header) show. Picking by
     * consumption instead of list order keeps a nearly-idle short window from masking an
     * exhausted long one — e.g. Claude 5h at 0% must not hide a 7d window at 90%.
     */
    val bindingWindow: QuotaWindowUi?
        get() = windows.maxByOrNull { it.usedPercent }

    fun windowForModel(model: String): QuotaWindowUi? = windowsForModel(model).maxByOrNull { it.usedPercent }

    fun windowsForModel(model: String): List<QuotaWindowUi> {
        val family = when {
            model.contains("gemini", ignoreCase = true) -> "Gemini "
            model.contains("claude", ignoreCase = true) || model.contains("gpt", ignoreCase = true) -> "Claude/GPT "
            else -> return listOfNotNull(bindingWindow)
        }
        if (windows.none { it.label.startsWith("Gemini ") || it.label.startsWith("Claude/GPT ") }) return windows
        return windows.filter { it.label.startsWith(family) }
    }

    val planLabel: String get() = when (val label = plan.trim().uppercase(java.util.Locale.ROOT)) {
        "NONE", "UNSUBSCRIBED", "NO_SUBSCRIPTION" -> tr(R.string.docklet_not_subscribed)
        else -> label
    }
    val hasDetails: Boolean get() = plan.isNotBlank() || windows.isNotEmpty() || summary.isNotBlank()
}

// Pi 和 OMP 的额度由当前模型决定。空值表示已切换或身份不明确，不能回填全局额度。
internal fun String.usesModelQuota() = equals("pi", true) || equals("omp", true)

internal fun SessionConfigUi.resolveQuota(tool: String, previous: QuotaInfoUi?, global: QuotaInfoUi?): SessionConfigUi =
    if (tool.usesModelQuota()) this else withLatestQuota(previous).withLatestQuota(global)

internal fun SessionConfigUi.withLatestQuota(snapshot: QuotaInfoUi?): SessionConfigUi =
    if (snapshot != null && (quota == null || snapshot.updatedUnixMs > quota.updatedUnixMs)) {
        copy(quota = snapshot)
    } else this

data class AgentDefaultUi(
    val tool: String = "",
    val model: String = "",
    val thinkingLevel: String = "",
)

data class SessionConfigUi(
    val sessionId: String = "",
    val model: String = "",
    val thinkingLevel: String = "",
    val runtimeMode: RuntimeModeUi = RuntimeModeUi.UNSPECIFIED,
    val availableModels: List<ModelOptionUi> = emptyList(),
    val availableThinkingLevels: List<String> = emptyList(),
    val supportedRuntimeModes: List<RuntimeModeUi> = emptyList(),
    val supportsMidTurnConfig: Boolean = false,
    val supportsSteer: Boolean = false,
    val supportsInterrupt: Boolean = true,
    val isRunning: Boolean = false,
    val contextUsage: ContextUsageUi? = null,
    val quota: QuotaInfoUi? = null,
    val turnStartedUnixMs: Long = 0L,
)

internal fun SessionConfigUi.confirmsSelection(target: String, requestedModel: String, level: String): Boolean =
    sessionId == target && (requestedModel.isBlank() || model == requestedModel) &&
        (level.isBlank() || thinkingLevel == level)

/** 按驱动过滤，避免把未定义的模式显示为可操作按钮。 */
internal fun SessionConfigUi.accessModes(tool: String): List<RuntimeModeUi> =
    supportedRuntimeModes.distinct().filter { mode ->
        mode != RuntimeModeUi.UNSPECIFIED && when (tool.lowercase()) {
            "codex" -> mode != RuntimeModeUi.AUTO_ACCEPT_EDITS
            "claude" -> true
            else -> false
        }
    }

enum class RuntimeRequestKindUi {
    APPROVAL,
    USER_INPUT,
}

data class RuntimeRequestOptionUi(
    val id: String,
    val label: String,
    val description: String = "",
    val preview: String = "",
)

data class RuntimeQuestionUi(
    val id: String,
    val header: String = "",
    val question: String = "",
    val options: List<RuntimeRequestOptionUi> = emptyList(),
    val multiSelect: Boolean = false,
    val allowCustomAnswer: Boolean = true,
)

data class ChangedFileUi(
    val path: String,
    val status: String,
    val added: Int = 0,
    val removed: Int = 0,
)

data class WorkspaceContextUi(
    val cwd: String = "",
    val gitBranch: String = "",
    val changedFiles: List<ChangedFileUi> = emptyList(),
    val gitDiff: String = "",
) {
    fun diffSummary(): String {
        if (changedFiles.isEmpty()) return ""
        return buildString {
            val branchLabel = gitBranch.ifBlank { "HEAD" }
            appendLine(tr(R.string.docklet_changed_files_in_workspace, branchLabel))
            changedFiles.take(12).forEach { f ->
                appendLine("- [${f.status}] ${f.path} (+${f.added} -${f.removed})")
            }
        }
    }
}

data class RuntimeRequestUi(
    val requestId: String,
    val kind: RuntimeRequestKindUi,
    val title: String = "",
    val detail: String = "",
    val toolName: String = "",
    val approvalOptions: List<RuntimeRequestOptionUi> = emptyList(),
    val questions: List<RuntimeQuestionUi> = emptyList(),
    val dismissible: Boolean = true,
    val deadlineMs: Long? = null,
    val blocking: Boolean = true,
) {
    // Session-owned, in memory only. Keep edits when the card leaves composition.
    internal val selections = androidx.compose.runtime.mutableStateMapOf<String, Set<String>>()
    internal val custom = androidx.compose.runtime.mutableStateMapOf<String, String>()

    internal fun answers() = questions.map { q ->
        RuntimeAnswerInput(q.id, selections[q.id].orEmpty().toList(), custom[q.id].orEmpty())
    }

    internal fun composerQuestion(): RuntimeQuestionUi? {
        val missing = questions.filter { selections[it.id].isNullOrEmpty() && custom[it.id].isNullOrBlank() }
        return (missing.singleOrNull() ?: questions.singleOrNull())?.takeIf { it.allowCustomAnswer || it.options.isEmpty() }
    }

    internal fun withComposerText(text: String): List<RuntimeAnswerInput>? {
        val q = composerQuestion() ?: return null
        if (text.isBlank()) return null
        return answers().map {
            if (it.questionId == q.id) RuntimeAnswerInput(q.id, customText = text.trim()) else it
        }
    }

    internal fun validAnswers(items: List<RuntimeAnswerInput>): Boolean =
        items.isNotEmpty() && items.size == questions.size &&
            items.map { it.questionId }.distinct().size == items.size && items.all { item ->
                val q = questions.singleOrNull { it.id == item.questionId } ?: return@all false
                val typed = item.customText.isNotBlank()
                val count = item.selectedValues.size + if (typed) 1 else 0
                q.id.isNotBlank() && count > 0 && (q.multiSelect || count == 1) &&
                    (!typed || q.allowCustomAnswer || q.options.isEmpty()) &&
                    item.selectedValues.distinct().size == item.selectedValues.size &&
                    item.selectedValues.all { id -> q.options.any { it.id == id } }
            }
}

data class RuntimeAnswerInput(
    val questionId: String,
    val selectedValues: List<String> = emptyList(),
    val customText: String = "",
)

internal fun RuntimeMode.toUi(): RuntimeModeUi = when (this) {
    RuntimeMode.RUNTIME_MODE_APPROVAL_REQUIRED -> RuntimeModeUi.APPROVAL_REQUIRED
    RuntimeMode.RUNTIME_MODE_AUTO_ACCEPT_EDITS -> RuntimeModeUi.AUTO_ACCEPT_EDITS
    RuntimeMode.RUNTIME_MODE_AUTO -> RuntimeModeUi.AUTO
    RuntimeMode.RUNTIME_MODE_FULL_ACCESS -> RuntimeModeUi.FULL_ACCESS
    else -> RuntimeModeUi.UNSPECIFIED
}

internal fun RuntimeModeUi.toProto(): RuntimeMode = when (this) {
    RuntimeModeUi.APPROVAL_REQUIRED -> RuntimeMode.RUNTIME_MODE_APPROVAL_REQUIRED
    RuntimeModeUi.AUTO_ACCEPT_EDITS -> RuntimeMode.RUNTIME_MODE_AUTO_ACCEPT_EDITS
    RuntimeModeUi.AUTO -> RuntimeMode.RUNTIME_MODE_AUTO
    RuntimeModeUi.FULL_ACCESS -> RuntimeMode.RUNTIME_MODE_FULL_ACCESS
    RuntimeModeUi.UNSPECIFIED -> RuntimeMode.RUNTIME_MODE_UNSPECIFIED
}

internal fun ContextUsage.toUi(): ContextUsageUi = ContextUsageUi(
    usedTokens = used_tokens,
    maxTokens = max_tokens,
    percent = percent,
    inputTokens = input_tokens,
    outputTokens = output_tokens,
    cacheReadTokens = cache_read_tokens,
    cacheWriteTokens = cache_write_tokens,
    costUsd = cost_usd,
    hasCost = has_cost,
)

internal fun QuotaInfo.toUi(): QuotaInfoUi = QuotaInfoUi(
    plan = plan,
    windows = windows.map {
        QuotaWindowUi(
            label = it.label,
            usedPercent = it.used_percent,
            windowMinutes = it.window_minutes,
            resetsAtUnixSec = it.resets_at_unix_sec,
        )
    },
    summary = summary,
    updatedUnixMs = updated_unix_ms,
)

internal fun SessionConfig.toUi(): SessionConfigUi = SessionConfigUi(
    sessionId = session_id,
    model = model,
    thinkingLevel = thinking_level,
    runtimeMode = runtime_mode.toUi(),
    availableModels = available_models.map {
        ModelOptionUi(
            id = it.id,
            provider = it.provider,
            name = it.name,
            reasoning = it.reasoning,
            thinkingLevels = it.thinking_levels,
            current = it.current,
        )
    },
    availableThinkingLevels = available_thinking_levels,
    supportedRuntimeModes = supported_runtime_modes.map { it.toUi() }.filter { it != RuntimeModeUi.UNSPECIFIED },
    supportsMidTurnConfig = supports_mid_turn_config,
    supportsSteer = supports_steer,
    supportsInterrupt = supports_interrupt,
    isRunning = is_running,
    contextUsage = context_usage?.toUi(),
    quota = quota?.toUi(),
    turnStartedUnixMs = turn_started_unix_ms,
)

internal fun RuntimeRequest.toUi(): RuntimeRequestUi {
    val meta = if (detail.startsWith("{") && ("sidekickDeadlineMs" in detail || "isBlocking" in detail)) {
        runCatching { Json.parseToJsonElement(detail) as? JsonObject }.getOrNull()
    } else null
    val deadline = (meta?.get("sidekickDeadlineMs") as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }
    return RuntimeRequestUi(
        deadlineMs = deadline,
        blocking = (meta?.get("isBlocking") as? JsonPrimitive)?.booleanOrNull ?: !request_id.startsWith("codex-async-"),
        requestId = request_id,
        kind = if (kind == RuntimeRequestKind.RUNTIME_REQUEST_KIND_USER_INPUT) {
            RuntimeRequestKindUi.USER_INPUT
        } else {
            RuntimeRequestKindUi.APPROVAL
        },
        title = title,
        detail = if (deadline != null) (meta?.get("message") as? JsonPrimitive)?.content ?: detail else detail,
        toolName = tool_name,
        approvalOptions = approval_options.map {
            RuntimeRequestOptionUi(id = it.id, label = it.label, description = it.description, preview = it.preview)
        },
        questions = questions.map { q ->
            RuntimeQuestionUi(
                id = q.id,
                header = q.header_,
                question = q.question,
                options = q.options.map {
                    RuntimeRequestOptionUi(id = it.id, label = it.label, description = it.description, preview = it.preview)
                },
                multiSelect = q.multi_select,
                allowCustomAnswer = q.allow_custom_answer,
            )
        },
        dismissible = dismissible,
    )
}

data class OptimisticUserMessage(
    val id: String,
    val text: String,
    val afterSeq: Long,
    val createdMs: Long = System.currentTimeMillis(),
    val queued: Boolean = false,
)

/** How long an unconfirmed optimistic prompt may hold the running indicator open. */
internal const val OPTIMISTIC_SEND_GUARD_MS = 90_000L

/**
 * The bridge is the only authority on whether a turn is running, but it only pushes on change:
 * one lost terminal event used to leave the spinner up until the screen was recreated. An idle
 * config may therefore clear the draft, unless a prompt was sent so recently that the bridge has
 * not seen it yet (that window is what the optimistic guard protects).
 */
internal fun shouldClearDraftOnIdle(
    draft: StreamingMessageState,
    optimistic: List<OptimisticUserMessage>,
    nowMs: Long,
): Boolean = draft.active && optimistic.none { nowMs - it.createdMs < OPTIMISTIC_SEND_GUARD_MS }

data class WorkspaceFileSuggestion(
    val relPath: String,
    val isDir: Boolean = false,
    val sizeBytes: Long = 0L,
)

/**
 * One node of the workspace directory tree. Directories load their children lazily: [loaded] only
 * turns true after a `list_dir` round trip, so an unexpanded subtree costs nothing.
 */
data class WorkspaceTreeNode(
    val name: String,
    val relPath: String,
    val isDir: Boolean,
    val sizeBytes: Long = 0L,
    val depth: Int = 0,
    val expanded: Boolean = false,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val truncated: Boolean = false,
    val children: List<WorkspaceTreeNode> = emptyList(),
    val isGitRepo: Boolean = false,
)

/** State of the workspace panel's read-only file tree ([loading] / [error] describe the root). */
data class WorkspaceFileBrowserUi(
    val rootCwd: String = "",
    val root: WorkspaceTreeNode? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val loaded: Boolean = false,
)

/** Builds the tree node for one `list_dir` entry; children start collapsed and unloaded. */
internal fun DirEntry.toTreeNode(parentRelPath: String, depth: Int) = WorkspaceTreeNode(
    name = name,
    relPath = if (parentRelPath.isBlank()) name else "$parentRelPath/$name",
    isDir = is_dir,
    sizeBytes = size_bytes,
    isGitRepo = is_git_repo,
    depth = depth,
)

/** Finds a node by its workspace-relative path; `""` is the root. */
internal fun findTreeNode(node: WorkspaceTreeNode?, relPath: String): WorkspaceTreeNode? {
    if (node == null) return null
    if (node.relPath == relPath) return node
    for (child in node.children) {
        findTreeNode(child, relPath)?.let { return it }
    }
    return null
}

/**
 * Copies only the path down to [relPath] and applies [transform] there; every untouched subtree
 * keeps its identity, so expanding one directory does not recompose the whole tree.
 * Returns `null` when the path is not in the tree.
 */
internal fun updateTreeNode(
    node: WorkspaceTreeNode,
    relPath: String,
    transform: (WorkspaceTreeNode) -> WorkspaceTreeNode,
): WorkspaceTreeNode? {
    if (node.relPath == relPath) return transform(node)
    if (node.children.isEmpty()) return null
    var changed = false
    val children = node.children.map { child ->
        val updated = updateTreeNode(child, relPath, transform)
        if (updated == null) {
            child
        } else {
            changed = true
            updated
        }
    }
    return if (changed) node.copy(children = children) else null
}

/** Progress of a full-file download triggered from a link or the file page. */
data class FileDownloadUi(
    val active: Boolean = false,
    val name: String = "",
    val bytes: Long = 0L,
    val total: Long = 0L,
    /** Workspace path being downloaded; binds progress UI to the originating turn/file. */
    val relPath: String = "",
    /** Failure reason while inactive; kept (with relPath) so the UI can offer retry. */
    val error: String? = null,
    /** Downloaded cache path once complete; lets the file page reopen without re-downloading. */
    val localPath: String = "",
    /** Smoothed transfer rate over the last ~2s window; 0 when unknown. */
    val bytesPerSec: Long = 0L,
) {
    val percent: Int
        get() = when {
            total > 0L -> ((bytes * 100) / total).toInt().coerceIn(0, 100)
            else -> 0
        }
}

/** One-shot snackbar with an action (used when a finished download could not auto-open). */
data class SnackbarActionUi(
    val message: String,
    val actionLabel: String,
    val localPath: String,
    val mimeType: String,
    val fileName: String,
    /** Public-storage uri for saved media; when set, the action opens it instead of a cache file. */
    val contentUri: String? = null,
)

/** State of the full-screen read-only file viewer, including paging over `Frame.read_file_resp`. */
data class WorkspaceFileViewerUi(
    val visible: Boolean = false,
    val relPath: String = "",
    val totalSize: Long = 0L,
    val data: ByteArray = ByteArray(0),
    val nextOffset: Long = 0L,
    val eof: Boolean = true,
    val isBinary: Boolean = false,
    val truncated: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    /** True when the viewer was opened by tapping a `file://` link in chat prose. */
    val openedFromLink: Boolean = false,
)

internal const val IMAGE_PREVIEW_CHUNK_BYTES = 1024 * 1024
internal const val MAX_PREVIEW_BYTES = 2 * 1024 * 1024
/** Sentinel `limit` that asks the bridge for a full-file download instead of a preview. */
internal const val DOWNLOAD_FILE_LIMIT = 1 shl 30
internal const val MAX_DOWNLOAD_BYTES = 512L * 1024 * 1024

private val imagePreviewExtensions = setOf("png", "jpg", "jpeg", "webp", "gif")

/** Images are decoded from the whole file, so they are pulled in full instead of paged. */
fun isImageRelPath(relPath: String): Boolean =
    relPath.substringAfterLast('.', "").lowercase() in imagePreviewExtensions

enum class SlashCommandSourceUi(private val tagId: Int) {
    BUILTIN(R.string.docklet_built_in),
    SKILL(R.string.docklet_skill_name),
    PROJECT(R.string.docklet_project_2),
    USER(R.string.docklet_global),
    PLUGIN(R.string.docklet_plugin);

    val tag: String get() = tr(tagId)
}

data class SlashCommandSuggestion(
    val name: String,
    val description: String = "",
    val argsHint: String = "",
    val source: SlashCommandSourceUi = SlashCommandSourceUi.BUILTIN,
)

internal val rpcSettingsCommands = setOf("model", "models", "thinking", "settings", "config", "context", "quota", "status", "approvals")

internal fun rpcSlashCommands(commands: List<SlashCommandSuggestion>): List<SlashCommandSuggestion> {
    val supported = commands.filter {
        it.source != SlashCommandSourceUi.BUILTIN || it.name in rpcSettingsCommands ||
            it.name in setOf("compact", "btw", "diff")
    }
    return (supported + listOf(
        SlashCommandSuggestion("context", tr(R.string.docklet_view_context_usage)),
        SlashCommandSuggestion("quota", tr(R.string.docklet_view_available_quota)),
        SlashCommandSuggestion("diff", tr(R.string.docklet_view_workspace_changes)),
    )).distinctBy { it.name.lowercase() }
}

internal fun rpcPrompt(tool: String, text: String, commands: List<SlashCommandSuggestion>): String {
    if (!text.startsWith('/')) return text
    val name = text.drop(1).takeWhile { !it.isWhitespace() }
    val cmd = commands.firstOrNull { it.name == name } ?: return text
    if (tool == "codex" && cmd.source == SlashCommandSourceUi.SKILL) return "$" + text.drop(1)
    if (cmd.source != SlashCommandSourceUi.PLUGIN || !cmd.description.startsWith("Sidekick: ")) return text
    val instruction = when (name) {
        "changes" -> "请审查当前工作区改动。"
        "diagnostics" -> "请检查并修复当前文件的诊断错误。"
        "review" -> "请审查以下代码或目标，未指定时审查当前工作区改动。"
        "fix" -> "请修复以下问题。"
        "explain" -> "请解释以下代码。"
        "tests" -> "请为以下代码编写测试。"
        "optimize" -> "请优化以下代码。"
        else -> return text
    }
    return listOf(instruction, text.drop(name.length + 1).trim()).filter { it.isNotBlank() }.joinToString("\n")
}

fun coreBuiltinSlashCommands(tool: String): List<SlashCommandSuggestion> {
    fun b(name: String, desc: String, args: String = "") = SlashCommandSuggestion(
        name = name,
        description = desc,
        argsHint = args,
        source = SlashCommandSourceUi.BUILTIN,
    )
    return when (tool.lowercase().trim()) {
        "claude" -> listOf(
            b("compact", tr(R.string.docklet_compact_session_context_optionally_specify_a), "[focus]"),
            b("btw", tr(R.string.docklet_aside_follow_up_not_added_to), "<question>"),
            b("clear", tr(R.string.docklet_clear_the_current_conversation_context)),
            b("model", tr(R.string.docklet_change_the_current_conversation_model)),
            b("context", tr(R.string.docklet_view_context_window_usage)),
            b("diff", tr(R.string.docklet_view_current_workspace_changes)),
            b("review", tr(R.string.docklet_review_code_changes), "[target]"),
        )
        "codex" -> listOf(
            b("compact", tr(R.string.docklet_compact_session_context_summary), "[focus]"),
            b("btw", tr(R.string.docklet_aside_follow_up_not_added_to), "<question>"),
            b("model", tr(R.string.docklet_change_model_or_reasoning_effort)),
            b("diff", tr(R.string.docklet_view_workspace_git_diff)),
            b("approvals", tr(R.string.docklet_adjust_approval_and_permission_policies)),
            b("status", tr(R.string.docklet_show_current_session_status)),
            b("review", tr(R.string.docklet_start_code_review), "[target]"),
        )
        "pi" -> listOf(
            b("btw", tr(R.string.docklet_aside_follow_up_not_added_to), "<question>"),
            b("model", tr(R.string.docklet_open_model_picker)),
            b("thinking", tr(R.string.docklet_adjust_reasoning_effort)),
            b("settings", tr(R.string.docklet_open_pi_session_settings)),
            b("compact", tr(R.string.docklet_compact_context_while_retaining_key_state), "[focus]"),
            b("clear", tr(R.string.docklet_start_a_new_session_clear_context)),
            b("tree", tr(R.string.docklet_browse_conversation_branch_tree)),
            b("reload", tr(R.string.docklet_reload_extensions_and_skill_configuration)),
        )
        "omp" -> listOf(
            b("btw", tr(R.string.docklet_aside_follow_up_not_added_to), "<question>"),
            b("model", tr(R.string.docklet_open_model_picker)),
            b("thinking", tr(R.string.docklet_adjust_reasoning_effort)),
            b("compact", tr(R.string.docklet_compact_context_while_retaining_key_state), "[focus]"),
            b("clear", tr(R.string.docklet_start_a_new_session_clear_context)),
            b("tree", tr(R.string.docklet_browse_conversation_branch_tree)),
            b("status", tr(R.string.docklet_view_session_status)),
        )
        "opencode" -> listOf(
            b("compact", tr(R.string.docklet_compact_conversation_summary), "[focus]"),
            b("btw", tr(R.string.docklet_aside_follow_up_not_added_to), "<question>"),
            b("model", tr(R.string.docklet_change_the_current_conversation_model)),
            b("clear", tr(R.string.docklet_clear_current_session_context)),
            b("help", tr(R.string.docklet_show_built_in_command_help)),
        )
        "grok" -> listOf(
            b("compact", tr(R.string.docklet_compact_conversation_history_to_free_context), "[focus]"),
            b("btw", tr(R.string.docklet_aside_follow_up_not_added_to), "<question>"),
            b("context", tr(R.string.docklet_view_context_window_and_session_statistics)),
            b("model", tr(R.string.docklet_change_the_current_conversation_model)),
            b("always-approve", tr(R.string.docklet_switch_automatic_approval_mode), "[on|off]"),
            b("session-info", tr(R.string.docklet_view_session_details)),
            b("goal", tr(R.string.docklet_set_or_view_autonomous_goals), "[objective]"),
            b("help", tr(R.string.docklet_show_built_in_command_help)),
        )
        else -> listOf(
            b("model", tr(R.string.docklet_change_the_current_conversation_model)),
            b("compact", tr(R.string.docklet_compact_context_summary), "[focus]"),
            b("btw", tr(R.string.docklet_aside_follow_up_not_added_to), "<question>"),
            b("clear", tr(R.string.docklet_clear_current_session_context)),
            b("status", tr(R.string.docklet_view_session_status)),
            b("help", tr(R.string.docklet_show_built_in_command_help)),
        )
    }
}

sealed interface AuthNavEvent {
    data object Idle : AuthNavEvent
    data object LoggedIn : AuthNavEvent
    data class RequireTotp(val mfaTicket: String, val totpEnrolled: Boolean) : AuthNavEvent
}

enum class MediaKind(private val labelId: Int) {
    IMAGE(R.string.docklet_image),
    VIDEO(R.string.docklet_video),
    AUDIO(R.string.docklet_audio),
    FILE(R.string.docklet_file);

    val label: String get() = tr(labelId)
}

data class PendingAttachment(
    val id: String,
    val uri: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: MediaKind,
    val durationMs: Long = 0L,
    // Set once this attachment has been uploaded to the bridge workspace.
    // Server-side attachment paths are content-addressed (sha256), so a cached
    // rel path stays valid across retries and re-uploading is never needed.
    val uploadedRelPath: String? = null,
    val uploadPercent: Int? = null,
    val uploadFailed: Boolean = false,
) {
    val usesBlobTier: Boolean get() = sizeBytes > 2L * 1024 * 1024
}
enum class SessionViewMode {
    CHAT,
    TERMINAL,
}

data class NativeTerminalState(
    val remoteCols: Int = 0,
    val remoteRows: Int = 0,
    val attachedLocally: Boolean = false,
    val forceFitPhone: Boolean = false,
    val switchingToTerminal: Boolean = false,
    val streamConnected: Boolean = false,
    val error: String? = null,
)

data class PtyOutputChunk(
    val data: ByteArray,
    val reset: Boolean = false,
    val cols: Int = 0,
    val rows: Int = 0,
)

data class SummarySheetHostState(
    val visible: Boolean = false,
    val bridgeId: String = "",
    val sid: String = "",
    val convId: String = "",
    val tool: String = "",
    val fallbackTitle: String = "",
    val cwd: String = "",
    val state: SummaryStreamState = SummaryStreamState(),
)

data class WorkspacePickerUiState(
    val visible: Boolean = false,
    val currentPath: String = "",
    val parentPath: String = "",
    val homePath: String = "",
    val dirs: List<HostDirEntry> = emptyList(),
    val includeHidden: Boolean = false,
    val loading: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
)

internal fun reconcileDraftWithRunningConfig(
    current: StreamingMessageState,
    config: SessionConfigUi,
    fallbackModel: String? = null,
): StreamingMessageState {
    if (!config.isRunning || current.active) return current
    val speakerModel = config.model.ifBlank {
        current.model ?: fallbackModel.orEmpty()
    }.ifBlank { null }
    return StreamingMessageState(
        active = true,
        text = "",
        thinking = "",
        status = tr(R.string.docklet_thinking_3),
        model = speakerModel,
    )
}

internal fun WorkspaceContext.toUi(): WorkspaceContextUi = WorkspaceContextUi(
    cwd = cwd,
    gitBranch = git_branch,
    changedFiles = changed_files.map { f ->
        ChangedFileUi(path = f.path, status = f.status, added = f.added, removed = f.removed)
    },
    gitDiff = git_diff,
)

/**
 * Like [kotlin.runCatching], but never swallows [kotlinx.coroutines.CancellationException].
 * Prevents normal coroutine cancellation (leaving a screen, rapid re-attach, reconnect reset)
 * from leaking into user-facing toasts as "Job was cancelled".
 */
internal inline fun <T> runCatchingNonCancel(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (c: kotlinx.coroutines.CancellationException) {
        throw c
    } catch (t: Throwable) {
        Result.failure(t)
    }

internal fun isTransientConnectionError(t: Throwable?) =
    dev.ddgrcf.sidekick.data.isTransientConnectionError(t)

/**
 * Delays for the bounded usage backfill that runs after an attach reported no
 * context usage. `config_updated` is a push with no replay, so the first one can
 * race the subscription; three reads over ~3.7s cover the bridge's goroutine.
 */
internal val USAGE_BACKFILL_DELAYS_MS = listOf(700L, 1_500L, 1_500L)

// Model and quota can arrive before the session usage event. Retries are bounded by USAGE_BACKFILL_DELAYS_MS.
internal fun shouldBackfillUsage(config: SessionConfigUi?): Boolean =
    config?.contextUsage?.percent !in 0..100

internal fun formatUserFacingError(t: Throwable?, fallback: String): String {
    if (t == null) return fallback
    val raw = t.message?.trim().orEmpty()
    val lower = raw.lowercase()
    return when {
        raw.isEmpty() -> fallback
        lower == "multiple live owners" -> tr(R.string.docklet_multiple_running_instances_detected_select_one)
        lower == "no live owner" -> tr(R.string.docklet_session_stopped_reopen_it_from_history)
        lower == "conversation already active or starting" -> tr(R.string.docklet_session_is_starting_or_already_running)
        lower == "conversation does not belong to this workspace" -> tr(R.string.docklet_this_session_does_not_belong_to)
        lower == "conversation exceeds resume budget" -> tr(R.string.docklet_history_is_too_large_to_restore)
        lower.contains("job was cancelled") || lower.contains("standalonecoroutine was cancelled") ->
            tr(R.string.docklet_connection_is_reconnecting_please_wait)
        lower.contains("relay websocket offline") || lower == "disconnected" ->
            tr(R.string.docklet_connection_interrupted_reconnecting_automatically)
        lower.contains("peer offline") || lower.contains("bridge offline") ->
            tr(R.string.docklet_workstation_is_offline_check_sidekick_bridge)
        lower.contains("timed out") || lower.contains("timeout") ->
            tr(R.string.docklet_request_timed_out_try_again_later)
        else -> raw
    }
}


data class AgentMaintenanceUi(
    val installed: String = "",
    val latest: String = "",
    val updateAvailable: Boolean = false,
    val checking: Boolean = false,
    val error: String = "",
    val phase: String = "",
)
