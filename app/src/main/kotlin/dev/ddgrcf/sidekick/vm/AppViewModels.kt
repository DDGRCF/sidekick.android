package dev.ddgrcf.sidekick.vm

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.ddgrcf.sidekick.core.ansi.AnsiLine
import dev.ddgrcf.sidekick.core.ansi.AnsiParser
import dev.ddgrcf.sidekick.core.llm.InstalledLocalModel
import dev.ddgrcf.sidekick.core.llm.LlmEngineStatus
import dev.ddgrcf.sidekick.core.relay.AuthResult
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.QrPairingPayload
import dev.ddgrcf.sidekick.core.relay.RelayApi
import dev.ddgrcf.sidekick.core.relay.RelayDevice
import dev.ddgrcf.sidekick.core.relay.RelayHttpException
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.relay.TokenManager
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import dev.ddgrcf.sidekick.data.AiRefreshMode
import dev.ddgrcf.sidekick.data.BriefingStreamState
import dev.ddgrcf.sidekick.data.LlmBenchmarkUiState
import dev.ddgrcf.sidekick.data.LocalAiCoordinator
import dev.ddgrcf.sidekick.data.ModelTransferState
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.SummaryStreamState
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.data.toFallbackActivity
import dev.ddgrcf.sidekick.service.AgentEventNotifier
import dev.ddgrcf.sidekick.ui.BriefingFollowUpTurn
import dev.ddgrcf.sidekick.ui.ChatTurn
import dev.ddgrcf.sidekick.ui.SessionAttachmentEntry
import dev.ddgrcf.sidekick.ui.ToolVisuals
import dev.ddgrcf.sidekick.ui.collectSessionAttachments
import dev.ddgrcf.sidekick.ui.groupMessagesIntoChatTurns
import dev.ddgrcf.sidekick.ui.hasNonQuestionToolCall
import dev.ddgrcf.sidekick.util.ChatTrace
import dev.ddgrcf.sidekick.proto.v1.Backend
import dev.ddgrcf.sidekick.proto.v1.ContextUsage
import dev.ddgrcf.sidekick.proto.v1.DirEntry
import dev.ddgrcf.sidekick.proto.v1.HostDirEntry
import dev.ddgrcf.sidekick.proto.v1.Key
import dev.ddgrcf.sidekick.proto.v1.PresenceSource
import dev.ddgrcf.sidekick.proto.v1.QuotaInfo
import dev.ddgrcf.sidekick.proto.v1.ReadFileResponse
import dev.ddgrcf.sidekick.proto.v1.RuntimeAnswer
import dev.ddgrcf.sidekick.proto.v1.RuntimeMode
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequest
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequestKind
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SessionConfig
import dev.ddgrcf.sidekick.proto.v1.SlashCommandSource
import dev.ddgrcf.sidekick.proto.v1.Stream
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.proto.v1.Workspace
import dev.ddgrcf.sidekick.proto.v1.WorkspaceContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject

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

enum class RuntimeModeUi(val label: String, val description: String) {
    UNSPECIFIED("默认", ""),
    APPROVAL_REQUIRED("受控审批", "修改与命令执行前弹窗确认"),
    AUTO_ACCEPT_EDITS("自动接受编辑", "自动允许读写编辑，高危命令仍需确认"),
    AUTO("智能自动", "常规操作自动放行，敏感动作确认"),
    FULL_ACCESS("完全访问", "全部工具与命令免确认执行"),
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
)

data class SessionConfigUi(
    val sessionId: String = "",
    val model: String = "",
    val thinkingLevel: String = "",
    val runtimeMode: RuntimeModeUi = RuntimeModeUi.APPROVAL_REQUIRED,
    val availableModels: List<ModelOptionUi> = emptyList(),
    val availableThinkingLevels: List<String> = emptyList(),
    val supportedRuntimeModes: List<RuntimeModeUi> = emptyList(),
    val supportsMidTurnConfig: Boolean = false,
    val supportsSteer: Boolean = false,
    val supportsInterrupt: Boolean = true,
    val isRunning: Boolean = false,
    val contextUsage: ContextUsageUi? = null,
    val quota: QuotaInfoUi? = null,
)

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

data class DiagnosticItemUi(
    val file: String,
    val line: Int,
    val col: Int,
    val severity: String,
    val message: String,
    val source: String = "",
)

data class WorkspaceContextUi(
    val cwd: String = "",
    val gitBranch: String = "",
    val changedFiles: List<ChangedFileUi> = emptyList(),
    val gitDiff: String = "",
    val nvimConnected: Boolean = false,
    val nvimServer: String = "",
    val nvimFile: String = "",
    val nvimLine: Int = 0,
    val diagnostics: List<DiagnosticItemUi> = emptyList(),
    val openBuffers: List<String> = emptyList(),
)

data class RuntimeRequestUi(
    val requestId: String,
    val kind: RuntimeRequestKindUi,
    val title: String = "",
    val detail: String = "",
    val toolName: String = "",
    val approvalOptions: List<RuntimeRequestOptionUi> = emptyList(),
    val questions: List<RuntimeQuestionUi> = emptyList(),
    val dismissible: Boolean = true,
)

data class RuntimeAnswerInput(
    val questionId: String,
    val selectedValues: List<String> = emptyList(),
    val customText: String = "",
)

private fun RuntimeMode.toUi(): RuntimeModeUi = when (this) {
    RuntimeMode.RUNTIME_MODE_APPROVAL_REQUIRED -> RuntimeModeUi.APPROVAL_REQUIRED
    RuntimeMode.RUNTIME_MODE_AUTO_ACCEPT_EDITS -> RuntimeModeUi.AUTO_ACCEPT_EDITS
    RuntimeMode.RUNTIME_MODE_AUTO -> RuntimeModeUi.AUTO
    RuntimeMode.RUNTIME_MODE_FULL_ACCESS -> RuntimeModeUi.FULL_ACCESS
    else -> RuntimeModeUi.UNSPECIFIED
}

private fun RuntimeModeUi.toProto(): RuntimeMode = when (this) {
    RuntimeModeUi.APPROVAL_REQUIRED -> RuntimeMode.RUNTIME_MODE_APPROVAL_REQUIRED
    RuntimeModeUi.AUTO_ACCEPT_EDITS -> RuntimeMode.RUNTIME_MODE_AUTO_ACCEPT_EDITS
    RuntimeModeUi.AUTO -> RuntimeMode.RUNTIME_MODE_AUTO
    RuntimeModeUi.FULL_ACCESS -> RuntimeMode.RUNTIME_MODE_FULL_ACCESS
    RuntimeModeUi.UNSPECIFIED -> RuntimeMode.RUNTIME_MODE_UNSPECIFIED
}

private fun ContextUsage.toUi(): ContextUsageUi = ContextUsageUi(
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

private fun SessionConfig.toUi(): SessionConfigUi = SessionConfigUi(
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
)

private fun RuntimeRequest.toUi(): RuntimeRequestUi = RuntimeRequestUi(
    requestId = request_id,
    kind = if (kind == RuntimeRequestKind.RUNTIME_REQUEST_KIND_USER_INPUT) {
        RuntimeRequestKindUi.USER_INPUT
    } else {
        RuntimeRequestKindUi.APPROVAL
    },
    title = title,
    detail = detail,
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

data class OptimisticUserMessage(
    val id: String,
    val text: String,
    val afterSeq: Long,
    val createdMs: Long = System.currentTimeMillis(),
)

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
private fun DirEntry.toTreeNode(parentRelPath: String, depth: Int) = WorkspaceTreeNode(
    name = name,
    relPath = if (parentRelPath.isBlank()) name else "$parentRelPath/$name",
    isDir = is_dir,
    sizeBytes = size_bytes,
    depth = depth,
)

/** Finds a node by its workspace-relative path; `""` is the root. */
private fun findTreeNode(node: WorkspaceTreeNode?, relPath: String): WorkspaceTreeNode? {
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
private fun updateTreeNode(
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
)

private const val IMAGE_PREVIEW_CHUNK_BYTES = 1024 * 1024
private const val MAX_PREVIEW_BYTES = 2 * 1024 * 1024

private val imagePreviewExtensions = setOf("png", "jpg", "jpeg", "webp", "gif")

/** Images are decoded from the whole file, so they are pulled in full instead of paged. */
fun isImageRelPath(relPath: String): Boolean =
    relPath.substringAfterLast('.', "").lowercase() in imagePreviewExtensions

enum class SlashCommandSourceUi(val tag: String) {
    BUILTIN("内置"),
    SKILL("Skill"),
    PROJECT("项目"),
    USER("全局"),
    PLUGIN("插件"),
}

data class SlashCommandSuggestion(
    val name: String,
    val description: String = "",
    val argsHint: String = "",
    val source: SlashCommandSourceUi = SlashCommandSourceUi.BUILTIN,
)

fun coreBuiltinSlashCommands(tool: String): List<SlashCommandSuggestion> {
    fun b(name: String, desc: String, args: String = "") = SlashCommandSuggestion(
        name = name,
        description = desc,
        argsHint = args,
        source = SlashCommandSourceUi.BUILTIN,
    )
    return when (tool.lowercase().trim()) {
        "claude" -> listOf(
            b("compact", "压缩会话上下文（可选重点说明）", "[focus]"),
            b("btw", "旁白追问（不写入主对话上下文）", "<question>"),
            b("clear", "清空当前对话上下文"),
            b("model", "切换当前对话模型"),
            b("context", "查看上下文窗口占用情况"),
            b("diff", "查看当前工作区变更"),
            b("review", "代码变更审查", "[target]"),
        )
        "codex" -> listOf(
            b("compact", "压缩会话上下文摘要", "[focus]"),
            b("btw", "旁白追问（不写入主对话上下文）", "<question>"),
            b("model", "切换模型或推理强度"),
            b("diff", "查看工作区 Git diff"),
            b("approvals", "调整审批与权限策略"),
            b("status", "显示当前会话状态"),
            b("review", "发起代码审查", "[target]"),
        )
        "pi" -> listOf(
            b("btw", "旁白追问（不写入主对话上下文）", "<question>"),
            b("model", "打开模型选择弹窗"),
            b("thinking", "调整思考强度"),
            b("settings", "打开 Pi 会话设置"),
            b("compact", "压缩上下文并保留关键状态", "[focus]"),
            b("clear", "开启新会话 / 清空上下文"),
            b("tree", "浏览对话分支树"),
            b("reload", "重载扩展与技能配置"),
        )
        "omp" -> listOf(
            b("btw", "旁白追问（不写入主对话上下文）", "<question>"),
            b("model", "打开模型选择弹窗"),
            b("thinking", "调整思考强度"),
            b("compact", "压缩上下文并保留关键状态", "[focus]"),
            b("clear", "开启新会话 / 清空上下文"),
            b("tree", "浏览对话分支树"),
            b("status", "查看会话状态"),
        )
        "grok" -> listOf(
            b("compact", "压缩对话历史释放上下文", "[focus]"),
            b("btw", "旁白追问（不写入主对话上下文）", "<question>"),
            b("context", "查看上下文窗口与会话统计"),
            b("model", "切换当前对话模型"),
            b("always-approve", "切换自动审批模式", "[on|off]"),
            b("session-info", "查看会话详情"),
            b("goal", "设置或查看自主目标", "[objective]"),
            b("help", "显示内置命令帮助"),
        )
        else -> listOf(
            b("model", "切换当前对话模型"),
            b("compact", "压缩上下文摘要", "[focus]"),
            b("btw", "旁白追问（不写入主对话上下文）", "<question>"),
            b("clear", "清空当前会话上下文"),
            b("status", "查看会话状态"),
            b("help", "显示内置命令帮助"),
        )
    }
}

sealed interface AuthNavEvent {
    data object Idle : AuthNavEvent
    data object LoggedIn : AuthNavEvent
    data class RequireTotp(val mfaTicket: String, val totpEnrolled: Boolean) : AuthNavEvent
}

enum class MediaKind(val label: String) {
    IMAGE("图片"),
    VIDEO("视频"),
    AUDIO("音频"),
    FILE("文件"),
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
) {
    val usesBlobTier: Boolean get() = sizeBytes > 2L * 1024 * 1024
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val api: RelayApi,
    private val secretStore: SecretStore,
    private val tokenManager: TokenManager,
) : ViewModel() {
    val isLoggedIn: StateFlow<Boolean?> = secretStore.prefs
        .map { it.refreshToken.isNotBlank() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val themeMode: StateFlow<String> = secretStore.prefs
        .map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "system")

    private val _relayUrl = MutableStateFlow("https://relay.example.com")
    val relayUrl: StateFlow<String> = _relayUrl.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _navEvent = MutableStateFlow<AuthNavEvent>(AuthNavEvent.Idle)
    val navEvent: StateFlow<AuthNavEvent> = _navEvent.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = secretStore.current().relayUrl
            if (saved.isNotBlank()) _relayUrl.value = saved
            tokenManager.logoutEvents.collect {
                _navEvent.value = AuthNavEvent.Idle
            }
        }
    }

    fun setRelayUrl(url: String) {
        _relayUrl.value = url
    }

    fun buildGitHubStartUrl(): String {
        val base = RelayApi.normalizeHttp(_relayUrl.value)
        viewModelScope.launch { secretStore.updateRelayUrl(base) }
        return "$base/auth/github/start?redirect_uri=sidekick://auth/callback"
    }

    fun handleOAuthCallback(code: String) {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            runCatching {
                val base = secretStore.current().relayUrl.ifBlank { RelayApi.normalizeHttp(_relayUrl.value) }
                switchRelayIfNeeded(base)
                secretStore.updateRelayUrl(base)
                when (val res = api.exchangeAuthCode(base, code)) {
                    is AuthResult.Authenticated -> {
                        completeAuthenticatedSession(base, res.tokens)
                    }
                    is AuthResult.MfaRequired -> {
                        _navEvent.value = AuthNavEvent.RequireTotp(res.mfaTicket, res.totpEnrolled)
                    }
                }
            }.onFailure { e ->
                _error.value = e.message ?: "登录失败"
            }
            _loading.value = false
        }
    }

    fun loginDev() {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            runCatching {
                val base = RelayApi.normalizeHttp(_relayUrl.value)
                switchRelayIfNeeded(base)
                secretStore.updateRelayUrl(base)
                val tok = api.devLogin(base)
                completeAuthenticatedSession(base, tok)
            }.onFailure { e ->
                _error.value = e.message ?: "本地开发登录失败"
            }
            _loading.value = false
        }
    }

    fun verifyTotp(mfaTicket: String, code: String) {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            runCatching {
                val base = secretStore.current().relayUrl
                val tok = api.verifyTotp(base, mfaTicket, code.trim())
                completeAuthenticatedSession(base, tok)
            }.onFailure { e ->
                _error.value = e.message ?: "验证码错误"
            }
            _loading.value = false
        }
    }

    private suspend fun switchRelayIfNeeded(newBase: String) {
        val prev = secretStore.current().relayUrl
        if (prev.isNotBlank() && prev != newBase) {
            secretStore.clearAuth()
        }
    }

    private suspend fun completeAuthenticatedSession(base: String, tok: dev.ddgrcf.sidekick.core.relay.TokenPair) {
        secretStore.updateTokens(
            tok.access_token,
            tok.expires_at_ms,
            tok.refresh_token,
            tok.user_id,
            tok.device_id,
        )
        ensurePhoneDeviceRegistered(base, tok.access_token)
        _navEvent.value = AuthNavEvent.LoggedIn
    }

    fun consumeNavEvent() {
        _navEvent.value = AuthNavEvent.Idle
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            secretStore.updateThemeMode(mode)
        }
    }

    private suspend fun ensurePhoneDeviceRegistered(base: String, accessToken: String) {
        val prefs = secretStore.current()
        if (prefs.deviceId.isNotBlank()) return
        val kp = secretStore.ensureNoiseKeyPair()
        val pubB64 = java.util.Base64.getEncoder().encodeToString(kp.publicKey)
        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android" }
        val reg = api.registerDevice(base, accessToken, model, pubB64)
        secretStore.updateTokens(reg.access_token, reg.expires_at_ms, reg.refresh_token, deviceId = reg.device_id)
    }
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val api: RelayApi,
    private val tokenManager: TokenManager,
    private val socketManager: RelaySocketManager,
    private val secretStore: SecretStore,
    private val db: SidekickDatabase,
    private val coordinator: dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator,
) : ViewModel() {
    val connectionState: StateFlow<ConnectionState> = socketManager.connectionState

    val pairedBridgeIds: StateFlow<Set<String>> = secretStore.prefs
        .map { it.peerPins.keys }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _bridges = MutableStateFlow<List<RelayDevice>>(emptyList())
    val bridges: StateFlow<List<RelayDevice>> = _bridges.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _pullRefreshing = MutableStateFlow(false)
    val pullRefreshing: StateFlow<Boolean> = _pullRefreshing.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    @Volatile
    private var lastRefreshOkMs: Long = 0L

    init {
        viewModelScope.launch {
            socketManager.bridges.collect { list ->
                if (list.isNotEmpty()) {
                    _bridges.value = list
                    secretStore.cacheBridgeNames(list.associate { it.id to it.name })
                }
            }
        }
        viewModelScope.launch {
            socketManager.pinMismatches.collect { bid ->
                _error.value = "设备 $bid 密钥已变更，已拒绝连接（防 MITM）"
            }
        }
        refresh(userInitiated = false)
    }

    fun refresh(userInitiated: Boolean = false) {
        if (!userInitiated && _bridges.value.isNotEmpty() &&
            (_refreshing.value || System.currentTimeMillis() - lastRefreshOkMs < 1_500L)
        ) {
            return
        }
        viewModelScope.launch {
            _refreshing.value = true
            if (userInitiated) _pullRefreshing.value = true
            _error.value = null
            runCatching {
                val devs = tokenManager.withValidToken { url, tok -> api.listDevices(url, tok) }
                val bridgeDevs = devs.filter { it.kind == "bridge" }
                _bridges.value = bridgeDevs
                secretStore.cacheBridgeNames(bridgeDevs.associate { it.id to it.name })
                lastRefreshOkMs = System.currentTimeMillis()
            }.onFailure { e ->
                _error.value = e.message
            }
            _refreshing.value = false
            _pullRefreshing.value = false
        }
    }

    fun deleteBridge(dev: RelayDevice) {
        viewModelScope.launch {
            _error.value = null
            runCatching {
                try {
                    tokenManager.withValidToken { url, tok -> api.revokeDevice(url, tok, dev.id) }
                } catch (e: RelayHttpException) {
                    if (e.statusCode != 404) throw e
                }
                secretStore.removePeerPin(dev.id)
                socketManager.removeBridge(dev.id)
                coordinator.clearBridge(dev.id)
                db.sessionDao().deleteByBridge(dev.id)
                db.historyDao().deleteByBridge(dev.id)
                db.messageDao().deleteByBridge(dev.id)
                _bridges.value = _bridges.value.filterNot { it.id == dev.id }
            }.onFailure { e ->
                _error.value = e.message ?: "删除工作站失败"
            }
        }
    }

    fun unpairBridge(dev: RelayDevice) {
        viewModelScope.launch {
            _error.value = null
            runCatching {
                secretStore.removePeerPin(dev.id)
                socketManager.disconnectPeer(dev.id)
                coordinator.clearBridge(dev.id)
                db.sessionDao().deleteByBridge(dev.id)
                db.historyDao().deleteByBridge(dev.id)
                db.messageDao().deleteByBridge(dev.id)
            }.onFailure { e ->
                _error.value = e.message ?: "取消配对失败"
            }
        }
    }
}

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

data class BriefingSheetHostState(
    val visible: Boolean = false,
    val bridgeId: String = "",
    val bridgeName: String = "",
    val state: BriefingStreamState = BriefingStreamState(),
    val followUpTurns: List<BriefingFollowUpTurn> = emptyList(),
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

@HiltViewModel
class BridgeViewModel @Inject constructor(
    private val repo: SessionRepository,
    private val notifier: AgentEventNotifier,
    private val coordinator: dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator,
    private val localAi: LocalAiCoordinator,
) : ViewModel() {
    private val _bridgeId = MutableStateFlow("")
    private val _sessions = MutableStateFlow<List<SessionEntity>>(emptyList())
    val sessions: StateFlow<List<SessionEntity>> = _sessions.asStateFlow()

    val sessionActivities: StateFlow<Map<String, SessionLiveActivity>> =
        combine(_bridgeId, _sessions, notifier.liveActivities) { bid, list, liveMap ->
            if (bid.isBlank()) {
                emptyMap()
            } else {
                list.associate { s ->
                    s.sid to (liveMap["$bid:${s.sid}"] ?: s.toFallbackActivity())
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _history = MutableStateFlow<List<HistoryEntity>>(emptyList())
    val history: StateFlow<List<HistoryEntity>> = _history.asStateFlow()

    private val _tools = MutableStateFlow<List<ToolInfo>>(emptyList())
    val tools: StateFlow<List<ToolInfo>> = _tools.asStateFlow()

    private val _workspaces = MutableStateFlow<List<Workspace>>(emptyList())
    val workspaces: StateFlow<List<Workspace>> = _workspaces.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val toolQuotas: StateFlow<Map<String, QuotaInfoUi>> = _bridgeId
        .flatMapLatest { bid ->
            if (bid.isBlank()) {
                flowOf(emptyMap())
            } else {
                repo.observeToolQuotas(bid).map { map -> map.mapValues { it.value.toUi() } }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _syncingHistory = MutableStateFlow(false)
    val syncingHistory: StateFlow<Boolean> = _syncingHistory.asStateFlow()

    private val _pullRefreshing = MutableStateFlow(false)
    val pullRefreshing: StateFlow<Boolean> = _pullRefreshing.asStateFlow()

    private val _startingSession = MutableStateFlow(false)
    val startingSession: StateFlow<Boolean> = _startingSession.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _hiddenHistoryCount = MutableStateFlow(0)
    val hiddenHistoryCount: StateFlow<Int> = _hiddenHistoryCount.asStateFlow()

    private val _handoverBusy = MutableStateFlow(false)
    val handoverBusy: StateFlow<Boolean> = _handoverBusy.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val aiTitlesByKey: StateFlow<Map<String, String>> = combine(
        _bridgeId.flatMapLatest { bid ->
            if (bid.isBlank()) {
                flowOf(emptyMap())
            } else {
                localAi.observeMetaByBridge(bid)
            }
        },
        sessions,
    ) { byKey, sessionList ->
        // A row keyed by sid was written while the conversation id was still unknown. Once the
        // session has a conversation id its title must come from that id: the sid row still holds
        // the title of an earlier conversation of the same session.
        val boundSids = sessionList
            .filter { !it.convId.isNullOrBlank() }
            .map { it.sid }
            .filter { it.isNotBlank() }
            .toSet()
        byKey.mapNotNull { (k, v) ->
            val title = v.smartTitle.trim()
            when {
                title.isEmpty() -> null
                k in boundSids -> null
                else -> k to title
            }
        }.toMap()
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _summarySheet = MutableStateFlow(SummarySheetHostState())
    val summarySheet: StateFlow<SummarySheetHostState> = _summarySheet.asStateFlow()

    private val _briefingSheet = MutableStateFlow(BriefingSheetHostState())
    val briefingSheet: StateFlow<BriefingSheetHostState> = _briefingSheet.asStateFlow()

    private val _workspacePicker = MutableStateFlow(WorkspacePickerUiState())
    val workspacePicker: StateFlow<WorkspacePickerUiState> = _workspacePicker.asStateFlow()

    // Sends the on-device model queued during a briefing follow-up. They stay here until the
    // user taps 发送 on the card, so nothing reaches an agent session without confirmation.
    val pendingSends: StateFlow<List<dev.ddgrcf.sidekick.data.PendingSessionSend>> =
        combine(localAi.pendingSends, _bridgeId) { list, bid ->
            if (bid.isBlank()) emptyList() else list.filter { it.bridgeId == bid }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _sendingPendingId = MutableStateFlow("")
    val sendingPendingId: StateFlow<String> = _sendingPendingId.asStateFlow()

    /** Deliver one queued send through the normal bridge input path. */
    fun confirmPendingSend(id: String) {
        val bid = _bridgeId.value
        val req = localAi.pendingSends.value.firstOrNull { it.id == id && it.bridgeId == bid } ?: return
        if (_sendingPendingId.value.isNotEmpty()) return
        viewModelScope.launch {
            _sendingPendingId.value = id
            runCatching { repo.sendInput(bid, req.sid, req.text, submit = true) }
                .onSuccess { localAi.dismissPendingSend(id) }
                .onFailure { err -> _error.value = "发送失败: ${err.message ?: err}" }
            _sendingPendingId.value = ""
        }
    }

    fun dismissPendingSend(id: String) = localAi.dismissPendingSend(id)

    private var observeJob: Job? = null
    private var refreshJob: Job? = null
    private var quietRefreshJob: Job? = null
    private var summaryJob: Job? = null
    private var briefingJob: Job? = null
    private var followUpJob: Job? = null
    private var browseDirJob: Job? = null

    fun onScreenVisible(bridgeId: String) {
        if (_bridgeId.value != bridgeId) {
            load(bridgeId)
        } else {
            refreshSessionsQuietly(bridgeId)
        }
    }

    fun refreshSessionsQuietly(bridgeId: String = _bridgeId.value) {
        if (bridgeId.isBlank()) return
        quietRefreshJob?.cancel()
        quietRefreshJob = viewModelScope.launch {
            runCatching {
                val latest = repo.refreshSessions(bridgeId)
                coordinator.setNotifyDemands(
                    bridgeId,
                    latest.filter { it.live }.map { it.id }.toSet(),
                )
                coordinator.reconcileNow()
            }
        }
    }

    fun load(bridgeId: String) {
        if (_bridgeId.value == bridgeId) return
        _bridgeId.value = bridgeId
        browseDirJob?.cancel()
        _workspacePicker.value = WorkspacePickerUiState()
        repo.cachedHello(bridgeId)?.let { (toolsList, wsList) ->
            _tools.value = toolsList
            _workspaces.value = wsList
        }
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            launch { repo.observeSessions(bridgeId).collect { _sessions.value = it } }
            launch { repo.observeHistory(bridgeId).collect { _history.value = it } }
            launch { repo.observeHiddenHistoryCount(bridgeId).collect { _hiddenHistoryCount.value = it } }
            launch {
                repo.events.collect { ev ->
                    if (ev.bridgeId != bridgeId) return@collect
                    val se = ev.frame.event ?: return@collect
                    when {
                        se.updated != null -> repo.updateSession(bridgeId, se.updated!!)
                        se.closed != null -> repo.markSessionClosed(bridgeId, se.session_id)
                    }
                }
            }
        }
        refresh(userInitiated = false)
    }

    fun refresh(userInitiated: Boolean = false) {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _loading.value = true
            _syncingHistory.value = true
            if (userInitiated) _pullRefreshing.value = true
            _error.value = null

            val fastJob = launch {
                runCatching {
                    coroutineScope {
                        val helloDeferred = async { repo.hello(bid) }
                        val sessionsDeferred = async { repo.refreshSessions(bid) }
                        val (toolsList, wsList) = helloDeferred.await()
                        _tools.value = toolsList
                        _workspaces.value = wsList
                        val latest = sessionsDeferred.await()
                        coordinator.setNotifyDemands(
                            bid,
                            latest.filter { it.live }.map { it.id }.toSet(),
                        )
                        coordinator.reconcileNow()
                    }
                }.onFailure { e ->
                    _error.value = e.message ?: "连接工作站失败"
                }
                _loading.value = false
                _pullRefreshing.value = false
            }

            val historyJob = launch {
                runCatching {
                    repo.refreshHistory(bid)
                }.onFailure { e ->
                    if (_error.value == null) {
                        _error.value = e.message ?: "历史同步失败"
                    }
                }
                _syncingHistory.value = false
            }

            fastJob.join()
            historyJob.join()
        }
    }

    fun isStructured(tool: String): Boolean {
        val info = _tools.value.firstOrNull { it.name == tool }
        return info?.structured_history ?: true
    }

    /** Hand a session on to another agent / running session, then navigate into the target. */
    fun handover(
        sourceSid: String,
        targetTool: String,
        targetSid: String?,
        note: String,
        includeContext: Boolean,
        onNavigated: (sid: String, tool: String, title: String, convId: String, structured: Boolean) -> Unit,
    ) {
        val bridgeId = _bridgeId.value
        if (bridgeId.isBlank() || sourceSid.isBlank() || _handoverBusy.value) return
        viewModelScope.launch {
            _handoverBusy.value = true
            runCatching {
                repo.handoverSession(
                    bridgeId = bridgeId,
                    sourceSid = sourceSid,
                    targetTool = targetTool,
                    targetSid = targetSid,
                    handoverNote = note,
                    includeContext = includeContext,
                )
            }.onSuccess { target ->
                if (target != null) {
                    onNavigated(
                        target.id,
                        target.tool,
                        target.title.ifBlank { "${target.tool} · handover" },
                        target.conversation?.id.orEmpty(),
                        isStructured(target.tool),
                    )
                } else {
                    _error.value = "移交已完成，未返回目标会话"
                }
            }.onFailure { err ->
                _error.value = "移交失败: ${err.message ?: err}"
            }
            _handoverBusy.value = false
        }
    }

    fun startOrResume(
        tool: String,
        cwd: String,
        resumeConvId: String = "",
        onStarted: (sid: String, convId: String, structured: Boolean) -> Unit,
    ) {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        viewModelScope.launch {
            _startingSession.value = true
            _error.value = null
            runCatching {
                val sess = repo.startSession(bid, tool, cwd, resumeConvId, attachExisting = resumeConvId.isNotEmpty())
                if (sess != null) {
                    onStarted(sess.id, sess.conversation?.id ?: resumeConvId, isStructured(tool))
                }
            }.onFailure { e ->
                _error.value = e.message ?: "启动会话失败"
            }
            _startingSession.value = false
        }
    }

    fun deleteSession(session: SessionEntity) {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.removeSession(bid, session.sid, session.live) }
                .onSuccess { refreshSessionsQuietly(bid) }
                .onFailure { e -> _error.value = e.message ?: "停止或移除会话失败" }
        }
    }

    fun deleteHistory(entry: HistoryEntity) {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.hideHistory(bid, entry.convId) }
                .onFailure { e -> _error.value = e.message ?: "移除历史失败" }
        }
    }

    fun restoreHiddenHistory() {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.restoreHiddenHistory(bid) }
                .onFailure { e -> _error.value = e.message ?: "恢复历史失败" }
        }
    }

    fun openSessionSummary(
        sid: String,
        convId: String,
        tool: String,
        fallbackTitle: String,
        cwd: String,
        mode: AiRefreshMode = AiRefreshMode.OPEN,
    ) {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        // A summary that kept generating after the sheet was closed is still the freshest thing
        // there is: show it instead of starting a second run over the stale cache.
        val cur = _summarySheet.value
        if (mode == AiRefreshMode.OPEN && summaryJob?.isActive == true && cur.sid == sid && cur.convId == convId) {
            _summarySheet.update { it.copy(visible = true, fallbackTitle = fallbackTitle, cwd = cwd) }
            return
        }
        summaryJob?.cancel()
        _summarySheet.value = SummarySheetHostState(
            visible = true,
            bridgeId = bid,
            sid = sid,
            convId = convId,
            tool = tool,
            fallbackTitle = fallbackTitle,
            cwd = cwd,
        )
        summaryJob = viewModelScope.launch {
            try {
                localAi.streamConversationSummary(
                    bridgeId = bid,
                    sid = sid,
                    tool = tool,
                    convId = convId,
                    cwd = cwd,
                    mode = mode,
                ).collect { st ->
                    _summarySheet.update { it.copy(state = st) }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _summarySheet.update {
                    it.copy(
                        state = it.state.copy(
                            loadingModel = false,
                            fetchingMessages = false,
                            streaming = false,
                            error = t.message ?: "生成对话概要失败",
                        ),
                    )
                }
            }
        }
    }

    fun incrementalUpdateSessionSummary() {
        val cur = _summarySheet.value
        if (!cur.visible) return
        openSessionSummary(
            sid = cur.sid,
            convId = cur.convId,
            tool = cur.tool,
            fallbackTitle = cur.fallbackTitle,
            cwd = cur.cwd,
            mode = AiRefreshMode.INCREMENTAL,
        )
    }

    fun refreshSessionSummary() {
        val cur = _summarySheet.value
        if (!cur.visible) return
        openSessionSummary(
            sid = cur.sid,
            convId = cur.convId,
            tool = cur.tool,
            fallbackTitle = cur.fallbackTitle,
            cwd = cur.cwd,
            mode = AiRefreshMode.FULL,
        )
    }

    fun dismissSessionSummary() {
        // Closing the sheet must not throw away a summary that is half generated: the run keeps
        // going and stores its result, so the next open shows a finished summary.
        _summarySheet.update { it.copy(visible = false) }
    }

    fun openWorkstationBriefing(bridgeName: String, mode: AiRefreshMode = AiRefreshMode.OPEN) {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        // A briefing that kept generating after the sheet was closed is still the freshest thing
        // there is: show it instead of starting a second run over the stale cache.
        if (mode == AiRefreshMode.OPEN && briefingJob?.isActive == true) {
            _briefingSheet.update { it.copy(visible = true, bridgeId = bid, bridgeName = bridgeName) }
            return
        }
        briefingJob?.cancel()
        followUpJob?.cancel()
        // A cancelled follow-up never emits a final state, so its turn would stay `running` forever
        // and keep the whole sheet disabled through `anyBusy`.
        settleRunningFollowUps()
        val prevTurns = if (mode == AiRefreshMode.FULL) emptyList() else _briefingSheet.value.followUpTurns
        _briefingSheet.value = BriefingSheetHostState(
            visible = true,
            bridgeId = bid,
            bridgeName = bridgeName,
            followUpTurns = prevTurns,
        )
        briefingJob = viewModelScope.launch {
            try {
                localAi.streamWorkstationBriefing(bid, mode = mode).collect { st ->
                    _briefingSheet.update { it.copy(state = st) }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _briefingSheet.update {
                    it.copy(
                        state = it.state.copy(
                            loadingModel = false,
                            streaming = false,
                            error = t.message ?: "生成工作站简报失败",
                        ),
                    )
                }
            }
        }
    }

    fun incrementalUpdateWorkstationBriefing() {
        val cur = _briefingSheet.value
        if (!cur.visible) return
        openWorkstationBriefing(cur.bridgeName, mode = AiRefreshMode.INCREMENTAL)
    }

    fun refreshWorkstationBriefing() {
        val cur = _briefingSheet.value
        if (!cur.visible) return
        openWorkstationBriefing(cur.bridgeName, mode = AiRefreshMode.FULL)
    }

    fun dismissWorkstationBriefing() {
        // Closing the sheet must not throw away a briefing that is half generated: the run keeps
        // going and stores its result, so the next open shows a finished briefing instead of
        // nothing. A follow-up is different — its answer only makes sense next to the question
        // the user just walked away from.
        followUpJob?.cancel()
        followUpJob = null
        settleRunningFollowUps()
        // Queued sends are tied to a follow-up answer the user is walking away from; keeping
        // them would let a stale card fire into a session minutes later.
        localAi.clearPendingSends(_bridgeId.value)
        _briefingSheet.update { it.copy(visible = false) }
    }

    /** Turns a cancelled follow-up into a finished one so reopening the sheet is not stuck busy. */
    private fun settleRunningFollowUps() {
        _briefingSheet.update { sheet ->
            if (sheet.followUpTurns.none { it.running }) {
                sheet
            } else {
                sheet.copy(
                    followUpTurns = sheet.followUpTurns.map { turn ->
                        if (turn.running) turn.copy(running = false, error = "已取消") else turn
                    },
                )
            }
        }
    }

    fun askBriefingFollowUp(question: String) {
        val q = question.trim()
        val bid = _bridgeId.value
        if (q.isEmpty() || bid.isBlank()) return
        val cur = _briefingSheet.value
        val turnId = UUID.randomUUID().toString()
        val priorPairs = cur.followUpTurns
            .filter { it.answerMarkdown.isNotBlank() }
            .map { it.question to it.answerMarkdown }
        followUpJob?.cancel()
        settleRunningFollowUps()
        val newTurn = BriefingFollowUpTurn(
            id = turnId,
            question = q,
            running = true,
            staleBriefing = cur.state.hasPendingUpdates,
        )
        _briefingSheet.update { it.copy(followUpTurns = it.followUpTurns + newTurn) }
        followUpJob = viewModelScope.launch {
            try {
                localAi.askBriefingFollowUp(
                    bridgeId = bid,
                    briefingMarkdown = cur.state.markdown,
                    priorTurns = priorPairs,
                    question = q,
                ).collect { st ->
                    _briefingSheet.update { sheet ->
                        sheet.copy(
                            followUpTurns = sheet.followUpTurns.map { item ->
                                if (item.id == turnId) {
                                    item.copy(
                                        answerMarkdown = st.answerMarkdown,
                                        toolLogs = st.toolLogs,
                                        running = st.running,
                                        error = st.error,
                                    )
                                } else {
                                    item
                                }
                            },
                        )
                    }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _briefingSheet.update { sheet ->
                    sheet.copy(
                        followUpTurns = sheet.followUpTurns.map { item ->
                            if (item.id == turnId) {
                                item.copy(
                                    running = false,
                                    error = t.message ?: "追问失败",
                                )
                            } else {
                                item
                            }
                        },
                    )
                }
            }
        }
    }

    fun openWorkspacePicker(initialPath: String = "") {
        _workspacePicker.update {
            it.copy(visible = true, error = null)
        }
        browseWorkspaceDir(path = initialPath, includeHidden = _workspacePicker.value.includeHidden)
    }

    fun closeWorkspacePicker() {
        browseDirJob?.cancel()
        _workspacePicker.update {
            it.copy(visible = false, loading = false, busy = false, error = null)
        }
    }

    fun browseWorkspaceDir(
        path: String = _workspacePicker.value.currentPath,
        includeHidden: Boolean = _workspacePicker.value.includeHidden,
    ) {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        browseDirJob?.cancel()
        _workspacePicker.update { it.copy(loading = true, error = null) }
        browseDirJob = viewModelScope.launch {
            runCatching {
                repo.browseHostDirs(bid, path = path, includeHidden = includeHidden)
            }.onSuccess { resp ->
                _workspacePicker.update {
                    it.copy(
                        currentPath = resp.current_path,
                        parentPath = resp.parent_path,
                        homePath = resp.home_path,
                        dirs = resp.dirs,
                        includeHidden = includeHidden,
                        loading = false,
                        error = null,
                    )
                }
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _workspacePicker.update {
                    it.copy(
                        loading = false,
                        error = err.message ?: "无法读取电脑目录",
                    )
                }
            }
        }
    }

    fun toggleWorkspacePickerHidden() {
        val cur = _workspacePicker.value
        val nextHidden = !cur.includeHidden
        _workspacePicker.update { it.copy(includeHidden = nextHidden) }
        browseWorkspaceDir(path = cur.currentPath, includeHidden = nextHidden)
    }

    fun createWorkspaceFolder(
        folderName: String,
        registerAsWorkspace: Boolean,
        onSelected: (String) -> Unit = {},
    ) {
        val bid = _bridgeId.value
        val cur = _workspacePicker.value
        val trimmed = folderName.trim()
        if (trimmed.isEmpty()) {
            _workspacePicker.update { it.copy(error = "请输入文件夹名称") }
            return
        }
        if (bid.isBlank() || cur.busy || cur.currentPath.isBlank()) return
        viewModelScope.launch {
            _workspacePicker.update { it.copy(busy = true, error = null) }
            runCatching {
                repo.addWorkspace(
                    bridgeId = bid,
                    parentPath = cur.currentPath,
                    folderName = trimmed,
                    registerWorkspace = registerAsWorkspace,
                )
            }.onSuccess { resp ->
                if (registerAsWorkspace) {
                    if (resp.workspaces.isNotEmpty()) {
                        _workspaces.value = resp.workspaces
                    }
                    _workspacePicker.value = WorkspacePickerUiState()
                    onSelected(resp.path)
                } else {
                    _workspacePicker.update { it.copy(busy = false, error = null) }
                    browseWorkspaceDir(path = resp.path, includeHidden = _workspacePicker.value.includeHidden)
                }
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _workspacePicker.update {
                    it.copy(busy = false, error = err.message ?: "创建文件夹失败")
                }
            }
        }
    }

    fun selectCurrentDirAsWorkspace(onSelected: (String) -> Unit) {
        val bid = _bridgeId.value
        val cur = _workspacePicker.value
        if (bid.isBlank() || cur.busy || cur.currentPath.isBlank()) return
        viewModelScope.launch {
            _workspacePicker.update { it.copy(busy = true, error = null) }
            runCatching {
                repo.addWorkspace(
                    bridgeId = bid,
                    path = cur.currentPath,
                    registerWorkspace = true,
                )
            }.onSuccess { resp ->
                if (resp.workspaces.isNotEmpty()) {
                    _workspaces.value = resp.workspaces
                }
                val chosen = resp.path.ifBlank { cur.currentPath }
                _workspacePicker.value = WorkspacePickerUiState()
                onSelected(chosen)
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _workspacePicker.update {
                    it.copy(busy = false, error = err.message ?: "添加工作区失败")
                }
            }
        }
    }

    override fun onCleared() {
        summaryJob?.cancel()
        briefingJob?.cancel()
        followUpJob?.cancel()
        browseDirJob?.cancel()
        super.onCleared()
    }
}

data class NvimHandoverState(
    val active: Boolean = false,
    val switching: Boolean = false,
    val message: String = "",
    val canTakeOverBack: Boolean = false,
)

internal fun findNvimMuxSession(
    sessions: List<Session>,
    previousSid: String,
    existingSidsBeforeHandover: Set<String>,
    tool: String,
    cwd: String,
    convId: String,
): Session? {
    val normCwd = cwd.trim().trimEnd('/')
    val candidates = sessions.filter { s ->
        s.live &&
            s.id.isNotBlank() &&
            s.id != previousSid &&
            s.backend != Backend.BACKEND_RPC &&
            s.tool.equals(tool, ignoreCase = true)
    }
    if (convId.isNotBlank()) {
        candidates
            .filter { it.conversation?.id == convId }
            .maxByOrNull { it.last_activity_unix_ms }
            ?.let { return it }
    }
    return candidates
        .filter { s ->
            s.id !in existingSidsBeforeHandover &&
                (normCwd.isEmpty() || s.cwd.isBlank() || s.cwd.trim().trimEnd('/') == normCwd)
        }
        .maxByOrNull { it.last_activity_unix_ms }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SessionViewModel @Inject constructor(
    private val repo: SessionRepository,
    private val coordinator: dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator,
    private val localAi: LocalAiCoordinator,
) : ViewModel() {
    val connectionState: StateFlow<ConnectionState> = repo.connectionState

    private val _messages = MutableStateFlow<List<MessageEntity>>(emptyList())
    val messages: StateFlow<List<MessageEntity>> = _messages.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val turns: StateFlow<List<ChatTurn>> = _messages
        .mapLatest { msgs ->
            if (msgs.isEmpty()) emptyList()
            else withContext(Dispatchers.Default) {
                groupMessagesIntoChatTurns(msgs, repo::decodeParts)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val sessionAttachments: StateFlow<List<SessionAttachmentEntry>> = turns
        .mapLatest { list ->
            if (list.isEmpty()) emptyList()
            else withContext(Dispatchers.Default) {
                collectSessionAttachments(list, ToolVisuals.label(tool))
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _streamingDraft = MutableStateFlow(StreamingMessageState())
    val streamingDraft: StateFlow<StreamingMessageState> = _streamingDraft.asStateFlow()

    val isStreamingActive: StateFlow<Boolean> = _streamingDraft
        .map { it.active }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _interactiveDialog = MutableStateFlow<InteractiveDialogState?>(null)
    val interactiveDialog: StateFlow<InteractiveDialogState?> = _interactiveDialog.asStateFlow()

    private val _sessionConfig = MutableStateFlow<SessionConfigUi?>(null)
    val sessionConfig: StateFlow<SessionConfigUi?> = _sessionConfig.asStateFlow()

    private val _pendingRuntimeRequests = MutableStateFlow<List<RuntimeRequestUi>>(emptyList())
    val pendingRuntimeRequests: StateFlow<List<RuntimeRequestUi>> = _pendingRuntimeRequests.asStateFlow()

    /**
     * Requests the user answered locally while the agent has not produced its result yet.
     *
     * Clearing the pending request alone made the transcript question reappear as unanswered and
     * tappable: the transcript only hides a question while a request is pending or its tool result
     * has arrived, and a second tap then fell through to `sendInput`, which posted the option text
     * as an ordinary message.
     */
    private val _answeredRuntimeRequestIds = MutableStateFlow<Set<String>>(emptySet())
    val answeredRuntimeRequestIds: StateFlow<Set<String>> = _answeredRuntimeRequestIds.asStateFlow()
    private val answeredRequestJobs = mutableMapOf<String, Job>()

    private fun markRuntimeRequestAnswered(requestId: String) {
        _answeredRuntimeRequestIds.update { it + requestId }
        answeredRequestJobs.remove(requestId)?.cancel()
        answeredRequestJobs[requestId] = viewModelScope.launch {
            delay(OPTIMISTIC_ANSWER_TTL_MS)
            clearRuntimeRequestAnswered(requestId)
        }
    }

    private fun clearRuntimeRequestAnswered(requestId: String) {
        answeredRequestJobs.remove(requestId)?.cancel()
        _answeredRuntimeRequestIds.update { it - requestId }
    }

    private fun clearAllAnsweredRuntimeRequests() {
        answeredRequestJobs.values.forEach { it.cancel() }
        answeredRequestJobs.clear()
        _answeredRuntimeRequestIds.value = emptySet()
    }

    /** How long a locally answered question stays hidden before the transcript may offer it again. */
    private val OPTIMISTIC_ANSWER_TTL_MS = 45_000L

    private val _isRpcSession = MutableStateFlow(false)
    val isRpcSession: StateFlow<Boolean> = _isRpcSession.asStateFlow()

    private val _optimisticUserMessages = MutableStateFlow<List<OptimisticUserMessage>>(emptyList())
    val optimisticUserMessages: StateFlow<List<OptimisticUserMessage>> = _optimisticUserMessages.asStateFlow()

    private val _screenLines = MutableStateFlow<List<AnsiLine>>(emptyList())
    val screenLines: StateFlow<List<AnsiLine>> = _screenLines.asStateFlow()

    private val _screenRevision = MutableStateFlow(0L)
    val screenRevision: StateFlow<Long> = _screenRevision.asStateFlow()

    private val _localTyping = MutableStateFlow(false)
    val localTyping: StateFlow<Boolean> = _localTyping.asStateFlow()

    private val _pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<PendingAttachment>> = _pendingAttachments.asStateFlow()

    private val _fetchedMediaPaths = MutableStateFlow<Map<String, String>>(emptyMap())
    val fetchedMediaPaths: StateFlow<Map<String, String>> = _fetchedMediaPaths.asStateFlow()

    private val _loadingMediaIds = MutableStateFlow<Set<String>>(emptySet())
    val loadingMediaIds: StateFlow<Set<String>> = _loadingMediaIds.asStateFlow()

    private val _mediaDownloadProgress = MutableStateFlow<Map<String, Pair<Long, Long>>>(emptyMap())
    val mediaDownloadProgress: StateFlow<Map<String, Pair<Long, Long>>> = _mediaDownloadProgress.asStateFlow()

    private val mediaFetchJobs = mutableMapOf<String, Job>()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _fileSuggestions = MutableStateFlow<List<WorkspaceFileSuggestion>>(emptyList())
    val fileSuggestions: StateFlow<List<WorkspaceFileSuggestion>> = _fileSuggestions.asStateFlow()

    private val _slashCommands = MutableStateFlow<List<SlashCommandSuggestion>>(emptyList())
    val slashCommands: StateFlow<List<SlashCommandSuggestion>> = _slashCommands.asStateFlow()

    private val _availableTools = MutableStateFlow<List<ToolInfo>>(emptyList())
    val availableTools: StateFlow<List<ToolInfo>> = _availableTools.asStateFlow()

    private val _otherSessions = MutableStateFlow<List<SessionEntity>>(emptyList())

    private val _aiTitles = MutableStateFlow<Map<String, String>>(emptyMap())

    // First cached user message per session, used when neither the bridge nor the local AI meta
    // has a title (mux / lease sessions report an empty `Session.title`).
    private val _derivedTitles = MutableStateFlow<Map<String, String>>(emptyMap())

    // The bridge only fills `Session.title` from its own state record, so a mux / lease session
    // without one reaches the handover sheet as "tool · sid" while the session list shows the
    // locally generated smart title. Overlay the cached AI titles the same way BridgeScreen does,
    // then fall back to the first user message.
    val otherSessions: StateFlow<List<SessionEntity>> =
        combine(_otherSessions, _aiTitles, _derivedTitles) { list, ai, derived ->
            list.map { s ->
                val aiTitle = s.convId?.takeIf { it.isNotBlank() && !it.startsWith("_pending_") }
                    ?.let { ai[it] }
                    ?: ai[s.sid]
                val title = aiTitle?.takeIf { it.isNotBlank() }
                    ?: derived[s.sid]?.takeIf { it.isNotBlank() }
                    ?: s.title
                if (title == s.title) s else s.copy(title = title)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _handoverBusy = MutableStateFlow(false)
    val handoverBusy: StateFlow<Boolean> = _handoverBusy.asStateFlow()

    private val _btwState = MutableStateFlow(BtwSheetState())
    val btwState: StateFlow<BtwSheetState> = _btwState.asStateFlow()

    private val _syncingHistory = MutableStateFlow(false)
    val syncingHistory: StateFlow<Boolean> = _syncingHistory.asStateFlow()

    private val _cacheLoaded = MutableStateFlow(false)
    private val _pendingConvAwaiting = MutableStateFlow(false)
    private val _livePtyStreamEnabled = MutableStateFlow(false)

    val transcriptLoadState: StateFlow<TranscriptLoadState> = combine(
        _cacheLoaded,
        connectionState,
        _syncingHistory,
        _pendingConvAwaiting,
        _messages,
    ) { cacheLoaded, conn, syncing, awaitingConv, msgs ->
        when {
            msgs.isNotEmpty() -> TranscriptLoadState.READY
            !cacheLoaded -> TranscriptLoadState.LOADING_CACHE
            conn != ConnectionState.CONNECTED -> TranscriptLoadState.CONNECTING
            syncing || awaitingConv -> TranscriptLoadState.SYNCING
            else -> TranscriptLoadState.READY
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), TranscriptLoadState.LOADING_CACHE)

    private val _loadingOlder = MutableStateFlow(false)
    val loadingOlder: StateFlow<Boolean> = _loadingOlder.asStateFlow()
    private val _historyExhausted = MutableStateFlow(false)

    private val _workspaceContext = MutableStateFlow<WorkspaceContextUi?>(null)
    val workspaceContext: StateFlow<WorkspaceContextUi?> = _workspaceContext.asStateFlow()

    private val _fileBrowser = MutableStateFlow(WorkspaceFileBrowserUi())
    val fileBrowser: StateFlow<WorkspaceFileBrowserUi> = _fileBrowser.asStateFlow()

    private val _fileViewer = MutableStateFlow(WorkspaceFileViewerUi())
    val fileViewer: StateFlow<WorkspaceFileViewerUi> = _fileViewer.asStateFlow()

    private var fileBrowserJob: Job? = null
    private var fileViewerJob: Job? = null

    // One in-flight `list_dir` per directory, plus the order directories were expanded in, so the
    // system back key can unwind them one by one.
    private val dirLoadJobs = mutableMapOf<String, Job>()
    private val expandedDirStack = mutableListOf<String>()

    private val _workspaceContextLoading = MutableStateFlow(false)
    val workspaceContextLoading: StateFlow<Boolean> = _workspaceContextLoading.asStateFlow()

    private val _sessionConfigRefreshing = MutableStateFlow(false)
    val sessionConfigRefreshing: StateFlow<Boolean> = _sessionConfigRefreshing.asStateFlow()
    private var configRefreshJob: Job? = null
    private var configRefreshGen = 0L
    private var pendingConfigRefreshSignal: CompletableDeferred<Unit>? = null

    private val _interruptingTurn = MutableStateFlow(false)
    val interruptingTurn: StateFlow<Boolean> = _interruptingTurn.asStateFlow()
    private var interruptResetJob: Job? = null
    private val _stoppingSession = MutableStateFlow(false)

    private val _turnStartedMs = MutableStateFlow<Long?>(null)
    val turnStartedMs: StateFlow<Long?> = _turnStartedMs.asStateFlow()

    // Wall-clock time of the most recent session event (screen/draft/message/config/
    // request). The execution-pulse UI compares it against now to surface
    // "no events for Xm" — a uniform spinner cannot distinguish alive from stuck.
    private val _lastEventMs = MutableStateFlow(0L)
    val lastEventMs: StateFlow<Long> = _lastEventMs.asStateFlow()

    private val _lastResumeCommand = MutableStateFlow<String?>(null)
    val lastResumeCommand: StateFlow<String?> = _lastResumeCommand.asStateFlow()

    private val _nvimHandover = MutableStateFlow(NvimHandoverState())
    val nvimHandover: StateFlow<NvimHandoverState> = _nvimHandover.asStateFlow()

    private val _smartTitle = MutableStateFlow("")
    val smartTitle: StateFlow<String> = _smartTitle.asStateFlow()

    private val _sessionSummary = MutableStateFlow("")
    val sessionSummary: StateFlow<String> = _sessionSummary.asStateFlow()

    private val _summarySheet = MutableStateFlow(SummarySheetHostState())
    val summarySheet: StateFlow<SummarySheetHostState> = _summarySheet.asStateFlow()

    private var summaryJob: Job? = null

    private var bridgeId: String = ""
    private var sid: String = ""
    private var routeSid: String = ""
    private var tool: String = ""
    private var convId: String = ""
    private var sessionCwd: String = ""
    private var structured: Boolean = true
    private val _activeConvId = MutableStateFlow("")
    val activeConvId: StateFlow<String> = _activeConvId
        .map { if (it.startsWith("_pending_")) "" else it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")
    private var lastPromptMaxSeq: Long = 0L
    private var lastCommittedTurnAssistantText: String? = null
    // Protocol sequencing (see remote.proto SessionEvent.event_seq /
    // StreamingDraft.revision). Reset whenever the subscription is rebuilt, because
    // the bridge counts per subscription generation.
    private var lastEventSeq: Long = 0L
    private var lastDraftRevision: Long = 0L
    private var lastDraftTurnId: String = ""
    private var activeJob: Job? = null
    private var eventsJob: Job? = null
    private var messagesJob: Job? = null
    private var resumeJob: Job? = null
    private var resumeError: String? = null
    private var nvimHandoverJob: Job? = null
    private var fileSearchJob: Job? = null
    private var btwJob: Job? = null
    private var compactingInFlight: Boolean = false
    private var lastPresenceSentMs = 0L
    private var thinkingGuardGen = 0L
    private var pendingThinkingLevel: String? = null
    private var pendingThinkingUntilMs = 0L
    private val incomingMu = Any()
    private val incomingBuffer = ArrayList<dev.ddgrcf.sidekick.proto.v1.Message>()
    private var incomingBufferCid: String = ""
    private var incomingBatchStartMs: Long = 0L
    private var incomingFlushJob: Job? = null
    private val detachedFlushScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private var lastDraftEmitMs: Long = 0L
    private var pendingDraftJob: Job? = null
    private data class PendingDraftArgs(
        val active: Boolean,
        val text: String,
        val thinking: String,
        val status: String,
        val model: String,
    )
    private var pendingDraftArgs: PendingDraftArgs? = null

    private suspend fun awaitResumeReady(): String? {
        resumeJob?.let { job ->
            if (job.isActive) job.join()
        }
        val cur = sid
        if (cur.startsWith("_resume_")) {
            _toast.value = resumeError ?: "会话尚未就绪，请稍候重试"
            return null
        }
        return cur
    }

    private fun applyServerConfig(incoming: SessionConfigUi) {
        val pending = pendingThinkingLevel
        val now = System.currentTimeMillis()
        val adjusted = if (pending != null && now < pendingThinkingUntilMs) {
            if (incoming.thinkingLevel.equals(pending, ignoreCase = true)) {
                pendingThinkingLevel = null
                incoming
            } else {
                incoming.copy(thinkingLevel = pending)
            }
        } else {
            if (pending != null) pendingThinkingLevel = null
            incoming
        }
        _sessionConfig.value = adjusted
        if (adjusted.isRunning && !_streamingDraft.value.active && !compactingInFlight && !isCompactingTail()) {
            val fallbackModel = _messages.value
                .lastOrNull { it.role.contains("ASSISTANT", ignoreCase = true) && !it.model.isNullOrBlank() }
                ?.model
            _streamingDraft.value = reconcileDraftWithRunningConfig(
                current = _streamingDraft.value,
                config = adjusted,
                fallbackModel = fallbackModel,
            )
        }
        updateTurnClockAndContext()
    }

    private fun desiredStreams(structuredHistory: Boolean, livePty: Boolean): List<Stream> = when {
        repo.isRpcSession(bridgeId, sid) -> listOf(Stream.STREAM_MESSAGES)
        structuredHistory && livePty -> listOf(Stream.STREAM_SCREEN, Stream.STREAM_MESSAGES)
        structuredHistory -> listOf(Stream.STREAM_MESSAGES)
        else -> listOf(Stream.STREAM_SCREEN)
    }

    fun setLivePtyStreamEnabled(enabled: Boolean) {
        if (_livePtyStreamEnabled.value == enabled) return
        _livePtyStreamEnabled.value = enabled
        if (bridgeId.isNotBlank() && sid.isNotBlank() && structured) {
            coordinator.setContentDemand(bridgeId, sid, desiredStreams(structured, enabled), convId)
        }
    }

    private fun enqueueIncomingMessage(targetCid: String, msg: dev.ddgrcf.sidekick.proto.v1.Message) {
        synchronized(incomingMu) {
            if (incomingBufferCid.isNotBlank() && incomingBufferCid != targetCid && incomingBuffer.isNotEmpty()) {
                // Re-home instead of saving under the old key: the migrate that follows a
                // conversation switch reads the old partition and clears it, so a batch saved
                // after that migrate was stranded in `_pending_<sid>` and never rendered — the
                // message simply vanished from the transcript.
                ChatTrace.i(
                    "vm.incoming",
                    "re-home ${incomingBuffer.size} buffered msgs ${incomingBufferCid} -> $targetCid " +
                        "seqs=${incomingBuffer.map { it.seq }}",
                )
            }
            val now = System.currentTimeMillis()
            if (incomingBuffer.isEmpty()) {
                incomingBatchStartMs = now
            }
            incomingBufferCid = targetCid
            incomingBuffer.add(msg)
            val elapsed = (now - incomingBatchStartMs).coerceAtLeast(0L)
            val remainingCap = (200L - elapsed).coerceAtLeast(0L)
            if (incomingFlushJob?.isActive != true || elapsed < 200L) {
                incomingFlushJob?.cancel()
                val waitMs = minOf(45L, remainingCap)
                incomingFlushJob = viewModelScope.launch {
                    if (waitMs > 0L) delay(waitMs)
                    flushIncomingBuffer()
                }
            }
        }
    }

    private suspend fun flushIncomingBuffer() {
        val (cid, batch) = synchronized(incomingMu) {
            incomingFlushJob = null
            incomingBatchStartMs = 0L
            if (incomingBuffer.isEmpty()) return
            val c = incomingBufferCid
            val b = incomingBuffer.toList()
            incomingBuffer.clear()
            c to b
        }
        ChatTrace.d("vm.incoming", "flush n=${batch.size} conv=$cid seqs=${batch.map { it.seq }}")
        withContext(NonCancellable) {
            repo.saveIncomingMessages(bridgeId, cid, sid, batch)
        }
    }

    private fun clearIncomingBuffer() {
        synchronized(incomingMu) {
            incomingFlushJob?.cancel()
            incomingFlushJob = null
            incomingBatchStartMs = 0L
            incomingBuffer.clear()
            incomingBufferCid = ""
        }
    }

    private fun flushIncomingBufferDetached() {
        val bid = bridgeId
        val s = sid
        val (cid, batch) = synchronized(incomingMu) {
            incomingFlushJob?.cancel()
            incomingFlushJob = null
            incomingBatchStartMs = 0L
            if (incomingBuffer.isEmpty() || bid.isBlank()) {
                incomingBuffer.clear()
                incomingBufferCid = ""
                return
            }
            val c = incomingBufferCid
            val b = incomingBuffer.toList()
            incomingBuffer.clear()
            c to b
        }
        if (cid.isNotBlank()) {
            detachedFlushScope.launch {
                runCatching { repo.saveIncomingMessages(bid, cid, s, batch) }
            }
        }
    }

    fun attach(
        bridgeId: String,
        sid: String,
        tool: String,
        convId: String,
        structuredHistory: Boolean,
        pendingResume: Boolean = false,
        resumeCwd: String = "",
    ) {
        android.util.Log.i(
            "SidekickAttach",
            "attach bridge=$bridgeId sid=$sid convId='$convId' structured=$structuredHistory pendingResume=$pendingResume " +
                "currentBridge=${this.bridgeId} currentSid=${this.sid} currentConv=${this.convId}",
        )
        if (this.bridgeId == bridgeId && (this.sid == sid || this.routeSid == sid)) {
            if (convId.isNotBlank() && _activeConvId.value.startsWith("_pending_")) {
                android.util.Log.i("SidekickAttach", "attach late-binding convId='$convId' on active sid=$sid")
                ChatTrace.i("vm.attach", "late-bind convId=$convId sid=$sid (was ${_activeConvId.value})")
                this.convId = convId
                _activeConvId.value = convId
                _pendingConvAwaiting.value = false
                if (structuredHistory) {
                    // The subscription cursor is derived from the conversation's cached max seq.
                    // Leaving the demand on the pending/old conversation made the bridge replay
                    // from seq 0 on every reconnect, which is how a previous conversation's tail
                    // showed up inside this one.
                    coordinator.setContentDemand(
                        bridgeId,
                        sid,
                        desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                        convId,
                    )
                    _syncingHistory.value = true
                    viewModelScope.launch {
                        try {
                            runCatching {
                                repo.rebindConversation(bridgeId, sid, "_pending_$sid", convId)
                                repo.fetchMessages(bridgeId, tool, convId, sid = sid)
                            }.onFailure { ChatTrace.w("vm.attach", "late-bind rebind/fetch failed", it) }
                        } finally {
                            _syncingHistory.value = false
                            maybeTriggerSmartTitle()
                        }
                    }
                }
            } else {
                android.util.Log.i("SidekickAttach", "attach EARLY-RETURN (same sid) — convId change ignored")
            }
            return
        }
        nvimHandoverJob?.cancel()
        // Every attach starts fresh collectors. Without cancelling the previous ones they piled
        // up per session switch, each still writing `_messages` for its own conversation, so the
        // transcript could be overwritten by a stale observer.
        eventsJob?.cancel()
        messagesJob?.cancel()
        resumeJob?.cancel()
        resumeJob = null
        resumeError = null
        pendingDraftJob?.cancel()
        pendingDraftJob = null
        pendingDraftArgs = null
        lastDraftEmitMs = 0L
        flushIncomingBufferDetached()
        val previousBridgeId = this.bridgeId
        val previousSid = this.sid
        if (previousBridgeId.isNotBlank() && previousSid.isNotBlank() && (previousBridgeId != bridgeId || previousSid != sid)) {
            dev.ddgrcf.sidekick.nav.ActiveSessionTracker.leave(previousBridgeId, previousSid)
            if (!_nvimHandover.value.active) {
                coordinator.clearContentDemand(previousBridgeId, previousSid)
            }
            _pendingAttachments.value = emptyList()
            mediaFetchJobs.values.forEach { it.cancel() }
            mediaFetchJobs.clear()
            _loadingMediaIds.value = emptySet()
            _mediaDownloadProgress.value = emptyMap()
        }
        this.bridgeId = bridgeId
        this.sid = sid
        this.routeSid = sid
        this.tool = tool
        this.convId = convId
        repo.notifySessionOpened(bridgeId, sid)
        this.sessionCwd = resumeCwd
        this.structured = structuredHistory
        this.lastPromptMaxSeq = 0L
        this.lastEventSeq = 0L
        this.lastDraftRevision = 0L
        this.lastDraftTurnId = ""
        this.lastCommittedTurnAssistantText = null
        // Only wipe the transcript when switching to a different session. Re-attaching the same
        // session (rotation, resume, notification deep link) used to blank the whole conversation
        // and then wait a full relay round trip before anything reappeared; keeping the cached
        // rows makes the screen paint immediately and the network only has to top it up.
        if (previousSid != sid) {
            _messages.value = emptyList()
            _historyExhausted.value = false
            _smartTitle.value = ""
            _sessionSummary.value = ""
            summaryJob?.cancel()
            summaryJob = null
            _summarySheet.value = SummarySheetHostState()
            btwJob?.cancel()
            btwJob = null
            _btwState.value = BtwSheetState()
            compactingInFlight = false
        }
        _optimisticUserMessages.value = emptyList()
        _streamingDraft.value = StreamingMessageState()
        _interactiveDialog.value = null
        _sessionConfig.value = null
        _pendingRuntimeRequests.value = emptyList()
        clearAllAnsweredRuntimeRequests()
        _workspaceContext.value = null
        _workspaceContextLoading.value = false
        configRefreshGen++
        configRefreshJob?.cancel()
        configRefreshJob = null
        pendingConfigRefreshSignal?.cancel()
        pendingConfigRefreshSignal = null
        _sessionConfigRefreshing.value = false
        interruptResetJob?.cancel()
        interruptResetJob = null
        _interruptingTurn.value = false
        _stoppingSession.value = false
        fileBrowserJob?.cancel()
        fileViewerJob?.cancel()
        dirLoadJobs.values.forEach { it.cancel() }
        dirLoadJobs.clear()
        expandedDirStack.clear()
        _fileBrowser.value = WorkspaceFileBrowserUi()
        _fileViewer.value = WorkspaceFileViewerUi()
        _turnStartedMs.value = null
        _lastEventMs.value = 0L
        _lastResumeCommand.value = null
        _nvimHandover.value = NvimHandoverState()
        _isRpcSession.value = repo.isRpcSession(bridgeId, sid)
        _cacheLoaded.value = false
        _livePtyStreamEnabled.value = false
        clearIncomingBuffer()
        thinkingGuardGen++
        pendingThinkingLevel = null
        pendingThinkingUntilMs = 0L
        _syncingHistory.value = structuredHistory && convId.isNotBlank()
        _pendingConvAwaiting.value = structuredHistory && convId.isBlank()
        _activeConvId.value = convId.ifBlank { "_pending_$sid" }
        android.util.Log.i("SidekickAttach", "initial _activeConvId='${_activeConvId.value}'")
        _slashCommands.value = coreBuiltinSlashCommands(tool)

        val cachedTools = repo.cachedTools(bridgeId)
        if (cachedTools != null) {
            _availableTools.value = cachedTools
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val resolvedConvId = convId.ifBlank {
                repo.getCachedSession(bridgeId, sid)?.convId.orEmpty()
            }
            if (resolvedConvId.isNotBlank() && this@SessionViewModel.convId != resolvedConvId) {
                this@SessionViewModel.convId = resolvedConvId
                _activeConvId.value = resolvedConvId
                _pendingConvAwaiting.value = false
                if (structuredHistory) {
                    _syncingHistory.value = true
                }
            }

            if (cachedTools == null) {
                launch {
                    runCatching { repo.hello(bridgeId) }
                        .onSuccess { (toolsList, _) -> _availableTools.value = toolsList }
                        .onFailure { e ->
                            // A bridge without chat identity is refused, not worked around:
                            // the subscription coordinator will refuse to subscribe too, and
                            // the user must see why the session stays empty.
                            ChatTrace.e("vm.attach", "hello failed: ${e.message}")
                            _toast.value = e.message ?: "连接工作站失败"
                        }
                }
            }
            launch {
                localAi.observeMetaByBridge(bridgeId).collect { byKey ->
                    _aiTitles.value = byKey.mapNotNull { (key, meta) ->
                        meta.smartTitle.trim().takeIf { it.isNotEmpty() }?.let { key to it }
                    }.toMap()
                }
            }
            launch {
                _otherSessions.collect { list ->
                    val missing = list.filter { s ->
                        s.title.isNullOrBlank() &&
                            _aiTitles.value[s.convId].isNullOrBlank() &&
                            _aiTitles.value[s.sid].isNullOrBlank() &&
                            !_derivedTitles.value.containsKey(s.sid)
                    }
                    if (missing.isEmpty()) return@collect
                    val fetched = missing.mapNotNull { s ->
                        val text = runCatching {
                            repo.firstUserText(bridgeId, s.convId.orEmpty(), s.sid)
                        }.getOrDefault("")
                        text.takeIf { it.isNotBlank() }?.let { s.sid to it.take(40) }
                    }
                    if (fetched.isNotEmpty()) {
                        _derivedTitles.value = _derivedTitles.value + fetched
                    }
                }
            }
            launch {
                repo.observeSessions(bridgeId).collect { list ->
                    _otherSessions.value = list.filter { it.live && it.sid != sid }
                    val self = list.firstOrNull { it.sid == sid }
                    self?.cwd?.takeIf { it.isNotBlank() }?.let { cwd ->
                        sessionCwd = cwd
                    }
                    // Route parameters can carry no conversation id (history rows resolve
                    // theirs before navigation, but deep links and resumed sessions may not).
                    // Without this the screen would sit on the empty `_pending_<sid>` Room
                    // partition and show a blank conversation for a session that has history:
                    // `SessionEvent.updated` — the only other source of the real id — is sent
                    // when a conversation is created, not when an existing one is opened.
                    val knownConv = self?.convId?.takeIf { it.isNotBlank() }
                    if (knownConv != null && _activeConvId.value.startsWith("_pending_")) {
                        val prevPending = _activeConvId.value
                        ChatTrace.i("vm.conv", "list_sessions resolved conv=$knownConv sid=$sid (was $prevPending)")
                        this@SessionViewModel.convId = knownConv
                        _activeConvId.value = knownConv
                        _pendingConvAwaiting.value = false
                        // Keep the subscription cursor on the conversation the screen now shows.
                        coordinator.setContentDemand(
                            bridgeId,
                            sid,
                            desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                            knownConv,
                        )
                        _syncingHistory.value = true
                        launch {
                            try {
                                runCatching {
                                    // Re-home the rows cached under the pending key so the switch to the
                                    // real conversation does not blank the screen for a frame.
                                    repo.rebindConversation(bridgeId, sid, prevPending, knownConv)
                                    repo.fetchMessages(bridgeId, tool, knownConv, sid = sid)
                                }.onFailure {
                                    ChatTrace.w("vm.conv", "late conv rebind/fetch failed", it)
                                }
                            } finally {
                                _syncingHistory.value = false
                                maybeTriggerSmartTitle()
                            }
                        }
                    }
                }
            }
            if (structuredHistory) {
                launch {
                    _activeConvId
                        .flatMapLatest { cid ->
                            val cleanCid = if (cid.startsWith("_pending_")) "" else cid
                            localAi.observeMetaForSession(bridgeId, cleanCid, sid)
                        }
                        .collect { meta ->
                            _smartTitle.value = meta?.smartTitle.orEmpty()
                            _sessionSummary.value = meta?.summaryMarkdown.orEmpty()
                        }
                }
            messagesJob = launch {
                _activeConvId
                    .flatMapLatest { cid ->
                        // A resumed or mux-owned session often has no conversation id yet: the
                        // route carries the session id only, and `list_sessions` fills convId in
                        // later. Reading the sid partition shows the cached transcript now
                        // instead of an empty `_pending_` page until that round trip lands.
                        if (cid.startsWith("_pending_")) {
                            ChatTrace.i("vm.observe", "watch by sid (pending) sid=$sid")
                            repo.observeMessagesBySid(bridgeId, sid)
                        } else {
                            ChatTrace.i("vm.observe", "watch by conv sid=$sid conv=$cid")
                            repo.observeMessages(bridgeId, cid)
                        }
                    }
                    .collect { msgs ->
                        // A throw inside this collector used to kill the Room subscription for the
                        // rest of the screen's life: rows kept arriving in the database while the
                        // transcript froze, and only re-entering the session (fresh collector)
                        // showed them again.
                        try {
                            _cacheLoaded.value = true
                            _messages.value = msgs
                            reconcileStreamingWithMessages(msgs)
                            maybeTriggerSmartTitle(msgs)
                        } catch (c: kotlinx.coroutines.CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            ChatTrace.e("vm.observe", "transcript observer crashed sid=$sid", t)
                        }
                    }
            }
            } else {
                _cacheLoaded.value = true
            }
            eventsJob = launch {
                // A re-subscribe (reconnect, bridge restart, conversation switch) starts a new
                // generation on the bridge: event_seq and draft revisions restart from the
                // beginning. Keeping the old baselines made every event of the new generation
                // look stale, so the screen froze until the counter passed the old high-water
                // mark — and only re-entering the session reset it.
                launch {
                    coordinator.established.collect { est ->
                        if (est.bridgeId != bridgeId || est.sid != this@SessionViewModel.sid) return@collect
                        if (lastEventSeq == 0L && lastDraftRevision == 0L && lastDraftTurnId.isEmpty()) return@collect
                        ChatTrace.i(
                            "vm.sub",
                            "subscription (re)established conv=${est.convId} streams=${est.streams}; " +
                                "resetting baselines (eventSeq=$lastEventSeq draftRev=$lastDraftRevision)",
                        )
                        lastEventSeq = 0L
                        lastDraftRevision = 0L
                        lastDraftTurnId = ""
                        resyncAfterGap()
                    }
                }
                repo.events.collect { ev ->
                  try {
                    if (ev.bridgeId != bridgeId) return@collect
                    val activeSid = this@SessionViewModel.sid
                    ev.frame.presence?.let { p ->
                        if (p.session_id == activeSid && p.source == PresenceSource.PRESENCE_SOURCE_LOCAL) {
                            _localTyping.value = p.typing
                        }
                    }
                    val se = ev.frame.event ?: return@collect
                    if (se.session_id != activeSid) {
                        ChatTrace.d("vm.event", "drop event for other sid=${se.session_id} (active=$activeSid)")
                        return@collect
                    }
                    _lastEventMs.value = System.currentTimeMillis()
                    // event_seq is monotonic per (peer, session) and survives re-subscribe on
                    // the bridge, so a lower value is a stale frame from an older generation
                    // and is dropped. A gap means frames were lost: resync the transcript.
                    val evSeq = se.event_seq
                    if (evSeq <= 0L) {
                        ChatTrace.e("vm.event", "drop unstamped event (event_seq=0) sid=$activeSid")
                        return@collect
                    }
                    if (evSeq <= lastEventSeq) {
                        ChatTrace.w(
                            "vm.event",
                            "drop stale event seq=$evSeq (last=$lastEventSeq) sid=$activeSid",
                        )
                        return@collect
                    }
                    if (evSeq > lastEventSeq + 1) {
                        ChatTrace.w(
                            "vm.event",
                            "event gap: $lastEventSeq -> $evSeq sid=$activeSid; resyncing transcript",
                        )
                        resyncAfterGap()
                    }
                    lastEventSeq = evSeq
                    ChatTrace.d(
                        "vm.event",
                        "event sid=${se.session_id} conv=${_activeConvId.value} seq=$evSeq " +
                            "message=${se.message?.seq} draft=${se.draft?.active} screen=${se.screen?.revision} " +
                            "updated=${se.updated?.conversation?.id} reset=${se.reset}",
                    )
                    when {
                        se.screen != null -> {
                            val scr = se.screen!!
                            _screenRevision.value = scr.revision
                            _screenLines.value = AnsiParser.parse(scr.ansi.utf8())
                        }
                        se.updated != null -> {
                            repo.updateSession(bridgeId, se.updated!!)
                            if (structuredHistory) {
                                val updatedCid = se.updated!!.conversation?.id.orEmpty()
                                if (updatedCid.isNotBlank() && this@SessionViewModel.convId != updatedCid) {
                                    flushIncomingBuffer()
                                    val prevCid = _activeConvId.value
                                    ChatTrace.i(
                                        "vm.conv",
                                        "updated event conv $prevCid -> $updatedCid sid=$sid",
                                    )
                                    this@SessionViewModel.convId = updatedCid
                                    _pendingConvAwaiting.value = false
                                    if (prevCid.startsWith("_pending_") && prevCid != updatedCid) {
                                        repo.migratePendingConvMessages(bridgeId, prevCid, updatedCid)
                                    }
                                    android.util.Log.i("SidekickAttach", "updated event: convId '$prevCid' -> '$updatedCid'")
                                    _activeConvId.value = updatedCid
                                    // Same cursor rule as the other late-binding paths: the
                                    // subscription must resume from the new conversation's seq.
                                    coordinator.setContentDemand(
                                        bridgeId,
                                        sid,
                                        desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                                        updatedCid,
                                    )
                                    _syncingHistory.value = true
                                    launch {
                                        try {
                                            runCatching { repo.fetchMessages(bridgeId, tool, updatedCid, sid = sid) }
                                                .onFailure { ChatTrace.w("vm.conv", "updated fetchMessages failed", it) }
                                        } finally {
                                            _syncingHistory.value = false
                                            maybeTriggerSmartTitle()
                                        }
                                    }
                                }
                            }
                        }
                        se.draft != null && structuredHistory -> {
                            val d = se.draft!!
                            ChatTrace.d(
                                "vm.draft",
                                "draft active=${d.active} textLen=${d.text.length} thinkLen=${d.thinking.length} " +
                                    "status='${d.status}' model='${d.model}' turn='${d.turn_id}' rev=${d.revision} " +
                                    "conv=${_activeConvId.value}",
                            )
                            if (d.turn_id.isBlank() || d.revision <= 0L) {
                                ChatTrace.e(
                                    "vm.draft",
                                    "drop unstamped draft (turn='${d.turn_id}' rev=${d.revision}) sid=$activeSid",
                                )
                                return@collect
                            }
                            if (d.turn_id != lastDraftTurnId) {
                                // New turn: revisions restart at 1.
                                lastDraftTurnId = d.turn_id
                                lastDraftRevision = 0L
                            }
                            if (d.revision <= lastDraftRevision) {
                                ChatTrace.w(
                                    "vm.draft",
                                    "drop stale draft rev=${d.revision} (last=$lastDraftRevision) " +
                                        "turn='${d.turn_id}' textLen=${d.text.length}",
                                )
                                return@collect
                            }
                            lastDraftRevision = d.revision
                            // A draft stamped with an older turn belongs to a prompt that
                            // has already been answered; applying it re-opens a streaming
                            // bubble under committed text. turn_id is the seq of the user
                            // message that started the turn.
                            val turnSeq = d.turn_id.toLongOrNull()
                            if (turnSeq != null && turnSeq > 0) {
                                val latestUserSeq = _messages.value
                                    .filter { it.role.contains("USER", ignoreCase = true) }
                                    .maxOfOrNull { it.seq } ?: 0L
                                if (turnSeq < latestUserSeq) {
                                    ChatTrace.w(
                                        "vm.draft",
                                        "drop draft from turn $turnSeq (latest user seq=$latestUserSeq) " +
                                            "textLen=${d.text.length} status='${d.status}'",
                                    )
                                    return@collect
                                }
                            }
                            onStreamingDraftEvent(d.active, d.text, d.thinking, d.status, d.model)
                        }
                        se.config_updated != null -> {
                            val cfg = se.config_updated!!.toUi()
                            if (!cfg.isRunning) {
                                compactingInFlight = false
                            }
                            applyServerConfig(cfg)
                            pendingConfigRefreshSignal?.complete(Unit)
                            if (cfg.isRunning || cfg.model.isNotBlank()) {
                                _pendingConvAwaiting.value = false
                            }
                            // A config push that still says "not running" can arrive while the prompt
                            // is in flight: the phone inserted its bubble optimistically, the bridge
                            // has not received the RPC yet, so its last known state is idle. Clearing
                            // the draft here erased the just-created header and left the user staring
                            // at an empty list until the model produced its first token. An
                            // unconfirmed optimistic prompt means "send not acknowledged yet", which
                            // is exactly the window this guard must not touch.
                            val sendInFlight = _optimisticUserMessages.value.isNotEmpty()
                            if (!cfg.isRunning && _streamingDraft.value.active && !sendInFlight) {
                                _streamingDraft.value = _streamingDraft.value.copy(active = false, text = "", thinking = "", status = "")
                            }
                            updateTurnClockAndContext()
                        }
                        se.runtime_request != null -> {
                            val req = se.runtime_request!!
                            if (req.resolved) {
                                _pendingRuntimeRequests.value = _pendingRuntimeRequests.value.filterNot { it.requestId == req.request_id }
                                clearRuntimeRequestAnswered(req.request_id)
                            } else {
                                val mapped = req.toUi()
                                _pendingRuntimeRequests.value = _pendingRuntimeRequests.value.filterNot { it.requestId == mapped.requestId } + mapped
                            }
                        }
                        se.dialog != null && structuredHistory -> {
                            val dlg = se.dialog!!
                            _interactiveDialog.value = if (dlg.open_) {
                                InteractiveDialogState(
                                    open = true,
                                    kind = dlg.kind.ifBlank { "select" },
                                    title = dlg.title,
                                    subtitle = dlg.subtitle,
                                    query = dlg.query,
                                    options = dlg.options.map { o ->
                                        InteractiveDialogOptionUi(
                                            label = o.label,
                                            description = o.description,
                                            selected = o.selected,
                                            current = o.current,
                                        )
                                    },
                                    selectedIndex = dlg.selected_index,
                                    hint = dlg.hint,
                                    searchable = dlg.searchable,
                                )
                            } else {
                                null
                            }
                        }
                        se.message != null && structuredHistory -> {
                            _pendingConvAwaiting.value = false
                            val msg = se.message!!
                            val sysEvents = msg.parts.mapNotNull { it.system_event }
                            if (sysEvents.any { it.kind == "compact_started" }) {
                                compactingInFlight = true
                                val draft = _streamingDraft.value
                                if (draft.active && draft.text.isBlank() && draft.thinking.isBlank()) {
                                    _streamingDraft.value = StreamingMessageState()
                                }
                            } else if (sysEvents.any { it.kind == "compact_completed" || it.kind == "compact_failed" }) {
                                compactingInFlight = false
                            }
                            val targetCid = _activeConvId.value.ifBlank { "_pending_$sid" }
                            ChatTrace.i(
                                "vm.event",
                                "message seq=${msg.seq} id='${msg.id}' role=${msg.role.name} " +
                                    "parts=${msg.parts.size} createdMs=${msg.created_unix_ms} " +
                                    "model='${msg.model}' msgConv='${msg.conversation_id}' -> conv=$targetCid sid=$sid",
                            )
                            val msgConv = msg.conversation_id
                            if (msgConv.isBlank()) {
                                ChatTrace.e(
                                    "vm.event",
                                    "drop unstamped message seq=${msg.seq} role=${msg.role.name} sid=$sid",
                                )
                                return@collect
                            }
                            // While a conversation switch is in flight the ids legitimately
                            // disagree, so only a settled screen enforces the match — and then
                            // a mismatch is a message from another transcript.
                            val settled = !targetCid.startsWith("_pending_") &&
                                targetCid.isNotBlank() &&
                                !_syncingHistory.value &&
                                !_pendingConvAwaiting.value
                            if (settled && msgConv != targetCid) {
                                ChatTrace.w(
                                    "vm.event",
                                    "drop message seq=${msg.seq} role=${msg.role.name} from conv=$msgConv " +
                                        "while showing conv=$targetCid sid=$sid",
                                )
                                return@collect
                            }
                            if (msgConv.isNotBlank() && targetCid.startsWith("_pending_")) {
                                ChatTrace.i(
                                    "vm.event",
                                    "message seq=${msg.seq} carries conv=$msgConv while pending; " +
                                        "updated event should rebind sid=$sid",
                                )
                            }
                            if (targetCid.startsWith("_pending_")) {
                                viewModelScope.launch {
                                    val convs = runCatching { repo.convIdsForSid(bridgeId, sid) }.getOrDefault(emptyList())
                                    if (convs.size > 1) {
                                        ChatTrace.w(
                                            "vm.event",
                                            "message seq=${msg.seq} routed to pending conv while sid=$sid spans $convs",
                                        )
                                    }
                                }
                            }
                            enqueueIncomingMessage(targetCid, msg)
                        }
                        se.reset == true && structuredHistory -> {
                            clearIncomingBuffer()
                            // The bridge keeps counting event_seq across a reset but starts a
                            // fresh turn, so the draft revision baseline resets with it.
                            lastDraftTurnId = ""
                            lastDraftRevision = 0L
                            val realCid = this@SessionViewModel.convId
                            if (realCid.isNotBlank()) {
                                repo.resetMessages(bridgeId, realCid)
                                _toast.value = "历史已刷新"
                                _syncingHistory.value = true
                                try {
                                    runCatching { repo.fetchMessages(bridgeId, tool, realCid, sid = sid) }
                                        .onFailure { android.util.Log.w("SidekickAttach", "reset fetchMessages failed", it) }
                                } finally {
                                    _syncingHistory.value = false
                                    maybeTriggerSmartTitle()
                                }
                            }
                        }
                        se.closed != null -> {
                            compactingInFlight = false
                            _streamingDraft.value = StreamingMessageState()
                            _interactiveDialog.value = null
                            _pendingRuntimeRequests.value = emptyList()
                            clearAllAnsweredRuntimeRequests()
                            updateTurnClockAndContext()
                            _toast.value = "会话已关闭"
                        }
                    }
                  } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                  } catch (t: Throwable) {
                    // One bad frame must not silence the whole session: the collector used to die
                    // here, so every later event was dropped until the user re-entered the screen.
                    // The event_seq baseline already moved, so pull the transcript tail to recover
                    // whatever this frame was carrying.
                    ChatTrace.e("vm.event", "event handler crashed sid=$sid seq=$lastEventSeq", t)
                    resyncAfterGap()
                  }
                }
            }

            if (pendingResume && convId.isNotBlank()) {
                // Optimistically paint the Room cache first while startSession resumes in the background.
                resumeJob = launch {
                    val res = runCatching {
                        repo.startSession(bridgeId, tool, resumeCwd, convId, attachExisting = true)
                    }
                    val sess = res.getOrNull()
                    if (sess == null) {
                        val msg = res.exceptionOrNull()?.message ?: "恢复会话失败"
                        resumeError = msg
                        _toast.value = msg
                        return@launch
                    }
                    this@SessionViewModel.sid = sess.id
                    _isRpcSession.value = repo.isRpcSession(bridgeId, sess.id)
                    dev.ddgrcf.sidekick.nav.ActiveSessionTracker.enter(bridgeId, sess.id)
                    coordinator.setContentDemand(
                        bridgeId,
                        sess.id,
                        desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                        resolvedConvId,
                    )
                    launch { refreshCommands() }
                    refreshWorkspaceContext(includeDiff = false)
                    runCatching { repo.getSessionConfig(bridgeId, sess.id) }.getOrNull()?.let { cfg ->
                        val ui = cfg.toUi()
                        applyServerConfig(ui)
                        if (ui.supportedRuntimeModes.isNotEmpty()) {
                            _isRpcSession.value = true
                        }
                    }
                }
                if (structuredHistory && resolvedConvId.isNotBlank()) {
                    launch {
                        _syncingHistory.value = true
                        val reset = try {
                            runCatching { repo.fetchMessages(bridgeId, tool, resolvedConvId, sid = this@SessionViewModel.sid) }
                                .onFailure { android.util.Log.w("SidekickAttach", "fetchMessages failed", it) }
                                .getOrDefault(false)
                        } finally {
                            _syncingHistory.value = false
                            maybeTriggerSmartTitle()
                        }
                        if (reset) _toast.value = "历史已刷新"
                    }
                }
            } else if (structuredHistory && resolvedConvId.isNotBlank()) {
                val hasCached = repo.hasCachedMessages(bridgeId, resolvedConvId)
                if (hasCached) {
                    coordinator.setContentDemand(
                        bridgeId,
                        sid,
                        desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                        resolvedConvId,
                    )
                }
                launch {
                    _syncingHistory.value = true
                    val reset = try {
                        runCatching { repo.fetchMessages(bridgeId, tool, resolvedConvId, sid = sid) }
                            .onFailure { android.util.Log.w("SidekickAttach", "fetchMessages failed", it) }
                            .getOrDefault(false)
                    } finally {
                        _syncingHistory.value = false
                        maybeTriggerSmartTitle()
                    }
                    if (reset) {
                        _toast.value = "历史已刷新"
                    }
                    if (!hasCached) {
                        coordinator.setContentDemand(
                            bridgeId,
                            sid,
                            desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                            resolvedConvId,
                        )
                    }
                }
                launch { refreshCommands() }
                launch { refreshWorkspaceContext(includeDiff = false) }
            } else {
                coordinator.setContentDemand(
                    bridgeId,
                    sid,
                    desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                    resolvedConvId,
                )
                if (structuredHistory) {
                    launch {
                        delay(3_500L)
                        _pendingConvAwaiting.value = false
                    }
                }
                launch { refreshCommands() }
                launch { refreshWorkspaceContext(includeDiff = false) }
            }

            if (!pendingResume) {
                dev.ddgrcf.sidekick.nav.ActiveSessionTracker.enter(bridgeId, sid)
            }
            launch {
                var hadConnectedOnce = false
                repo.connectionState.collect { state ->
                    if (state == ConnectionState.CONNECTED) {
                        val activeSid = this@SessionViewModel.sid
                        if (activeSid.startsWith("_resume_")) {
                            hadConnectedOnce = true
                            return@collect
                        }
                        val currentCid = this@SessionViewModel.convId
                        runCatching { repo.getSessionConfig(bridgeId, activeSid) }.getOrNull()?.let { cfg ->
                            val ui = cfg.toUi()
                            applyServerConfig(ui)
                            if (ui.supportedRuntimeModes.isNotEmpty()) {
                                _isRpcSession.value = true
                            }
                        }
                        if (hadConnectedOnce) {
                            refreshWorkspaceContext(includeDiff = false)
                            if (structuredHistory && currentCid.isNotBlank()) {
                                _syncingHistory.value = true
                                try {
                                    runCatching { repo.fetchMessages(bridgeId, tool, currentCid, sid = activeSid) }
                                } finally {
                                    _syncingHistory.value = false
                                    maybeTriggerSmartTitle()
                                }
                            }
                        }
                        hadConnectedOnce = true
                    }
                }
            }
        }
    }

    fun decodeParts(partsJson: String): List<UiPart> = repo.decodeParts(partsJson)

    private fun guardHandedOff(): Boolean {
        val ho = _nvimHandover.value
        if (!ho.active) return false
        _toast.value = if (ho.switching) {
            "正在切换至本地 Neovim 同步会话…"
        } else {
            "会话已移交至本地 Neovim，请点「切回手机接管」或返回列表"
        }
        return true
    }

    fun sendInput(text: String, submit: Boolean) {
        if (bridgeId.isBlank() || sid.isBlank()) return
        if (guardHandedOff()) return
        val normalized = if (submit) {
            val trimmed = text.trim()
            if (trimmed.startsWith("/") && !trimmed.any { it.isWhitespace() }) trimmed else text
        } else {
            text
        }
        if (submit && normalized.isNotBlank()) {
            val pendingApproval = _pendingRuntimeRequests.value.firstOrNull { it.kind == RuntimeRequestKindUi.APPROVAL }
            if (pendingApproval != null) {
                respondApproval(pendingApproval.requestId, "decline", normalized)
                return
            }
            val pendingUserInput = _pendingRuntimeRequests.value.firstOrNull { it.kind == RuntimeRequestKindUi.USER_INPUT }
            if (pendingUserInput != null) {
                val qid = pendingUserInput.questions.firstOrNull()?.id ?: pendingUserInput.requestId
                respondUserInput(
                    pendingUserInput.requestId,
                    listOf(RuntimeAnswerInput(questionId = qid, customText = normalized.trim())),
                    cancelled = false,
                )
                return
            }
        }
        val optId = enqueueOptimisticTurnIfSubmitted(normalized, submit)
        ChatTrace.i(
            "vm.send",
            "sendInput submit=$submit sid=$sid conv=${_activeConvId.value} " +
                "text='${ChatTrace.preview(normalized)}' optId=$optId",
        )
        viewModelScope.launch {
            val targetSid = awaitResumeReady()
            if (targetSid == null) {
                rollbackOptimisticTurn(optId)
                return@launch
            }
            runCatching { repo.sendInput(bridgeId, targetSid, normalized, submit) }
                .onFailure {
                    rollbackOptimisticTurn(optId)
                    _toast.value = it.message ?: "发送失败"
                }
        }
    }

    fun addAttachment(att: PendingAttachment) {
        _pendingAttachments.value = _pendingAttachments.value + att
    }

    fun removeAttachment(id: String) {
        _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == id }
    }

    /**
     * Loads one older page into the cache. Called when the reader scrolls to the top of a long
     * transcript; the screen only ever held the tail page before this.
     */
    fun loadOlderMessages() {
        val cid = _activeConvId.value
        if (cid.startsWith("_pending_") || bridgeId.isBlank() || cid.isBlank()) return
        if (_loadingOlder.value || _historyExhausted.value) return
        _loadingOlder.value = true
        viewModelScope.launch {
            runCatching { repo.fetchOlderMessages(bridgeId, tool, cid, sid = sid) }
                .onSuccess { added ->
                    // Stop asking only when the provider actually confirmed there is nothing
                    // left to send; transient RPC/network failures must remain retryable.
                    if (!added) _historyExhausted.value = true
                }
                .onFailure { _toast.value = it.message ?: "加载更早消息失败" }
            _loadingOlder.value = false
        }
    }

    fun sendWithAttachments(text: String, submit: Boolean) {
        if (guardHandedOff()) return
        val atts = _pendingAttachments.value
        if (atts.isEmpty()) {
            sendInput(text, submit)
            return
        }
        val currentBridgeId = bridgeId
        val currentSid = sid
        if (currentBridgeId.isBlank() || currentSid.isBlank()) {
            _toast.value = "当前会话未连接，无法上传附件"
            return
        }
        viewModelScope.launch {
            val resolvedSid = awaitResumeReady() ?: return@launch
            _toast.value = "正在加密上传 ${atts.size} 个附件…"
            val uploadedResults = coroutineScope {
                atts.map { att ->
                    async {
                        val cached = att.uploadedRelPath
                        if (!cached.isNullOrBlank()) {
                            return@async att to Result.success(cached)
                        }
                        val res = runCatching {
                            repo.uploadMedia(
                                bridgeId = currentBridgeId,
                                sid = resolvedSid,
                                kind = att.kind.name.lowercase(),
                                mimeType = att.mimeType,
                                filename = att.name,
                                uriString = att.uri,
                            )
                        }
                        res.getOrNull()?.let { relPath ->
                            _pendingAttachments.update { list ->
                                list.map { cur -> if (cur.id == att.id) cur.copy(uploadedRelPath = relPath) else cur }
                            }
                        }
                        att to res
                    }
                }.awaitAll()
            }
            val firstFailure = uploadedResults.firstOrNull { it.second.isFailure }
            if (firstFailure != null) {
                val err = firstFailure.second.exceptionOrNull()
                _toast.value = "附件上传失败 (${firstFailure.first.name}): ${err?.message ?: "未知错误"}"
                return@launch
            }
            val uploadedPaths = uploadedResults.mapNotNull { it.second.getOrNull() }
            val refs = uploadedPaths.joinToString("\n") { "@$it" }
            val payload = listOf(text.trim(), refs).filter { it.isNotBlank() }.joinToString("\n")
            if (payload.isNotBlank()) {
                val optId = enqueueOptimisticTurnIfSubmitted(text.trim().ifBlank { payload }, submit)
                runCatching { repo.sendInput(currentBridgeId, resolvedSid, payload, submit) }
                    .onFailure { err ->
                        rollbackOptimisticTurn(optId)
                        _toast.value = "附件已上传，但发送指令失败（附件已保留，可重试）: ${err.message ?: err}"
                        return@launch
                    }
            }
            val uploadedIds = atts.mapTo(HashSet()) { it.id }
            _pendingAttachments.update { list -> list.filterNot { it.id in uploadedIds } }
            _toast.value = "已加密上传 ${uploadedPaths.size} 个附件"
        }
    }

    private fun isInteractiveSlashCommand(text: String): Boolean {
        val trimmed = text.trim()
        if (!trimmed.startsWith("/")) return false
        val cmd = trimmed.substringBefore(' ').lowercase()
        return cmd in setOf(
            "/model", "/models", "/thinking", "/settings", "/config", "/theme",
            "/resume", "/session", "/sessions", "/tree", "/login", "/logout",
            "/permissions", "/approvals", "/mcp", "/skills", "/agents",
            "/help", "/clear", "/compact", "/btw", "/status", "/cost", "/fork", "/quit", "/exit",
        )
    }

    private fun enqueueOptimisticTurnIfSubmitted(text: String, submit: Boolean): String? {
        if (!submit || !structured || text.isBlank() || isInteractiveSlashCommand(text)) return null
        val afterSeq = maxOf(lastPromptMaxSeq, _messages.value.maxOfOrNull { it.seq } ?: 0L)
        lastPromptMaxSeq = afterSeq
        lastCommittedTurnAssistantText = null
        val optId = UUID.randomUUID().toString()
        _optimisticUserMessages.value = _optimisticUserMessages.value + OptimisticUserMessage(
            id = optId,
            text = text.trim(),
            afterSeq = afterSeq,
        )
        ChatTrace.i(
            "vm.optimistic",
            "enqueue '${ChatTrace.preview(text)}' afterSeq=$afterSeq pending=${_optimisticUserMessages.value.size} " +
                "sid=$sid conv=${_activeConvId.value}",
        )
        val curDraft = _streamingDraft.value
        val speakerModel = curDraft.model
            ?: _messages.value
                .lastOrNull { it.role.contains("ASSISTANT", ignoreCase = true) && !it.model.isNullOrBlank() }
                ?.model
        _streamingDraft.value = if (curDraft.active) {
            curDraft.copy(
                active = true,
                status = "已插队引导…",
                model = speakerModel,
            )
        } else {
            // First send: the bridge has not answered yet, so nothing has set a status. Leaving it
            // blank rendered a header with a spinner and an empty body for the whole prefill wait.
            StreamingMessageState(active = true, text = "", status = "思考中…", model = speakerModel)
        }
        return optId
    }

    private fun rollbackOptimisticTurn(optId: String?) {
        if (optId == null) return
        val remaining = _optimisticUserMessages.value.filterNot { it.id == optId }
        ChatTrace.w(
            "vm.optimistic",
            "rollback id=$optId pending=${_optimisticUserMessages.value.size} -> ${remaining.size}",
        )
        _optimisticUserMessages.value = remaining
        if (remaining.isEmpty() && _streamingDraft.value.text.isBlank()) {
            _streamingDraft.value = StreamingMessageState()
        }
    }

    private fun isCompactingTail(): Boolean {
        val tail = _messages.value.lastOrNull() ?: return false
        return repo.decodeParts(tail.partsJson)
            .any { it is UiPart.SystemEvent && it.kind == "compact_started" }
    }

    fun openBtwSheet(quote: QuotedMessage? = null, autoSubmitQuestion: String? = null) {
        val autoQ = autoSubmitQuestion?.trim().orEmpty()
        _btwState.update { cur ->
            cur.copy(
                visible = true,
                pendingQuote = if (autoQ.isEmpty() && quote != null) quote else cur.pendingQuote,
            )
        }
        if (autoQ.isNotEmpty()) {
            if (_btwState.value.isBusy) {
                _toast.value = "上一条旁白仍在生成中，请稍候"
                return
            }
            sendBtwQuestionInternal(autoQ, explicitQuote = quote, clearPendingQuote = false)
        }
    }

    fun dismissBtwSheet() {
        _btwState.update { it.copy(visible = false) }
    }

    fun clearBtwQuote() {
        _btwState.update { it.copy(pendingQuote = null) }
    }

    fun clearBtwHistory() {
        btwJob?.cancel()
        btwJob = null
        _btwState.update { it.copy(turns = emptyList(), pendingQuote = null) }
    }

    fun cancelBtwQuery() {
        btwJob?.cancel()
        btwJob = null
        _btwState.update { cur ->
            cur.copy(
                turns = cur.turns.map { t ->
                    if (t.isLoading) t.copy(isLoading = false, error = "已取消") else t
                },
            )
        }
    }

    fun sendBtwQuestion(rawQuestion: String) {
        sendBtwQuestionInternal(rawQuestion, explicitQuote = null, clearPendingQuote = true)
    }

    fun retryBtwTurn(turnId: String) {
        if (_btwState.value.isBusy) return
        val target = _btwState.value.turns.firstOrNull { it.id == turnId } ?: return
        _btwState.update { cur ->
            cur.copy(turns = cur.turns.filterNot { it.id == turnId })
        }
        val quote = if (target.quoteExcerpt.isNotBlank()) {
            QuotedMessage(target.quoteAuthor.ifBlank { "对话" }, target.quoteExcerpt)
        } else {
            null
        }
        sendBtwQuestionInternal(target.question, explicitQuote = quote, clearPendingQuote = false)
    }

    private fun sendBtwQuestionInternal(
        rawQuestion: String,
        explicitQuote: QuotedMessage?,
        clearPendingQuote: Boolean,
    ) {
        val question = rawQuestion.trim()
        if (question.isEmpty() || _btwState.value.isBusy) return
        val bid = bridgeId
        if (bid.isBlank()) {
            _toast.value = "当前未连接到桥接主机"
            return
        }
        val quote = explicitQuote ?: if (clearPendingQuote) _btwState.value.pendingQuote else null
        val priorHistory = _btwState.value.turns
            .filter { !it.isLoading && it.error == null && it.answer.isNotBlank() }
            .flatMap { listOf("user" to it.question, "assistant" to it.answer) }
        val turnId = UUID.randomUUID().toString()
        val newTurn = BtwTurnUi(
            id = turnId,
            question = question,
            quoteAuthor = quote?.author.orEmpty(),
            quoteExcerpt = quote?.excerpt.orEmpty(),
            isLoading = true,
        )
        _btwState.update { cur ->
            cur.copy(
                visible = true,
                pendingQuote = if (clearPendingQuote) null else cur.pendingQuote,
                turns = cur.turns + newTurn,
            )
        }

        val activeSid = sid.takeIf { it.isNotBlank() && !it.startsWith("_resume_") }.orEmpty()
        val effectiveConvId = convId.ifBlank {
            _activeConvId.value.takeUnless { it.startsWith("_pending_") }.orEmpty()
        }
        val activeTool = tool
        val activeCwd = sessionCwd
        btwJob?.cancel()
        btwJob = viewModelScope.launch {
            val res = runCatching {
                repo.queryBtw(
                    bridgeId = bid,
                    sid = activeSid,
                    tool = activeTool,
                    cwd = activeCwd,
                    convId = effectiveConvId,
                    question = question,
                    quoteAuthor = quote?.author.orEmpty(),
                    quoteExcerpt = quote?.excerpt.orEmpty(),
                    history = priorHistory,
                )
            }
            res.onSuccess { resp ->
                _btwState.update { cur ->
                    cur.copy(
                        turns = cur.turns.map { t ->
                            if (t.id == turnId) {
                                t.copy(
                                    answer = resp.answer,
                                    model = resp.model,
                                    isLoading = false,
                                    error = null,
                                )
                            } else {
                                t
                            }
                        },
                    )
                }
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _btwState.update { cur ->
                    cur.copy(
                        turns = cur.turns.map { t ->
                            if (t.id == turnId) {
                                t.copy(isLoading = false, error = err.message ?: "旁白查询失败")
                            } else {
                                t
                            }
                        },
                    )
                }
            }
        }
    }

    fun compactSession(instructions: String = "") {
        if (bridgeId.isBlank() || sid.isBlank()) return
        if (guardHandedOff()) return
        if (_sessionConfig.value?.isRunning == true) {
            _toast.value = "当前会话正在执行任务，请等待完成后再压缩"
            return
        }
        if (compactingInFlight) {
            _toast.value = "正在压缩上下文，请稍候"
            return
        }
        val trimmed = instructions.trim()
        val isRpc = _isRpcSession.value
        if (isRpc) {
            compactingInFlight = true
        }
        viewModelScope.launch {
            val targetSid = awaitResumeReady()
            if (targetSid == null) {
                compactingInFlight = false
                return@launch
            }
            runCatching { repo.compactSession(bridgeId, targetSid, trimmed) }
                .onSuccess { resp ->
                    if (!isRpc && resp.status.isNotBlank()) {
                        _toast.value = resp.status
                    }
                }
                .onFailure { err ->
                    compactingInFlight = false
                    _toast.value = err.message ?: "上下文压缩失败"
                }
        }
    }

    private fun extractPlainText(partsJson: String): String =
        repo.decodeParts(partsJson)
            .filterIsInstance<UiPart.Text>()
            .joinToString("\n") { it.text }
            .trim()

    /**
     * Re-pulls the transcript tail after a detected event gap. Idempotent: the
     * fetch only asks for what the cache is missing.
     */
    private fun resyncAfterGap() {
        val cid = _activeConvId.value
        if (bridgeId.isBlank()) return
        if (cid.isBlank() || cid.startsWith("_pending_")) {
            // Nothing to re-pull yet: the conversation id only arrives with the `updated` event,
            // and that event itself carries the transcript tail. Log it so a frozen screen is
            // distinguishable from a silent no-op.
            ChatTrace.w("vm.event", "gap resync skipped: conv not resolved yet (conv='$cid') sid=$sid")
            return
        }
        viewModelScope.launch {
            runCatching { repo.fetchMessages(bridgeId, tool, cid, sid = sid) }
                .onFailure { ChatTrace.w("vm.event", "gap resync failed", it) }
        }
    }

    private suspend fun reconcileStreamingWithMessages(msgs: List<MessageEntity>) {
        val optimistic = _optimisticUserMessages.value
        if (optimistic.isNotEmpty()) {
            val committed = withContext(Dispatchers.Default) {
                msgs.filter { it.role.contains("USER", ignoreCase = true) }
                    .map { CommittedUserPrompt(it.seq, extractPlainText(it.partsJson)) }
                    .sortedBy { it.seq }
            }
            // One-to-one pairing, newest-anchor scoped: a prompt the user repeats ("继续", "ok")
            // also exists further up the transcript, and matching all history used to delete the
            // bubble instantly while the real message was still in flight — leaving the agent's
            // tail rendering above an empty gap. Clearing every bubble on any newer commit did the
            // same to prompts queued behind the one that just committed.
            val result = matchOptimisticPrompts(optimistic, committed)
            if (result.matched.isNotEmpty() || result.remaining.size != optimistic.size) {
                ChatTrace.i(
                    "vm.optimistic",
                    "reconcile pending=${optimistic.size} matched=${result.matched.size} " +
                        "remaining=${result.remaining.size} " +
                        "pairs=${result.matched.map { (o, c) -> "'${ChatTrace.preview(o.text)}'@${o.afterSeq}->seq${c.seq}" }}",
                )
            }
            if (result.unclaimed.isNotEmpty()) {
                ChatTrace.d(
                    "vm.optimistic",
                    "unclaimed committed user msgs seqs=${result.unclaimed.map { it.seq }} " +
                        "texts=${result.unclaimed.map { ChatTrace.preview(it.text) }}",
                )
            }
            _optimisticUserMessages.value = result.remaining
        }
        val latestSeq = msgs.maxOfOrNull { it.seq } ?: 0L
        if (!_streamingDraft.value.active) {
            if (latestSeq > lastPromptMaxSeq) {
                lastPromptMaxSeq = latestSeq
            }
            return
        }
        // Native RPC sessions report exact turn completion via StreamingDraft.active / config_updated.isRunning;
        // never prematurely dismiss live streaming when intermediate assistant text/tools commit.
        if (_isRpcSession.value) {
            return
        }
        val tail = msgs.lastOrNull() ?: return
        if (tail.seq <= lastPromptMaxSeq) {
            return
        }
        if (tail.role.contains("USER", ignoreCase = true)) {
            lastPromptMaxSeq = latestSeq
            lastCommittedTurnAssistantText = null
            return
        }
        if (!tail.role.contains("ASSISTANT", ignoreCase = true)) {
            return
        }
        val committedText = withContext(Dispatchers.Default) {
            val parts = repo.decodeParts(tail.partsJson)
            val hasFinalText = parts.filterIsInstance<UiPart.Text>().any { it.text.isNotBlank() }
            if (hasFinalText && !hasNonQuestionToolCall(parts)) {
                parts.filterIsInstance<UiPart.Text>().joinToString("\n") { it.text }.trim()
            } else {
                null
            }
        }
        if (committedText != null) {
            lastCommittedTurnAssistantText = committedText
            pendingDraftJob?.cancel()
            pendingDraftJob = null
            pendingDraftArgs = null
            _streamingDraft.value = StreamingMessageState(
                active = false,
                text = "",
                thinking = "",
                status = "",
                model = tail.model ?: _streamingDraft.value.model,
            )
            updateTurnClockAndContext()
        }
    }

    private fun applyStreamingDraftNow(active: Boolean, text: String, thinking: String, status: String, model: String) {
        val prev = _streamingDraft.value
        val changed = prev.active != active || prev.text != text || prev.thinking != thinking || prev.status != status
        if (changed) {
            ChatTrace.d(
                "vm.draft",
                "apply active=$active textLen=${text.length} thinkLen=${thinking.length} status='$status' " +
                    "model='$model' (was active=${prev.active} textLen=${prev.text.length} status='${prev.status}')",
            )
        }
        if (!active) {
            _streamingDraft.value = StreamingMessageState(
                active = false,
                text = "",
                thinking = "",
                status = "",
                model = model.ifBlank { _streamingDraft.value.model },
            )
            updateTurnClockAndContext()
            return
        }
        if (!_isRpcSession.value) {
            val trimmed = text.trim()
            val committedText = lastCommittedTurnAssistantText
            if (committedText != null && thinking.isBlank()) {
                if (trimmed.isNotEmpty() && (committedText == trimmed || committedText.endsWith(trimmed))) {
                    return
                }
                if (trimmed.isEmpty() && status.isBlank()) {
                    return
                }
            }
        }
        val effectiveModel = model.ifBlank {
            _streamingDraft.value.model ?: _messages.value
                .lastOrNull { it.role.contains("ASSISTANT", ignoreCase = true) && !it.model.isNullOrBlank() }
                ?.model
        }
        lastDraftEmitMs = System.currentTimeMillis()
        _streamingDraft.value = StreamingMessageState(
            active = true,
            text = text,
            thinking = thinking,
            status = status,
            model = effectiveModel,
        )
        updateTurnClockAndContext()
    }

    private fun onStreamingDraftEvent(active: Boolean, text: String, thinking: String, status: String, model: String) {
        val now = System.currentTimeMillis()
        val cur = _streamingDraft.value
        val immediate = !active ||
            !cur.active ||
            status != cur.status ||
            now - lastDraftEmitMs >= 50L
        if (immediate) {
            pendingDraftJob?.cancel()
            pendingDraftJob = null
            pendingDraftArgs = null
            applyStreamingDraftNow(active, text, thinking, status, model)
            return
        }
        pendingDraftArgs = PendingDraftArgs(active, text, thinking, status, model)
        if (pendingDraftJob?.isActive != true) {
            pendingDraftJob = viewModelScope.launch {
                delay(50L)
                val latest = pendingDraftArgs ?: return@launch
                pendingDraftArgs = null
                applyStreamingDraftNow(latest.active, latest.text, latest.thinking, latest.status, latest.model)
            }
        }
    }

    private fun updateTurnClockAndContext() {
        val nowRunning = _streamingDraft.value.active || (_sessionConfig.value?.isRunning == true)
        val wasRunning = _turnStartedMs.value != null
        if (!nowRunning) {
            interruptResetJob?.cancel()
            interruptResetJob = null
            _interruptingTurn.value = false
        }
        if (nowRunning && !wasRunning) {
            _turnStartedMs.value = System.currentTimeMillis()
        } else if (!nowRunning && wasRunning) {
            _turnStartedMs.value = null
            refreshWorkspaceContext(includeDiff = false)
            maybeTriggerSmartTitle()
        }
    }

    fun refreshSessionConfig(userInitiated: Boolean = true) {
        val currentBridgeId = bridgeId
        val currentSid = sid
        if (currentBridgeId.isBlank() || currentSid.isBlank()) return
        if (_sessionConfigRefreshing.value) return
        val gen = ++configRefreshGen
        configRefreshJob?.cancel()
        configRefreshJob = viewModelScope.launch {
            _sessionConfigRefreshing.value = true
            val startedMs = System.currentTimeMillis()
            val signal = CompletableDeferred<Unit>()
            pendingConfigRefreshSignal = signal
            try {
                runCatching { repo.getSessionConfig(currentBridgeId, currentSid) }
                    .onSuccess { cfg ->
                        if (cfg != null) {
                            applyServerConfig(cfg.toUi())
                        }
                        // GetSessionConfig triggers async RefreshUsage on the bridge and pushes
                        // updated quota/usage via config_updated shortly after; await briefly so
                        // the refresh indicator stays visible until fresh metrics arrive.
                        val waitMs = if (userInitiated) 1_200L else 800L
                        withTimeoutOrNull(waitMs) { signal.await() }
                        val minSpinMs = if (userInitiated) 450L else 300L
                        val elapsed = System.currentTimeMillis() - startedMs
                        if (elapsed < minSpinMs) {
                            delay(minSpinMs - elapsed)
                        }
                    }
                    .onFailure { err ->
                        if (userInitiated) {
                            _toast.value = err.message ?: "刷新用量与配额失败"
                        }
                    }
            } finally {
                if (pendingConfigRefreshSignal === signal) {
                    pendingConfigRefreshSignal = null
                }
                if (configRefreshGen == gen) {
                    _sessionConfigRefreshing.value = false
                }
            }
        }
    }

    fun refreshWorkspaceContext(includeDiff: Boolean = false) {
        val currentBridgeId = bridgeId
        val currentSid = if (_nvimHandover.value.active) "" else sid
        val fallbackCwd = sessionCwd.ifBlank { _workspaceContext.value?.cwd.orEmpty() }
        if (currentBridgeId.isBlank() || (currentSid.isBlank() && fallbackCwd.isBlank())) return
        viewModelScope.launch {
            _workspaceContextLoading.value = true
            runCatching {
                repo.getWorkspaceContext(currentBridgeId, currentSid, fallbackCwd, includeDiff)
            }.onSuccess { wc ->
                if (wc != null) {
                    val prevDiff = _workspaceContext.value?.gitDiff.orEmpty()
                    val ui = wc.toUi()
                    _workspaceContext.value = if (!includeDiff && ui.gitDiff.isBlank() && prevDiff.isNotBlank() && ui.changedFiles.isNotEmpty()) {
                        ui.copy(gitDiff = prevDiff)
                    } else {
                        ui
                    }
                    if (sessionCwd.isBlank() && ui.cwd.isNotBlank()) {
                        sessionCwd = ui.cwd
                    }
                }
            }
            _workspaceContextLoading.value = false
        }
    }

    fun openInNvim(
        stopRemoteRpc: Boolean = true,
        onOpenSession: ((sid: String, tool: String, title: String, convId: String, structured: Boolean) -> Unit)? = null,
    ) {
        val currentBridgeId = bridgeId
        val currentSid = sid
        val currentTool = tool
        val currentConvId = convId
        val currentCwd = sessionCwd.ifBlank { _workspaceContext.value?.cwd.orEmpty() }
        val currentStructured = structured
        val wasRpc = _isRpcSession.value
        if (currentBridgeId.isBlank() || currentSid.isBlank()) return
        nvimHandoverJob?.cancel()
        nvimHandoverJob = viewModelScope.launch {
            val existingSidsBefore = if (wasRpc && stopRemoteRpc) {
                (runCatching { repo.refreshSessions(currentBridgeId) }.getOrNull().orEmpty().map { it.id } + currentSid).toSet()
            } else {
                setOf(currentSid)
            }
            runCatching {
                repo.openInNvim(
                    bridgeId = currentBridgeId,
                    sid = currentSid,
                    tool = currentTool,
                    cwd = currentCwd,
                    convId = currentConvId,
                    stopRemoteRpc = stopRemoteRpc,
                )
            }.onSuccess { resp ->
                if (resp == null) return@onSuccess
                if (!resp.opened) {
                    _lastResumeCommand.value = resp.resume_command.takeIf { it.isNotBlank() }
                    _toast.value = resp.message.ifBlank { "未检测到运行中的 Neovim" }
                    return@onSuccess
                }
                _lastResumeCommand.value = null
                if (!wasRpc || !stopRemoteRpc) {
                    _toast.value = resp.message.ifBlank { "已在本地 Neovim Sidekick 面板打开" }
                    return@onSuccess
                }
                // Old headless RPC session was stopped by bridge; stop subscribing to dead sid immediately.
                activeJob?.cancel()
                _streamingDraft.value = StreamingMessageState()
                _interactiveDialog.value = null
                _pendingRuntimeRequests.value = emptyList()
                clearAllAnsweredRuntimeRequests()
                _turnStartedMs.value = null
                _nvimHandover.value = NvimHandoverState(
                    active = true,
                    switching = onOpenSession != null,
                    message = "已在本地 Neovim 打开，正在检测 mux 同步会话…",
                    canTakeOverBack = currentConvId.isNotBlank(),
                )
                if (onOpenSession != null) {
                    var matched: Session? = null
                    for (attempt in 0 until 8) {
                        delay(if (attempt == 0) 350L else 450L)
                        val latest = runCatching { repo.refreshSessions(currentBridgeId) }.getOrNull().orEmpty()
                        matched = findNvimMuxSession(
                            sessions = latest,
                            previousSid = currentSid,
                            existingSidsBeforeHandover = existingSidsBefore,
                            tool = currentTool,
                            cwd = currentCwd,
                            convId = currentConvId,
                        )
                        if (matched != null) break
                    }
                    if (matched != null) {
                        val backendLabel = if (matched.backend == Backend.BACKEND_ZELLIJ) "zellij" else "tmux"
                        _nvimHandover.value = NvimHandoverState()
                        _toast.value = "已自动切换至 Neovim 同步会话"
                        onOpenSession(
                            matched.id,
                            matched.tool,
                            matched.title.ifBlank { "${matched.tool} · $backendLabel" },
                            matched.conversation?.id?.ifBlank { currentConvId } ?: currentConvId,
                            currentStructured,
                        )
                        return@onSuccess
                    }
                }
                _nvimHandover.value = NvimHandoverState(
                    active = true,
                    switching = false,
                    message = "会话已移交至本地 Neovim（开启 cli.mux 可双端实时同步）",
                    canTakeOverBack = currentConvId.isNotBlank(),
                )
                _toast.value = resp.message.ifBlank { "会话已移交至本地 Neovim" }
            }.onFailure { err ->
                _toast.value = "在 Neovim 打开失败: ${err.message ?: err}"
            }
        }
    }

    fun clearResumeCommand() {
        _lastResumeCommand.value = null
    }

    fun takeOverAsRpc(onReady: (sid: String, tool: String, title: String, convId: String, structured: Boolean) -> Unit) {
        val currentBridgeId = bridgeId
        val currentConvId = convId
        val cwd = sessionCwd.ifBlank { _workspaceContext.value?.cwd.orEmpty() }
        if (currentBridgeId.isBlank() || currentConvId.isBlank() || cwd.isBlank()) {
            _toast.value = "当前会话尚无完整上下文或工作目录，无法切换接管"
            return
        }
        viewModelScope.launch {
            runCatching { repo.startSession(currentBridgeId, tool, cwd, currentConvId) }
                .onSuccess { sess ->
                    if (sess != null) {
                        _nvimHandover.value = NvimHandoverState()
                        _toast.value = "已切换为原生 RPC 接管"
                        onReady(
                            sess.id,
                            sess.tool,
                            sess.title.ifBlank { "${sess.tool} · rpc" },
                            sess.conversation?.id ?: currentConvId,
                            true,
                        )
                    } else {
                        _toast.value = "未返回 RPC 会话"
                    }
                }
                .onFailure { err ->
                    _toast.value = "切换 RPC 接管失败: ${err.message ?: err}"
                }
        }
    }

    fun formatContextInjection(kind: String): String {
        val wc = _workspaceContext.value ?: return ""
        return when (kind) {
            "file" -> if (wc.nvimFile.isNotBlank()) {
                if (wc.nvimLine > 0) "@${wc.nvimFile}:${wc.nvimLine} " else "@${wc.nvimFile} "
            } else {
                ""
            }
            "diagnostics" -> {
                if (wc.diagnostics.isEmpty()) return ""
                buildString {
                    appendLine("当前 Neovim 诊断错误：")
                    wc.diagnostics.take(8).forEach { d ->
                        val src = if (d.source.isNotBlank()) " [${d.source}]" else ""
                        appendLine("- ${d.file}:${d.line}:${d.col} (${d.severity})$src: ${d.message}")
                    }
                }
            }
            "git_diff" -> {
                if (wc.changedFiles.isEmpty()) return ""
                buildString {
                    val branchLabel = wc.gitBranch.ifBlank { "HEAD" }
                    appendLine("工作区 ($branchLabel) 改动文件：")
                    wc.changedFiles.take(12).forEach { f ->
                        appendLine("- [${f.status}] ${f.path} (+${f.added} -${f.removed})")
                    }
                }
            }
            else -> ""
        }
    }

    fun selectDialogOption(targetIndex: Int) {
        val dlg = _interactiveDialog.value ?: return
        val delta = targetIndex - dlg.selectedIndex
        val keys = buildList {
            when {
                delta > 0 -> repeat(delta) { add(Key.KEY_DOWN) }
                delta < 0 -> repeat(-delta) { add(Key.KEY_UP) }
            }
            add(Key.KEY_ENTER)
        }
        sendKeys(keys)
    }

    fun updateDialogSearch(newQuery: String) {
        val current = _interactiveDialog.value ?: return
        val oldQuery = current.query
        if (newQuery == oldQuery || bridgeId.isBlank() || sid.isBlank()) return
        _interactiveDialog.value = current.copy(query = newQuery)
        viewModelScope.launch {
            runCatching {
                when {
                    newQuery.startsWith(oldQuery) -> {
                        val suffix = newQuery.substring(oldQuery.length)
                        if (suffix.isNotEmpty()) {
                            repo.sendInput(bridgeId, sid, suffix, submit = false)
                        }
                    }
                    oldQuery.startsWith(newQuery) -> {
                        val delCount = oldQuery.length - newQuery.length
                        if (delCount > 0) {
                            repo.sendKeys(bridgeId, sid, List(delCount) { Key.KEY_BACKSPACE })
                        }
                    }
                    else -> {
                        if (oldQuery.isNotEmpty()) {
                            repo.sendKeys(bridgeId, sid, List(oldQuery.length) { Key.KEY_BACKSPACE })
                        }
                        if (newQuery.isNotEmpty()) {
                            repo.sendInput(bridgeId, sid, newQuery, submit = false)
                        }
                    }
                }
            }
        }
    }

    fun dismissDialog() {
        _interactiveDialog.value = null
        sendKey(Key.KEY_ESCAPE)
    }

    fun updateModel(modelId: String) {
        if (bridgeId.isBlank() || sid.isBlank() || modelId.isBlank()) return
        if (guardHandedOff()) return
        val prev = _sessionConfig.value
        if (prev != null) {
            val pickedModel = prev.availableModels.firstOrNull { it.id == modelId }
            val pickedLevels = pickedModel?.thinkingLevels.orEmpty()
            val nextLevels = when {
                pickedLevels.isNotEmpty() -> pickedLevels
                pickedModel != null && !pickedModel.reasoning -> emptyList()
                else -> prev.availableThinkingLevels
            }
            val nextThinking = if (nextLevels.isNotEmpty()) {
                dev.ddgrcf.sidekick.ui.clampThinkingLevel(prev.thinkingLevel, nextLevels)
            } else {
                prev.thinkingLevel
            }
            _sessionConfig.value = prev.copy(
                model = modelId,
                thinkingLevel = nextThinking,
                availableModels = prev.availableModels.map { it.copy(current = it.id == modelId) },
                availableThinkingLevels = nextLevels,
            )
        }
        viewModelScope.launch {
            val targetSid = awaitResumeReady() ?: return@launch
            runCatching { repo.setSessionConfig(bridgeId, targetSid, model = modelId) }
                .onSuccess { cfg -> if (cfg != null) applyServerConfig(cfg.toUi()) }
                .onFailure { _toast.value = it.message ?: "切换模型失败" }
        }
    }

    fun updateThinkingLevel(level: String) {
        if (bridgeId.isBlank() || sid.isBlank() || level.isBlank()) return
        if (guardHandedOff()) return
        val prev = _sessionConfig.value
        val gen = ++thinkingGuardGen
        pendingThinkingLevel = level
        pendingThinkingUntilMs = System.currentTimeMillis() + 3_000L
        if (prev != null) {
            _sessionConfig.value = prev.copy(thinkingLevel = level)
        }
        viewModelScope.launch {
            val targetSid = awaitResumeReady() ?: return@launch
            runCatching { repo.setSessionConfig(bridgeId, targetSid, thinkingLevel = level) }
                .onSuccess { cfg ->
                    if (gen == thinkingGuardGen && cfg != null) {
                        applyServerConfig(cfg.toUi())
                    }
                }
                .onFailure {
                    if (gen == thinkingGuardGen) {
                        pendingThinkingLevel = null
                        if (prev != null) _sessionConfig.value = prev
                    }
                    _toast.value = it.message ?: "切换思考强度失败"
                }
        }
    }

    fun updateRuntimeMode(mode: RuntimeModeUi) {
        if (bridgeId.isBlank() || sid.isBlank() || mode == RuntimeModeUi.UNSPECIFIED) return
        if (guardHandedOff()) return
        val prev = _sessionConfig.value
        if (prev != null) {
            _sessionConfig.value = prev.copy(runtimeMode = mode)
        }
        viewModelScope.launch {
            val targetSid = awaitResumeReady() ?: return@launch
            runCatching { repo.setSessionConfig(bridgeId, targetSid, runtimeMode = mode.toProto()) }
                .onSuccess { cfg -> if (cfg != null) applyServerConfig(cfg.toUi()) }
                .onFailure { _toast.value = it.message ?: "切换权限模式失败" }
        }
    }

    fun respondApproval(requestId: String, decision: String, feedback: String = "") {
        if (bridgeId.isBlank() || sid.isBlank() || requestId.isBlank()) return
        if (guardHandedOff()) return
        val current = _pendingRuntimeRequests.value
        val target = current.firstOrNull { it.requestId == requestId }
        val autoApproveSameTool = decision == "acceptForSession" && target != null && target.toolName.isNotBlank()
        val matchesRemoved: (RuntimeRequestUi) -> Boolean = { req ->
            req.requestId == requestId ||
                (autoApproveSameTool &&
                    req.kind == RuntimeRequestKindUi.APPROVAL &&
                    req.toolName == target!!.toolName)
        }
        val removed = current.filter(matchesRemoved)
        _pendingRuntimeRequests.update { list -> list.filterNot(matchesRemoved) }

        val prevDraft = _streamingDraft.value
        val statusHint = when (decision) {
            "acceptForSession" -> "本会话已允许，继续执行…"
            "accept" -> "已允许，继续执行…"
            "decline" -> "已拒绝，等待回应…"
            else -> "已提交审批…"
        }
        if (decision != "decline") {
            _streamingDraft.value = prevDraft.copy(active = true, status = statusHint)
            _lastEventMs.value = System.currentTimeMillis()
            updateTurnClockAndContext()
        } else if (prevDraft.active) {
            _streamingDraft.value = prevDraft.copy(status = statusHint)
        }

        viewModelScope.launch {
            val targetSid = awaitResumeReady()
            if (targetSid == null) {
                if (removed.isNotEmpty()) {
                    _pendingRuntimeRequests.update { cur ->
                        val existingIds = cur.mapTo(HashSet()) { it.requestId }
                        removed.filterNot { it.requestId in existingIds } + cur
                    }
                }
                if (_streamingDraft.value.status == statusHint) {
                    _streamingDraft.value = prevDraft
                    updateTurnClockAndContext()
                }
                return@launch
            }
            runCatching {
                repo.respondRuntimeRequest(
                    bridgeId = bridgeId,
                    sid = targetSid,
                    requestId = requestId,
                    decision = decision,
                    feedback = feedback,
                )
            }.onFailure { err ->
                if (removed.isNotEmpty()) {
                    _pendingRuntimeRequests.update { cur ->
                        val existingIds = cur.mapTo(HashSet()) { it.requestId }
                        removed.filterNot { it.requestId in existingIds } + cur
                    }
                }
                if (_streamingDraft.value.status == statusHint) {
                    _streamingDraft.value = prevDraft
                    updateTurnClockAndContext()
                }
                _toast.value = err.message ?: "提交审批失败"
            }
        }
    }

    fun respondUserInput(requestId: String, answers: List<RuntimeAnswerInput>, cancelled: Boolean = false) {
        if (bridgeId.isBlank() || sid.isBlank() || requestId.isBlank()) return
        if (guardHandedOff()) return
        val removed = _pendingRuntimeRequests.value.filter { it.requestId == requestId }
        _pendingRuntimeRequests.update { list -> list.filterNot { it.requestId == requestId } }
        if (!cancelled) markRuntimeRequestAnswered(requestId)

        val prevDraft = _streamingDraft.value
        val statusHint = if (cancelled) "已取消输入…" else "已提交回答，继续执行…"
        if (!cancelled) {
            _streamingDraft.value = prevDraft.copy(active = true, status = statusHint)
            _lastEventMs.value = System.currentTimeMillis()
            updateTurnClockAndContext()
        } else if (prevDraft.active) {
            _streamingDraft.value = prevDraft.copy(status = statusHint)
        }

        viewModelScope.launch {
            val targetSid = awaitResumeReady()
            if (targetSid == null) {
                clearRuntimeRequestAnswered(requestId)
                if (removed.isNotEmpty()) {
                    _pendingRuntimeRequests.update { cur ->
                        val existingIds = cur.mapTo(HashSet()) { it.requestId }
                        removed.filterNot { it.requestId in existingIds } + cur
                    }
                }
                if (_streamingDraft.value.status == statusHint) {
                    _streamingDraft.value = prevDraft
                    updateTurnClockAndContext()
                }
                return@launch
            }
            runCatching {
                repo.respondRuntimeRequest(
                    bridgeId = bridgeId,
                    sid = targetSid,
                    requestId = requestId,
                    answers = answers.map {
                        RuntimeAnswer(
                            question_id = it.questionId,
                            selected_values = it.selectedValues,
                            custom_text = it.customText,
                        )
                    },
                    cancelled = cancelled,
                )
            }.onFailure { err ->
                clearRuntimeRequestAnswered(requestId)
                if (removed.isNotEmpty()) {
                    _pendingRuntimeRequests.update { cur ->
                        val existingIds = cur.mapTo(HashSet()) { it.requestId }
                        removed.filterNot { it.requestId in existingIds } + cur
                    }
                }
                if (_streamingDraft.value.status == statusHint) {
                    _streamingDraft.value = prevDraft
                    updateTurnClockAndContext()
                }
                _toast.value = err.message ?: "提交回答失败"
            }
        }
    }

    fun interruptTurn() {
        if (bridgeId.isBlank() || (sid.isBlank() && resumeJob?.isActive != true)) return
        if (guardHandedOff()) return
        _interruptingTurn.value = true
        val curDraft = _streamingDraft.value
        if (curDraft.active || _sessionConfig.value?.isRunning == true) {
            _streamingDraft.value = curDraft.copy(active = true, status = "正在停止…")
        }
        interruptResetJob?.cancel()
        interruptResetJob = viewModelScope.launch {
            delay(4_000L)
            _interruptingTurn.value = false
        }
        viewModelScope.launch {
            val targetSid = awaitResumeReady() ?: run {
                _interruptingTurn.value = false
                return@launch
            }
            runCatching { repo.interruptTurn(bridgeId, targetSid) }
                .onFailure {
                    _interruptingTurn.value = false
                    _toast.value = it.message ?: "中断失败"
                }
        }
    }

    fun refreshMessages() {
        if (!structured || bridgeId.isBlank()) return
        if (_syncingHistory.value) return
        _historyExhausted.value = false
        viewModelScope.launch {
            _syncingHistory.value = true
            try {
                var targetCid = convId
                if (targetCid.isBlank() && sid.isNotBlank()) {
                    val sessions = runCatching { repo.refreshSessions(bridgeId) }.getOrNull().orEmpty()
                    val matched = sessions.firstOrNull { it.id == sid }?.conversation?.id.orEmpty()
                    if (matched.isNotBlank()) {
                        val prevCid = _activeConvId.value
                        convId = matched
                        _pendingConvAwaiting.value = false
                        if (prevCid.startsWith("_pending_") && prevCid != matched) {
                            repo.migratePendingConvMessages(bridgeId, prevCid, matched)
                        }
                        _activeConvId.value = matched
                        targetCid = matched
                    }
                }
                coordinator.reconcileNow()
                if (targetCid.isBlank()) {
                    _toast.value = "当前会话暂无可同步的历史记录"
                    return@launch
                }
                val reset = repo.fetchMessages(bridgeId, tool, targetCid, sid = sid, forceTailRefresh = true)
                _toast.value = if (reset) "历史已刷新" else "历史已同步"
            } catch (t: Throwable) {
                _toast.value = t.message ?: "刷新失败"
            } finally {
                _syncingHistory.value = false
                maybeTriggerSmartTitle()
            }
        }
    }

    fun stopSession(onStopped: () -> Unit) {
        if (bridgeId.isBlank() || (sid.isBlank() && resumeJob?.isActive != true)) return
        if (_nvimHandover.value.active) {
            onStopped()
            return
        }
        if (_stoppingSession.value) return
        viewModelScope.launch {
            _stoppingSession.value = true
            try {
                val targetSid = awaitResumeReady() ?: sid
                if (targetSid.isBlank()) return@launch
                runCatching { repo.stopSession(bridgeId, targetSid) }
                    .onSuccess {
                        coordinator.clearContentDemand(bridgeId, targetSid)
                        onStopped()
                    }
                    .onFailure { _toast.value = it.message ?: "停止会话失败" }
            } finally {
                _stoppingSession.value = false
            }
        }
    }

    fun showToast(message: String) {
        _toast.value = message
    }

    fun cachedMediaPath(media: UiPart.Media): String? {
        val known = _fetchedMediaPaths.value[media.mediaId]
        if (!known.isNullOrBlank() && File(known).exists()) return known
        val disk = repo.getCachedMediaPath(media.mediaId, media.mimeType, media.name, media.sizeBytes)
        if (disk != null) {
            _fetchedMediaPaths.value = _fetchedMediaPaths.value + (media.mediaId to disk)
        }
        return disk
    }

    fun cancelMediaFetch(mediaId: String) {
        mediaFetchJobs.remove(mediaId)?.cancel()
        _loadingMediaIds.value = _loadingMediaIds.value - mediaId
        _mediaDownloadProgress.value = _mediaDownloadProgress.value - mediaId
    }

    fun fetchMediaIfNeeded(media: UiPart.Media) {
        startMediaFetch(media, onReady = null)
    }

    fun fetchMediaAndOpen(media: UiPart.Media, onReady: (File) -> Unit) {
        startMediaFetch(media, onReady = onReady)
    }

    private fun startMediaFetch(media: UiPart.Media, onReady: ((File) -> Unit)?) {
        if (bridgeId.isBlank() || media.mediaId.isBlank()) return
        val existing = cachedMediaPath(media)
        if (existing != null) {
            onReady?.invoke(File(existing))
            return
        }
        if (_loadingMediaIds.value.contains(media.mediaId)) return
        _loadingMediaIds.update { it + media.mediaId }
        if (media.sizeBytes > 0L) {
            _mediaDownloadProgress.update { it + (media.mediaId to (0L to media.sizeBytes)) }
        }
        val job = viewModelScope.launch {
            try {
                val file = repo.fetchMedia(
                    bridgeId = bridgeId,
                    mediaId = media.mediaId,
                    mimeType = media.mimeType,
                    filename = media.name,
                    expectedSizeBytes = media.sizeBytes,
                ) { done, total ->
                    _mediaDownloadProgress.update { it + (media.mediaId to (done to total)) }
                }
                _fetchedMediaPaths.update { it + (media.mediaId to file.absolutePath) }
                onReady?.invoke(file)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _toast.value = t.message ?: "加载文件失败"
            } finally {
                mediaFetchJobs.remove(media.mediaId)
                _loadingMediaIds.update { it - media.mediaId }
                _mediaDownloadProgress.update { it - media.mediaId }
            }
        }
        mediaFetchJobs[media.mediaId] = job
    }

    fun sendKey(key: Key) {
        sendKeys(listOf(key))
    }

    fun sendKeys(keys: List<Key>) {
        if (bridgeId.isBlank() || sid.isBlank() || keys.isEmpty()) return
        if (guardHandedOff()) return
        viewModelScope.launch {
            val targetSid = awaitResumeReady() ?: return@launch
            runCatching { repo.sendKeys(bridgeId, targetSid, keys) }
                .onFailure { _toast.value = it.message ?: "按键发送失败" }
        }
    }

    fun onFocusChanged(focused: Boolean) {
        if (bridgeId.isBlank() || sid.isBlank() || _nvimHandover.value.active) return
        val now = System.currentTimeMillis()
        if (focused && now - lastPresenceSentMs < 1_000L) return
        lastPresenceSentMs = now
        viewModelScope.launch {
            repo.sendPresence(bridgeId, sid, focused)
        }
    }

    fun clearToast() {
        _toast.value = null
    }

    fun handover(
        targetTool: String,
        targetSid: String?,
        note: String,
        includeContext: Boolean,
        onNavigated: (sid: String, tool: String, title: String, convId: String, structured: Boolean) -> Unit,
    ) {
        val currentBridgeId = bridgeId
        val currentSid = sid
        if (currentBridgeId.isBlank() || currentSid.isBlank() || _handoverBusy.value) return
        if (guardHandedOff()) return
        viewModelScope.launch {
            _handoverBusy.value = true
            runCatching {
                repo.handoverSession(
                    bridgeId = currentBridgeId,
                    sourceSid = currentSid,
                    targetTool = targetTool,
                    targetSid = targetSid,
                    handoverNote = note,
                    includeContext = includeContext,
                )
            }.onSuccess { target ->
                if (target != null) {
                    val targetStructured = _availableTools.value
                        .firstOrNull { it.name.equals(target.tool, ignoreCase = true) }
                        ?.structured_history ?: true
                    _toast.value = "已移交工作至 ${target.tool}"
                    onNavigated(
                        target.id,
                        target.tool,
                        target.title.ifBlank { "${target.tool} · handover" },
                        target.conversation?.id.orEmpty(),
                        targetStructured,
                    )
                } else {
                    _toast.value = "移交已完成，未返回目标会话"
                }
            }.onFailure { err ->
                _toast.value = "移交失败: ${err.message ?: err}"
            }
            _handoverBusy.value = false
        }
    }

    private fun fileBrowseCwd(): String =
        sessionCwd.ifBlank { _workspaceContext.value?.cwd.orEmpty() }

    /** Loads the workspace root once; re-entering the files tab keeps the expanded tree. */
    fun openFileBrowser() {
        if (bridgeId.isBlank()) return
        val cur = _fileBrowser.value
        if (cur.loading || (cur.loaded && cur.error == null && cur.root != null)) return
        reloadFileBrowser()
    }

    /** Drops every expanded directory and lists the workspace root again. */
    fun reloadFileBrowser() {
        val bid = bridgeId
        val s = sid
        if (bid.isBlank()) return
        fileBrowserJob?.cancel()
        dirLoadJobs.values.forEach { it.cancel() }
        dirLoadJobs.clear()
        expandedDirStack.clear()
        _fileBrowser.value = WorkspaceFileBrowserUi(rootCwd = _fileBrowser.value.rootCwd, loading = true)
        fileBrowserJob = viewModelScope.launch {
            try {
                val resp = repo.listDir(bid, s, "", fileBrowseCwd())
                _fileBrowser.value = WorkspaceFileBrowserUi(
                    rootCwd = resp.root_cwd,
                    root = WorkspaceTreeNode(
                        name = "",
                        relPath = "",
                        isDir = true,
                        depth = 0,
                        expanded = true,
                        loaded = true,
                        truncated = resp.truncated,
                        children = resp.entries.map { it.toTreeNode("", 1) },
                    ),
                    loaded = true,
                )
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _fileBrowser.update {
                    it.copy(loading = false, error = t.message ?: "读取目录失败", loaded = true)
                }
            }
        }
    }

    /** Expands / collapses one directory in place, listing it the first time it is opened. */
    fun toggleDir(relPath: String) {
        if (relPath.isBlank()) return
        val node = findTreeNode(_fileBrowser.value.root, relPath) ?: return
        if (!node.isDir) return
        if (node.expanded) {
            collapseDir(relPath)
            return
        }
        expandDir(relPath)
        if (!node.loaded && !node.loading) loadDirInto(relPath)
    }

    /** Re-lists a directory that failed to load. */
    fun retryDir(relPath: String) {
        val node = findTreeNode(_fileBrowser.value.root, relPath) ?: return
        if (!node.isDir) return
        if (!node.expanded) expandDir(relPath)
        loadDirInto(relPath)
    }

    /**
     * Collapses the most recently expanded directory that is still visible; returns false when
     * nothing is expanded, which is the UI's cue to close the panel instead.
     */
    fun collapseLastExpanded(): Boolean {
        val root = _fileBrowser.value.root ?: return false
        while (expandedDirStack.isNotEmpty()) {
            val relPath = expandedDirStack.removeAt(expandedDirStack.lastIndex)
            val node = findTreeNode(root, relPath)
            if (node != null && node.expanded && ancestorsExpanded(root, relPath)) {
                updateNode(relPath) { it.copy(expanded = false) }
                return true
            }
        }
        return false
    }

    private fun expandDir(relPath: String) {
        expandedDirStack.remove(relPath)
        expandedDirStack += relPath
        updateNode(relPath) { it.copy(expanded = true) }
    }

    private fun collapseDir(relPath: String) {
        // Hidden subtrees would otherwise linger in the stack and eat the next back press.
        expandedDirStack.removeAll { it == relPath || it.startsWith("$relPath/") }
        updateNode(relPath) { it.copy(expanded = false) }
    }

    /** True when every directory above [relPath] is expanded, i.e. the row is on screen. */
    private fun ancestorsExpanded(root: WorkspaceTreeNode, relPath: String): Boolean {
        var current = root
        for (segment in relPath.split('/').dropLast(1)) {
            val child = current.children.firstOrNull { it.name == segment } ?: return false
            if (!child.expanded) return false
            current = child
        }
        return true
    }

    private fun updateNode(relPath: String, transform: (WorkspaceTreeNode) -> WorkspaceTreeNode) {
        _fileBrowser.update { state ->
            val root = state.root ?: return@update state
            val updated = updateTreeNode(root, relPath, transform) ?: return@update state
            state.copy(root = updated)
        }
    }

    private fun loadDirInto(relPath: String) {
        val bid = bridgeId
        val s = sid
        if (bid.isBlank()) return
        dirLoadJobs[relPath]?.cancel()
        updateNode(relPath) { it.copy(loading = true, error = null) }
        val job = viewModelScope.launch {
            try {
                val resp = repo.listDir(bid, s, relPath, fileBrowseCwd())
                updateNode(relPath) { node ->
                    node.copy(
                        loading = false,
                        loaded = true,
                        error = null,
                        truncated = resp.truncated,
                        children = resp.entries.map { it.toTreeNode(relPath, node.depth + 1) },
                    )
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                updateNode(relPath) {
                    it.copy(loading = false, loaded = false, error = t.message ?: "读取目录失败")
                }
            }
        }
        dirLoadJobs[relPath] = job
        job.invokeOnCompletion { if (dirLoadJobs[relPath] === job) dirLoadJobs.remove(relPath) }
    }

    fun openFile(relPath: String) {
        val bid = bridgeId
        val s = sid
        if (bid.isBlank() || relPath.isBlank()) return
        val cwd = fileBrowseCwd()
        val pullWholeFile = isImageRelPath(relPath)
        fileViewerJob?.cancel()
        _fileViewer.value = WorkspaceFileViewerUi(visible = true, relPath = relPath, loading = true)
        fileViewerJob = viewModelScope.launch {
            try {
                var offset = 0L
                var chunks = ByteArray(0)
                var last: ReadFileResponse? = null
                while (true) {
                    val resp = repo.readFile(
                        bridgeId = bid,
                        sid = s,
                        relPath = relPath,
                        offset = offset,
                        limit = if (pullWholeFile) IMAGE_PREVIEW_CHUNK_BYTES else 0,
                        cwd = cwd,
                    )
                    last = resp
                    val chunk = resp.data_.toByteArray()
                    chunks = if (chunks.isEmpty()) chunk else chunks + chunk
                    val done = !pullWholeFile ||
                        resp.eof ||
                        resp.next_offset <= offset ||
                        chunks.size >= MAX_PREVIEW_BYTES
                    if (done) break
                    offset = resp.next_offset
                }
                val resp = last
                _fileViewer.value = WorkspaceFileViewerUi(
                    visible = true,
                    relPath = resp.rel_path.ifBlank { relPath },
                    totalSize = resp.total_size,
                    data = chunks,
                    nextOffset = resp.next_offset,
                    eof = resp.eof,
                    isBinary = resp.is_binary,
                    truncated = resp.truncated,
                    loading = false,
                )
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _fileViewer.update {
                    it.copy(loading = false, loadingMore = false, error = t.message ?: "读取文件失败")
                }
            }
        }
    }

    fun loadMoreFile() {
        val cur = _fileViewer.value
        val bid = bridgeId
        val s = sid
        if (!cur.visible || cur.loading || cur.loadingMore || cur.eof || bid.isBlank()) return
        _fileViewer.update { it.copy(loadingMore = true, error = null) }
        fileViewerJob = viewModelScope.launch {
            try {
                val resp = repo.readFile(bid, s, cur.relPath, cur.nextOffset, 0, fileBrowseCwd())
                val chunk = resp.data_.toByteArray()
                _fileViewer.update {
                    it.copy(
                        data = if (it.data.isEmpty()) chunk else it.data + chunk,
                        nextOffset = resp.next_offset,
                        eof = resp.eof,
                        isBinary = it.isBinary || resp.is_binary,
                        truncated = it.truncated || resp.truncated,
                        totalSize = if (resp.total_size > 0L) resp.total_size else it.totalSize,
                        loadingMore = false,
                    )
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _fileViewer.update {
                    it.copy(loadingMore = false, error = t.message ?: "读取文件失败")
                }
            }
        }
    }

    fun closeFileViewer() {
        fileViewerJob?.cancel()
        fileViewerJob = null
        _fileViewer.value = WorkspaceFileViewerUi()
    }

    fun searchWorkspaceFiles(query: String) {
        fileSearchJob?.cancel()
        if (bridgeId.isBlank() || sid.isBlank() || _nvimHandover.value.active) return
        fileSearchJob = viewModelScope.launch {
            delay(160)
            runCatching { repo.listFiles(bridgeId, sid, query.trim(), limit = 40) }
                .onSuccess { list ->
                    _fileSuggestions.value = list.map {
                        WorkspaceFileSuggestion(
                            relPath = it.rel_path,
                            isDir = it.is_dir,
                            sizeBytes = it.size_bytes,
                        )
                    }
                }
        }
    }

    private suspend fun refreshCommands() {
        if (bridgeId.isBlank() || sid.isBlank()) return
        val remote = runCatching { repo.listCommands(bridgeId, sid, tool) }.getOrNull().orEmpty()
        if (remote.isEmpty()) return
        val mapped = remote.map { cmd ->
            val src = when (cmd.source) {
                SlashCommandSource.SLASH_COMMAND_SOURCE_SKILL -> SlashCommandSourceUi.SKILL
                SlashCommandSource.SLASH_COMMAND_SOURCE_PROJECT -> SlashCommandSourceUi.PROJECT
                SlashCommandSource.SLASH_COMMAND_SOURCE_USER -> SlashCommandSourceUi.USER
                SlashCommandSource.SLASH_COMMAND_SOURCE_PLUGIN -> SlashCommandSourceUi.PLUGIN
                else -> SlashCommandSourceUi.BUILTIN
            }
            SlashCommandSuggestion(
                name = cmd.name,
                description = cmd.description,
                argsHint = cmd.args_hint,
                source = src,
            )
        }
        val merged = LinkedHashMap<String, SlashCommandSuggestion>()
        for (c in coreBuiltinSlashCommands(tool)) merged[c.name.lowercase()] = c
        for (c in mapped) merged.putIfAbsent(c.name.lowercase(), c)
        _slashCommands.value = merged.values.toList()
    }

    fun openCurrentSummary(mode: AiRefreshMode = AiRefreshMode.OPEN) {
        val bid = bridgeId
        val s = sid
        if (bid.isBlank() || s.isBlank()) return
        // A summary that kept generating after the sheet was closed is still the freshest thing
        // there is: show it instead of starting a second run over the stale cache.
        if (mode == AiRefreshMode.OPEN && summaryJob?.isActive == true && _summarySheet.value.sid == s) {
            _summarySheet.update { it.copy(visible = true) }
            return
        }
        summaryJob?.cancel()
        _summarySheet.value = SummarySheetHostState(
            visible = true,
            bridgeId = bid,
            sid = s,
            convId = convId,
            tool = tool,
            fallbackTitle = _smartTitle.value.ifBlank { s },
            cwd = sessionCwd,
        )
        summaryJob = viewModelScope.launch {
            try {
                localAi.streamConversationSummary(
                    bridgeId = bid,
                    sid = s,
                    tool = tool,
                    convId = convId,
                    cwd = sessionCwd,
                    mode = mode,
                ).collect { st ->
                    _summarySheet.update { it.copy(state = st) }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                _summarySheet.update {
                    it.copy(
                        state = it.state.copy(
                            loadingModel = false,
                            fetchingMessages = false,
                            streaming = false,
                            error = t.message ?: "生成对话概要失败",
                        ),
                    )
                }
            }
        }
    }

    fun incrementalUpdateCurrentSummary() {
        openCurrentSummary(mode = AiRefreshMode.INCREMENTAL)
    }

    fun refreshCurrentSummary() {
        openCurrentSummary(mode = AiRefreshMode.FULL)
    }

    fun dismissCurrentSummary() {
        // Closing the sheet must not throw away a summary that is half generated: the run keeps
        // going and stores its result, so the next open shows a finished summary.
        _summarySheet.update { it.copy(visible = false) }
    }

    fun regenerateSmartTitle() {
        val bid = bridgeId
        val s = sid
        if (bid.isBlank() || s.isBlank()) return
        if (localAi.installedModels.value.isEmpty()) {
            _toast.value = "尚未安装端侧模型，请先在设置中从 HuggingFace 下载"
            return
        }
        _toast.value = "正在使用端侧模型提炼标题…"
        localAi.requestSmartTitleAsync(
            bridgeId = bid,
            sid = s,
            tool = tool,
            convId = convId,
            force = true,
            rows = _messages.value.takeIf { it.isNotEmpty() },
        )
    }

    private fun maybeTriggerSmartTitle(msgs: List<MessageEntity> = _messages.value) {
        if (!structured || _syncingHistory.value || _streamingDraft.value.active || _sessionConfig.value?.isRunning == true || msgs.size < 2) return
        localAi.requestSmartTitleAsync(
            bridgeId = bridgeId,
            sid = sid,
            tool = tool,
            convId = convId,
            force = false,
            rows = msgs,
        )
    }

    fun detach(expectedBridgeId: String = bridgeId, expectedSid: String = sid) {
        if (expectedBridgeId.isBlank() || expectedSid.isBlank()) return
        if (bridgeId != expectedBridgeId || (sid != expectedSid && routeSid != expectedSid)) return
        flushIncomingBufferDetached()
        summaryJob?.cancel()
        nvimHandoverJob?.cancel()
        eventsJob?.cancel()
        messagesJob?.cancel()
        resumeJob?.cancel()
        pendingDraftJob?.cancel()
        activeJob?.cancel()
        eventsJob?.cancel()
        messagesJob?.cancel()
        // Baselines belong to one subscription generation; a reused ViewModel (handover, route
        // replacement) must not judge the next generation's events against them.
        lastEventSeq = 0L
        lastDraftRevision = 0L
        lastDraftTurnId = ""
        val curSid = sid
        if (curSid.isNotBlank()) {
            dev.ddgrcf.sidekick.nav.ActiveSessionTracker.leave(expectedBridgeId, curSid)
            if (!_nvimHandover.value.active) {
                coordinator.clearContentDemand(expectedBridgeId, curSid)
            }
        }
    }

    override fun onCleared() {
        flushIncomingBufferDetached()
        summaryJob?.cancel()
        btwJob?.cancel()
        configRefreshJob?.cancel()
        pendingConfigRefreshSignal?.cancel()
        interruptResetJob?.cancel()
        nvimHandoverJob?.cancel()
        mediaFetchJobs.values.forEach { it.cancel() }
        mediaFetchJobs.clear()
        val bid = bridgeId
        val s = sid
        if (bid.isNotBlank() && s.isNotBlank()) {
            dev.ddgrcf.sidekick.nav.ActiveSessionTracker.leave(bid, s)
            if (!_nvimHandover.value.active) {
                // Dropping the content demand downgrades the subscription back to
                // notify-only (or removes it entirely) inside the coordinator.
                coordinator.clearContentDemand(bid, s)
            }
        }
        super.onCleared()
    }
}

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
        status = "思考中…",
        model = speakerModel,
    )
}

private fun WorkspaceContext.toUi(): WorkspaceContextUi = WorkspaceContextUi(
    cwd = cwd,
    gitBranch = git_branch,
    changedFiles = changed_files.map { f ->
        ChangedFileUi(path = f.path, status = f.status, added = f.added, removed = f.removed)
    },
    gitDiff = git_diff,
    nvimConnected = nvim_connected,
    nvimServer = nvim_server,
    nvimFile = nvim_file,
    nvimLine = nvim_line,
    diagnostics = diagnostics.map { d ->
        DiagnosticItemUi(
            file = d.file_,
            line = d.line,
            col = d.col,
            severity = d.severity,
            message = d.message,
            source = d.source,
        )
    },
    openBuffers = open_buffers,
)

@HiltViewModel
class PairViewModel @Inject constructor(
    private val api: RelayApi,
    private val tokenManager: TokenManager,
    private val secretStore: SecretStore,
    private val socketManager: RelaySocketManager,
) : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private val _isError = MutableStateFlow(false)
    val isError: StateFlow<Boolean> = _isError.asStateFlow()

    private val _pairedSuccess = MutableStateFlow(false)
    val pairedSuccess: StateFlow<Boolean> = _pairedSuccess.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun consumePairedSuccess() {
        _pairedSuccess.value = false
    }

    fun pairWithQrJson(rawJson: String) {
        val qr = runCatching { json.decodeFromString<QrPairingPayload>(rawJson) }.getOrNull()
        if (qr == null || qr.v != 1 || qr.eid.isBlank()) {
            _isError.value = true
            _status.value = "无效的配对二维码"
            return
        }
        if (qr.psk.isBlank()) {
            _isError.value = true
            _status.value = "二维码缺少 PSK，禁止降级为无 PSK 握手，请重新生成"
            return
        }
        approveAndHandshake(enrollId = qr.eid, userCode = null, expectedPk = qr.pk, psk = qr.psk)
    }

    fun pairWithManualCode(userCode: String, psk: String) {
        if (psk.isBlank()) {
            _isError.value = true
            _status.value = "缺少一次性 PSK，禁止降级为无 PSK 握手，请重新扫码或输入完整 PSK"
            return
        }
        approveAndHandshake(enrollId = null, userCode = userCode.trim(), expectedPk = null, psk = psk.trim())
    }

    private fun approveAndHandshake(enrollId: String?, userCode: String?, expectedPk: String?, psk: String) {
        viewModelScope.launch {
            _busy.value = true
            _isError.value = false
            _status.value = "正在配对…"
            runCatching {
                var deviceId = secretStore.current().deviceId
                if (deviceId.isBlank()) {
                    val kp = secretStore.ensureNoiseKeyPair()
                    val pubB64 = java.util.Base64.getEncoder().encodeToString(kp.publicKey)
                    val reg = tokenManager.withValidToken { url, tok ->
                        api.registerDevice(url, tok, "${Build.MANUFACTURER} ${Build.MODEL}".trim(), pubB64)
                    }
                    secretStore.updateTokens(reg.access_token, reg.expires_at_ms, reg.refresh_token, deviceId = reg.device_id)
                    deviceId = reg.device_id
                }
                val approved = tokenManager.withValidToken { url, tok ->
                    api.approveEnroll(url, tok, enrollId, userCode, deviceId)
                }
                socketManager.pairWithBridge(
                    bridgeId = approved.bridge_device_id,
                    pskB64 = psk,
                    expectedBridgePubB64 = expectedPk ?: approved.bridge_pubkey,
                )
                if (approved.bridge_name.isNotBlank()) {
                    secretStore.cacheBridgeNames(mapOf(approved.bridge_device_id to approved.bridge_name))
                }
                _isError.value = false
                _status.value = "已成功配对 ${approved.bridge_name}"
                _pairedSuccess.value = true
            }.onFailure { e ->
                _isError.value = true
                _status.value = e.message ?: "配对失败"
            }
            _busy.value = false
        }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val api: RelayApi,
    private val tokenManager: TokenManager,
    private val secretStore: SecretStore,
    private val socketManager: RelaySocketManager,
    private val coordinator: dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator,
    private val localAi: LocalAiCoordinator,
) : ViewModel() {
    val prefs = secretStore.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, dev.ddgrcf.sidekick.core.store.SecretPrefs())

    val installedLocalModels: StateFlow<List<InstalledLocalModel>> = localAi.installedModels
    val localModelTransfer: StateFlow<ModelTransferState> = localAi.transferState
    val localLlmEngineStatus: StateFlow<LlmEngineStatus> = localAi.engineStatus
    val localLlmBenchmark: StateFlow<LlmBenchmarkUiState> = localAi.benchmarkState
    val modelsDirPath: String get() = localAi.modelsDirPath()

    private val _devices = MutableStateFlow<List<RelayDevice>>(emptyList())
    val devices: StateFlow<List<RelayDevice>> = _devices.asStateFlow()

    private val _otpauthUri = MutableStateFlow<String?>(null)
    val otpauthUri: StateFlow<String?> = _otpauthUri.asStateFlow()

    private val _recoveryCodes = MutableStateFlow<List<String>>(emptyList())
    val recoveryCodes: StateFlow<List<String>> = _recoveryCodes.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        refreshDevices()
    }

    fun refreshDevices() {
        viewModelScope.launch {
            runCatching {
                val devs = tokenManager.withValidToken { url, tok -> api.listDevices(url, tok) }
                _devices.value = devs
                secretStore.cacheBridgeNames(
                    devs.filter { it.kind == "bridge" && it.name.isNotBlank() }.associate { it.id to it.name },
                )
            }
        }
    }

    fun enrollTotp() {
        viewModelScope.launch {
            runCatching {
                val res = tokenManager.withValidToken { url, tok -> api.enrollTotp(url, tok) }
                _otpauthUri.value = res.otpauth_uri
            }.onFailure { _message.value = it.message }
        }
    }

    fun confirmTotp(code: String) {
        viewModelScope.launch {
            runCatching {
                val res = tokenManager.withValidToken { url, tok -> api.confirmTotp(url, tok, code.trim()) }
                _otpauthUri.value = null
                _recoveryCodes.value = res.recovery_codes
            }.onFailure { _message.value = it.message ?: "TOTP 验证失败" }
        }
    }

    fun dismissRecoveryCodes() {
        _recoveryCodes.value = emptyList()
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            secretStore.updateThemeMode(mode)
        }
    }

    fun updateNotificationPrefs(
        notifyTurnCompleted: Boolean? = null,
        notifyApprovals: Boolean? = null,
        notifyErrors: Boolean? = null,
        notifyLiveStatus: Boolean? = null,
        notifyPreview: Boolean? = null,
        notifyTurnSilent: Boolean? = null,
        notifyMinTurnSeconds: Int? = null,
    ) {
        viewModelScope.launch {
            secretStore.updateNotificationPrefs(
                notifyTurnCompleted = notifyTurnCompleted,
                notifyApprovals = notifyApprovals,
                notifyErrors = notifyErrors,
                notifyLiveStatus = notifyLiveStatus,
                notifyPreview = notifyPreview,
                notifyTurnSilent = notifyTurnSilent,
                notifyMinTurnSeconds = notifyMinTurnSeconds,
            )
        }
    }

    fun updateLocalLlmPrefs(
        enabled: Boolean? = null,
        modelId: String? = null,
        backend: String? = null,
        idleUnloadSec: Int? = null,
        autoTitle: Boolean? = null,
        pauseLowBattery: Boolean? = null,
        customUrlModelId: String? = null,
        customUrlValue: String? = null,
    ) {
        if (backend != null) {
            localAi.onBackendPreferenceChanged()
        }
        viewModelScope.launch {
            secretStore.updateLocalLlmPrefs(
                enabled = enabled,
                modelId = modelId,
                backend = backend,
                idleUnloadSec = idleUnloadSec,
                autoTitle = autoTitle,
                pauseLowBattery = pauseLowBattery,
                customUrlModelId = customUrlModelId,
                customUrlValue = customUrlValue,
            )
        }
    }

    fun refreshLocalModels() {
        localAi.refreshInstalledModels()
    }

    fun downloadLocalModel(modelId: String, customUrl: String = "") {
        localAi.downloadModel(modelId, customUrl)
    }

    fun cancelLocalModelTransfer() {
        localAi.cancelTransfer()
    }

    fun deleteLocalModel(modelId: String) {
        localAi.deleteModel(modelId)
    }

    fun unloadLocalModel() {
        localAi.unloadModelNow()
    }

    fun benchmarkLocalModel(modelId: String) {
        localAi.runBenchmark(modelId)
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            runCatching {
                tokenManager.withValidToken { url, tok -> api.revokeDevice(url, tok, deviceId) }
                secretStore.removePeerPin(deviceId)
                socketManager.removeBridge(deviceId)
                coordinator.clearBridge(deviceId)
                refreshDevices()
            }.onFailure { _message.value = it.message }
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            val cur = secretStore.current()
            api.logout(cur.relayUrl, cur.refreshToken)
            coordinator.clearAll()
            socketManager.stop()
            secretStore.clearAuth()
            onDone()
        }
    }
}
