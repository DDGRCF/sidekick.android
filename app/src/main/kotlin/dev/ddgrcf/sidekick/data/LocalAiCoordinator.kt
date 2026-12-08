package dev.ddgrcf.sidekick.data

import android.content.Context
import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.sidekick.core.llm.BriefingSessionDigest
import dev.ddgrcf.sidekick.core.llm.CompactMessage
import dev.ddgrcf.sidekick.core.llm.InstalledLocalModel
import dev.ddgrcf.sidekick.core.llm.LlmEngineStatus
import dev.ddgrcf.sidekick.core.llm.LlmGenerationResult
import dev.ddgrcf.sidekick.core.llm.LlmTaskPriority
import dev.ddgrcf.sidekick.core.llm.LocalBackendPreference
import dev.ddgrcf.sidekick.core.llm.LocalContextBudget
import dev.ddgrcf.sidekick.core.llm.LocalLlmEngine
import dev.ddgrcf.sidekick.core.llm.LocalModelCatalog
import dev.ddgrcf.sidekick.core.llm.LocalModelStorage
import dev.ddgrcf.sidekick.core.llm.TranscriptCompactor
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.SecretPrefs
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.core.store.SessionAiMetaEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import dev.ddgrcf.sidekick.service.AgentEventNotifier
import dev.ddgrcf.sidekick.ui.extractToolTargetSummary
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

enum class AiRefreshMode {
    OPEN,
    INCREMENTAL,
    FULL,
}

data class ModelTransferState(
    val activeModelId: String = "",
    val mode: String = "", // "download"
    val sourceLabel: String = "",
    val transferredBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null,
) {
    val active: Boolean get() = activeModelId.isNotBlank()
    val progress: Float
        get() = if (totalBytes > 0L) (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class SummaryStreamState(
    val loadingModel: Boolean = false,
    val fetchingMessages: Boolean = false,
    val streaming: Boolean = false,
    val cachedUsed: Boolean = false,
    val updatingIncremental: Boolean = false,
    val hasPendingNewMessages: Boolean = false,
    val newMessageCount: Int = 0,
    val updatedMs: Long = 0L,
    val smartTitle: String = "",
    val markdown: String = "",
    val touchedFiles: List<String> = emptyList(),
    val modelId: String = "",
    val backendUsed: String = "",
    val speedCharsPerSec: Float = 0f,
    val ttftMs: Long = 0L,
    val gpuFallbackReason: String? = null,
    val missingModel: Boolean = false,
    val error: String? = null,
)

data class BriefingStreamState(
    val loadingModel: Boolean = false,
    val streaming: Boolean = false,
    val cachedUsed: Boolean = false,
    val updatingIncremental: Boolean = false,
    val hasPendingUpdates: Boolean = false,
    val cachedUpdatedMs: Long = 0L,
    val markdown: String = "",
    val progressNote: String = "",
    val sessionCount: Int = 0,
    val approvalCount: Int = 0,
    val inputCount: Int = 0,
    val workingCount: Int = 0,
    val idleCount: Int = 0,
    val sessions: List<SessionEntity> = emptyList(),
    val modelId: String = "",
    val backendUsed: String = "",
    val contextMaxTokens: Int = 0,
    val speedCharsPerSec: Float = 0f,
    val gpuFallbackReason: String? = null,
    val missingModel: Boolean = false,
    val error: String? = null,
)

data class FollowUpStreamState(
    val running: Boolean = false,
    val toolLogs: List<String> = emptyList(),
    val answerMarkdown: String = "",
    val error: String? = null,
)

/**
 * A send the on-device model asked for during a briefing follow-up. Nothing is written to the
 * bridge until the user confirms it on the card, so a 1.7B model can never push text into an
 * agent session on its own.
 */
data class PendingSessionSend(
    val id: String,
    val bridgeId: String,
    val sid: String,
    val tool: String,
    val title: String,
    val text: String,
    val createdMs: Long,
)

data class LlmBenchmarkUiState(
    val running: Boolean = false,
    val modelId: String = "",
    val backendUsed: String = "",
    val loadMs: Long = 0L,
    val ttftMs: Long = 0L,
    val charsPerSec: Float = 0f,
    val sampleText: String = "",
    val gpuFallbackReason: String? = null,
    val error: String? = null,
)

/**
 * Coordinates on-device LLM lifecycle, incremental Room summary caching,
 * smart title extraction, workstation Map-Reduce briefing, read-only tool
 * drill-down, and model provisioning (resumable HuggingFace download).
 */
@Singleton
class LocalAiCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: SidekickDatabase,
    private val secretStore: SecretStore,
    private val repo: SessionRepository,
    private val notifier: AgentEventNotifier,
) {
    val storage = LocalModelStorage(context)
    val engine = LocalLlmEngine(context, storage)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _installedModels = MutableStateFlow(storage.listInstalled())
    val installedModels: StateFlow<List<InstalledLocalModel>> = _installedModels.asStateFlow()

    private val _transferState = MutableStateFlow(ModelTransferState())
    val transferState: StateFlow<ModelTransferState> = _transferState.asStateFlow()

    private val _benchmarkState = MutableStateFlow(LlmBenchmarkUiState())
    val benchmarkState: StateFlow<LlmBenchmarkUiState> = _benchmarkState.asStateFlow()

    val engineStatus: StateFlow<LlmEngineStatus> = engine.status

    private val _pendingSends = MutableStateFlow<List<PendingSessionSend>>(emptyList())
    val pendingSends: StateFlow<List<PendingSessionSend>> = _pendingSends.asStateFlow()

    /** Drop one queued send (user cancelled it, or it was delivered). */
    fun dismissPendingSend(id: String) {
        _pendingSends.value = _pendingSends.value.filterNot { it.id == id }
    }

    /** Drop every queued send of a bridge, e.g. when the briefing sheet is closed. */
    fun clearPendingSends(bridgeId: String) {
        _pendingSends.value = _pendingSends.value.filterNot { it.bridgeId == bridgeId }
    }

    private fun queuePendingSend(request: PendingSessionSend) {
        // Keep the queue short: an on-device model can loop on tool calls, and stale requests
        // must never pile up behind the sheet.
        _pendingSends.value = (listOf(request) + _pendingSends.value).take(5)
    }

    private val inFlightTitleKeys = ConcurrentHashMap.newKeySet<String>()
    private var transferJob: Job? = null

    companion object {
        private const val WORKSTATION_BRIEFING_KEY = "__workstation_briefing__"
    }

    private fun resolveBudgetForPrefs(prefs: SecretPrefs, installed: InstalledLocalModel?): LocalContextBudget {
        val spec = installed?.spec ?: LocalModelCatalog.byId(prefs.localLlmModelId)
        val fileName = installed?.file?.name ?: spec.filename
        val effectiveTokens = LocalModelCatalog.resolveEffectiveMaxTokens(spec, prefs.localLlmMaxTokens, fileName)
        return LocalContextBudget.forMaxTokens(effectiveTokens)
    }

    /** Briefing order: anything waiting on the user first, idle last. */
    private fun briefingStatePriority(state: SessionActivityState): Int = when (state) {
        SessionActivityState.APPROVAL -> 0
        SessionActivityState.ERROR -> 1
        SessionActivityState.INPUT -> 2
        SessionActivityState.WORKING -> 3
        SessionActivityState.IDLE -> 4
    }

    fun aiSessionKey(convId: String, sid: String): String =
        convId.takeIf { it.isNotBlank() && !it.startsWith("_pending_") } ?: sid

    /**
     * Single key the caller should read for a session: the conversation id once the provider has
     * assigned one, the session id only while it has not. Callers must not fall back from one to the
     * other: a sid row survives the rebind and describes an earlier chat.
     */
    fun metaKeyFor(convId: String, sid: String): String? = when {
        convId.isNotBlank() && !convId.startsWith("_pending_") -> convId
        sid.isNotBlank() -> sid
        else -> null
    }

    fun observeMetaByBridge(bridgeId: String): Flow<Map<String, SessionAiMetaEntity>> =
        db.sessionAiMetaDao().observeByBridge(bridgeId).map { list ->
            list.filter { it.sessionKey != WORKSTATION_BRIEFING_KEY }
                .associateBy { it.sessionKey }
        }

    fun observeMetaForSession(bridgeId: String, convId: String, sid: String): Flow<SessionAiMetaEntity?> =
        db.sessionAiMetaDao().observeByBridge(bridgeId).map { list ->
            val byKey = list.associateBy { it.sessionKey }
            // A sid key only ever holds the title/digest of the conversation that was running when
            // the session had no conversation id yet. Falling back to it once the id is known made a
            // fresh conversation show the previous chat's title and digest until the model wrote a
            // new row, which is exactly the stale-title bug users hit right after switching chats.
            metaKeyFor(convId, sid)?.let { byKey[it] }
        }

    fun refreshInstalledModels() {
        _installedModels.value = storage.listInstalled()
    }

    fun modelsDirPath(): String = storage.modelsDir().absolutePath

    fun cancelTransfer() {
        transferJob?.cancel()
        transferJob = null
        _transferState.value = ModelTransferState()
    }

    fun deleteModel(modelId: String) {
        scope.launch {
            if (engine.status.value.loadedModelId == LocalModelCatalog.byId(modelId).id) {
                engine.unload()
            }
            storage.delete(modelId)
            refreshInstalledModels()
        }
    }

    /**
     * Throttles streaming deltas to [intervalMs] while always letting a reset
     * through.
     *
     * An empty [accumulated] string is how the engine says "the backend fell back
     * and the text restarts from zero" (GPU -> CPU retry). Dropping that frame
     * would leave the UI showing the abandoned prefix until the next chunk lands,
     * so it is emitted immediately instead of being rate limited.
     */
    private class DeltaThrottle(private val intervalMs: Long = 50L) {
        private var lastEmitMs = 0L

        fun tryEmit(accumulated: String, emit: () -> Unit) {
            if (accumulated.isEmpty()) {
                lastEmitMs = System.currentTimeMillis()
                emit()
                return
            }
            val now = System.currentTimeMillis()
            if (now - lastEmitMs >= intervalMs) {
                lastEmitMs = now
                emit()
            }
        }
    }

    fun unloadModelNow() {
        scope.launch { engine.unload() }
    }

    fun clearGpuFallbackFlag() {
        engine.resetGpuProbe()
    }

    fun onBackendPreferenceChanged() {
        engine.resetGpuProbe()
        scope.launch { engine.unload() }
    }

    fun onContextLengthChanged() {
        scope.launch { engine.unload() }
    }

    fun downloadModel(modelId: String, customUrl: String = "") {
        if (_transferState.value.active) return
        transferJob = scope.launch {
            val spec = LocalModelCatalog.byId(modelId)
            val url = customUrl.trim().ifBlank {
                secretStore.current().localLlmCustomUrls[spec.id].orEmpty()
            }.ifBlank { spec.defaultDownloadUrl }
            _transferState.value = ModelTransferState(
                activeModelId = spec.id,
                mode = "download",
                sourceLabel = "从 HuggingFace 下载 ${spec.displayName}",
                totalBytes = spec.approxSizeBytes,
            )
            runCatching {
                storage.downloadFromUrl(spec.id, url) { written, total ->
                    _transferState.value = _transferState.value.copy(
                        transferredBytes = written,
                        totalBytes = total,
                    )
                }
            }.onSuccess {
                refreshInstalledModels()
                secretStore.updateLocalLlmPrefs(enabled = true, modelId = it.spec.id)
                _transferState.value = ModelTransferState()
            }.onFailure { err ->
                if (err !is CancellationException) {
                    _transferState.value = ModelTransferState(error = err.message ?: "下载失败")
                } else {
                    _transferState.value = ModelTransferState()
                }
            }
        }
    }

    fun runBenchmark(modelId: String) {
        if (_benchmarkState.value.running) return
        scope.launch {
            val prefs = secretStore.current()
            _benchmarkState.value = LlmBenchmarkUiState(running = true, modelId = modelId)
            runCatching {
                engine.benchmark(
                    modelId = modelId,
                    backendPref = LocalBackendPreference.fromKey(prefs.localLlmBackend),
                    idleUnloadSec = prefs.localLlmIdleUnloadSec,
                    requestedMaxTokens = prefs.localLlmMaxTokens,
                )
            }.onSuccess { res ->
                _benchmarkState.value = LlmBenchmarkUiState(
                    running = false,
                    modelId = res.modelId,
                    backendUsed = res.backendUsed,
                    loadMs = res.loadMs,
                    ttftMs = res.ttftMs,
                    charsPerSec = res.charsPerSec,
                    sampleText = res.text,
                    gpuFallbackReason = res.gpuFallbackReason,
                )
            }.onFailure { err ->
                _benchmarkState.value = LlmBenchmarkUiState(
                    running = false,
                    modelId = modelId,
                    error = err.message ?: "测速失败",
                )
            }
        }
    }

    private fun toCompactMessages(rows: List<MessageEntity>): List<CompactMessage> {
        val sorted = rows.sortedBy { it.seq }
        val callMeta = HashMap<String, Pair<String, String>>()
        val resultByCall = HashMap<String, UiPart.ToolResult>()
        val decodedBySeq = sorted.associate { entity ->
            val parts = repo.decodeParts(entity.partsJson)
            for (p in parts) {
                when (p) {
                    is UiPart.ToolCall -> {
                        val target = extractToolTargetSummary(p.name, p.inputJson)
                        callMeta[p.callId] = p.name to target
                    }
                    is UiPart.ToolResult -> resultByCall[p.callId] = p
                    else -> Unit
                }
            }
            entity.seq to parts
        }

        return sorted.map { entity ->
            val parts = decodedBySeq[entity.seq].orEmpty()
            val texts = ArrayList<String>()
            val calls = ArrayList<Pair<String, String>>()
            val errors = ArrayList<String>()
            val mediaNames = ArrayList<String>()
            for (p in parts) {
                when (p) {
                    is UiPart.Text -> if (p.text.isNotBlank()) texts += p.text
                    is UiPart.ToolCall -> {
                        val target = callMeta[p.callId]?.second.orEmpty()
                        calls += p.name to target
                    }
                    is UiPart.ToolResult -> {
                        if (p.isError && p.output.isNotBlank()) {
                            errors += p.output
                        }
                    }
                    is UiPart.Media -> mediaNames += p.name.ifBlank { p.kind }
                    is UiPart.Thinking -> Unit // L0 discards thinking traces
                    is UiPart.SystemEvent -> Unit
                }
            }
            CompactMessage(
                seq = entity.seq,
                role = entity.role,
                textParts = texts,
                toolCalls = calls,
                toolErrors = errors,
                mediaNames = mediaNames,
            )
        }
    }

    /**
     * Cached rows of one conversation, newest [limit] only when a limit is given.
     *
     * Rows of another conversation are an earlier chat of the same session: reading them titled a
     * fresh conversation after the old one, so a sid fallback that crosses conversations is dropped.
     */
    private suspend fun loadRows(bridgeId: String, convId: String, sid: String, limit: Int? = null): List<MessageEntity> {
        val cidValid = convId.isNotBlank() && !convId.startsWith("_pending_")
        val byConv = when {
            !cidValid -> emptyList()
            limit == null -> db.messageDao().observeMessages(bridgeId, convId).first()
            else -> db.messageDao().latestMessages(bridgeId, convId, limit).sortedBy { it.seq }
        }
        if (byConv.isNotEmpty() || sid.isBlank()) return byConv
        val bySid = db.messageDao().observeMessagesBySid(bridgeId, sid).first()
            .let { if (limit == null) it else it.takeLast(limit) }
        return if (cidValid && bySid.any { it.convId.isNotBlank() && it.convId != convId }) emptyList() else bySid
    }

    fun requestSmartTitleAsync(
        bridgeId: String,
        sid: String,
        tool: String,
        convId: String,
        force: Boolean = false,
        rows: List<MessageEntity>? = null,
    ) {
        if (bridgeId.isBlank() || sid.isBlank()) return
        val key = aiSessionKey(convId, sid)
        val inflightKey = "$bridgeId:$key"
        if (!force && !inFlightTitleKeys.add(inflightKey)) return

        scope.launch {
            try {
                val prefs = secretStore.current()
                if (!prefs.localLlmEnabled) return@launch
                if (!force && !prefs.localLlmAutoTitle) return@launch
                if (!force && prefs.localLlmPauseLowBattery && engine.isLowBattery()) return@launch
                if (storage.resolveInstalled(prefs.localLlmModelId) == null) return@launch

                val existing = db.sessionAiMetaDao().getOne(bridgeId, key)
                // The caller already holds the messages of this conversation; re-reading the
                // database could fall back to an earlier conversation of the same session.
                val titleRows = rows ?: loadRows(bridgeId, convId, sid)
                if (titleRows.isEmpty()) return@launch
                val compact = toCompactMessages(titleRows)
                val latestSeq = compact.maxOfOrNull { it.seq } ?: 0L
                val minTurns = if (force) 1 else 2
                val meaningfulCount = compact.count { (it.isUser || it.isAssistant) && it.textParts.isNotEmpty() }
                if (meaningfulCount < minTurns) return@launch
                if (!force && existing != null && existing.smartTitle.isNotBlank() && latestSeq - existing.coveredMsgSeq < 6L) {
                    return@launch
                }

                val promptBody = TranscriptCompactor.compactForTitle(compact)
                if (promptBody.isBlank()) return@launch

                val res = engine.generateStreaming(
                    modelId = prefs.localLlmModelId,
                    backendPref = LocalBackendPreference.fromKey(prefs.localLlmBackend),
                    idleUnloadSec = prefs.localLlmIdleUnloadSec,
                    systemPrompt = TranscriptCompactor.TITLE_SYSTEM_PROMPT,
                    userPrompt = TranscriptCompactor.buildTitleUserPrompt(promptBody),
                    priority = if (force) LlmTaskPriority.FOREGROUND else LlmTaskPriority.BACKGROUND,
                    temperature = 0.2,
                    maxOutputTokens = 64,
                    requestedMaxTokens = prefs.localLlmMaxTokens,
                )
                var title = TranscriptCompactor.sanitizeSmartTitle(res.text)
                if (!TranscriptCompactor.isUsableSmartTitle(title)) {
                    // A 1.7B~2B model sometimes answers with a sentence; one stricter pass is cheap
                    // compared with showing a clipped half-sentence for the rest of the session.
                    val retry = runCatching {
                        engine.generateStreaming(
                            modelId = prefs.localLlmModelId,
                            backendPref = LocalBackendPreference.fromKey(prefs.localLlmBackend),
                            idleUnloadSec = prefs.localLlmIdleUnloadSec,
                            systemPrompt = TranscriptCompactor.TITLE_RETRY_SYSTEM_PROMPT,
                            userPrompt = TranscriptCompactor.buildTitleUserPrompt(promptBody),
                            priority = if (force) LlmTaskPriority.FOREGROUND else LlmTaskPriority.BACKGROUND,
                            temperature = 0.1,
                            maxOutputTokens = 32,
                            requestedMaxTokens = prefs.localLlmMaxTokens,
                        )
                    }.getOrNull()
                    title = retry?.let { TranscriptCompactor.sanitizeSmartTitle(it.text) }.orEmpty()
                }
                // Keep the previous title rather than persisting something unusable.
                if (!TranscriptCompactor.isUsableSmartTitle(title)) return@launch
                val cur = db.sessionAiMetaDao().getOne(bridgeId, key) ?: SessionAiMetaEntity(bridgeId = bridgeId, sessionKey = key)
                db.sessionAiMetaDao().upsert(
                    cur.copy(
                        smartTitle = title,
                        // Advance the shared coverage cursor like the summary path does: leaving it
                        // pinned to the first title made the refresh gate depend on whether a
                        // summary happened to run (title frozen after one) or not (title recomputed
                        // on every 6th message).
                        coveredMsgSeq = latestSeq,
                        modelId = res.modelId,
                        updatedMs = System.currentTimeMillis(),
                    ),
                )
            } catch (_: CancellationException) {
                // Preempted by foreground user action; ignore quietly.
            } catch (t: Throwable) {
                android.util.Log.w("SidekickLlm", "smart title failed", t)
            } finally {
                inFlightTitleKeys.remove(inflightKey)
            }
        }
    }

    fun streamConversationSummary(
        bridgeId: String,
        sid: String,
        tool: String,
        convId: String,
        cwd: String,
        mode: AiRefreshMode = AiRefreshMode.OPEN,
    ): Flow<SummaryStreamState> = channelFlow {
        withContext(Dispatchers.IO) {
            val key = aiSessionKey(convId, sid)
            val existing = db.sessionAiMetaDao().getOne(bridgeId, key)
            try {
                val prefs = secretStore.current()
                var rows = loadRows(bridgeId, convId, sid)
                val cachedTouched = existing?.touchedFilesCsv.orEmpty().split(',').filter { it.isNotBlank() }

                if (existing != null && existing.summaryMarkdown.isNotBlank() && mode == AiRefreshMode.OPEN) {
                    val newCount = rows.count { it.seq > existing.coveredMsgSeq }
                    send(
                        SummaryStreamState(
                            cachedUsed = true,
                            hasPendingNewMessages = newCount > 0,
                            newMessageCount = newCount,
                            updatedMs = existing.updatedMs,
                            smartTitle = existing.smartTitle,
                            markdown = existing.summaryMarkdown,
                            touchedFiles = cachedTouched,
                            modelId = existing.modelId,
                        ),
                    )
                    return@withContext
                }

                val installed = storage.resolveInstalled(prefs.localLlmModelId)
                if (installed == null) {
                    send(
                        SummaryStreamState(
                            cachedUsed = existing != null && existing.summaryMarkdown.isNotBlank(),
                            updatedMs = existing?.updatedMs ?: 0L,
                            smartTitle = existing?.smartTitle.orEmpty(),
                            markdown = existing?.summaryMarkdown.orEmpty(),
                            touchedFiles = cachedTouched,
                            missingModel = true,
                            error = "尚未安装端侧模型（${LocalModelCatalog.specs.joinToString(" 或 ") { it.displayName }}），请前往设置从 HuggingFace 下载",
                        ),
                    )
                    return@withContext
                }

                if (rows.isEmpty() && convId.isNotBlank()) {
                    send(SummaryStreamState(fetchingMessages = true, modelId = installed.spec.id))
                    runCatching { repo.fetchMessages(bridgeId, tool, convId, sid = sid) }
                    rows = loadRows(bridgeId, convId, sid)
                }
                if (rows.isEmpty()) {
                    send(SummaryStreamState(error = "该会话暂无结构化消息可供总结", modelId = installed.spec.id))
                    return@withContext
                }

                val isIncremental = mode == AiRefreshMode.INCREMENTAL && !existing?.summaryMarkdown.isNullOrBlank()
                val budget = resolveBudgetForPrefs(prefs, installed)
                val compact = toCompactMessages(rows)
                val compacted = TranscriptCompactor.compactForSummary(
                    messages = compact,
                    existingSummary = if (mode == AiRefreshMode.FULL) "" else existing?.summaryMarkdown.orEmpty(),
                    coveredSeq = if (mode == AiRefreshMode.FULL) 0L else existing?.coveredMsgSeq ?: 0L,
                    maxChars = budget.summaryInputMaxChars,
                )

                val keptMarkdown = if (isIncremental) existing!!.summaryMarkdown else ""
                send(
                    SummaryStreamState(
                        loadingModel = engine.status.value.loadedModelId != installed.spec.id,
                        streaming = true,
                        cachedUsed = isIncremental,
                        updatingIncremental = isIncremental,
                        updatedMs = existing?.updatedMs ?: 0L,
                        smartTitle = existing?.smartTitle.orEmpty(),
                        markdown = keptMarkdown,
                        touchedFiles = compacted.touchedFiles,
                        modelId = installed.spec.id,
                    ),
                )

                val res = generateLocalAnswer(
                    installed = installed,
                    prefs = prefs,
                    systemPrompt = compacted.systemPrompt,
                    userPrompt = compacted.userPrompt,
                    temperature = 0.3,
                    maxOutputTokens = budget.summaryOutputTokens,
                ) { acc ->
                    trySend(
                        SummaryStreamState(
                            loadingModel = false,
                            streaming = true,
                            updatingIncremental = isIncremental,
                            smartTitle = existing?.smartTitle.orEmpty(),
                            markdown = acc,
                            touchedFiles = compacted.touchedFiles,
                            modelId = installed.spec.id,
                            backendUsed = engine.status.value.backendUsed,
                        ),
                    )
                }

                val derivedTitle = existing?.smartTitle?.takeIf { it.isNotBlank() }
                    ?: extractThemeTitle(res.text).takeIf { TranscriptCompactor.isUsableSmartTitle(it) }
                    ?: firstUserGoal(compact)
                val shortDigest = extractShortDigest(res.text)
                val nowMs = System.currentTimeMillis()

                db.sessionAiMetaDao().upsert(
                    SessionAiMetaEntity(
                        bridgeId = bridgeId,
                        sessionKey = key,
                        smartTitle = derivedTitle,
                        shortDigest = shortDigest,
                        summaryMarkdown = res.text,
                        touchedFilesCsv = compacted.touchedFiles.joinToString(","),
                        coveredMsgSeq = compacted.coveredToSeq,
                        modelId = res.modelId,
                        updatedMs = nowMs,
                    ),
                )

                send(
                    SummaryStreamState(
                        loadingModel = false,
                        streaming = false,
                        updatedMs = nowMs,
                        smartTitle = derivedTitle,
                        markdown = res.text,
                        touchedFiles = compacted.touchedFiles,
                        modelId = res.modelId,
                        backendUsed = res.backendUsed,
                        speedCharsPerSec = res.charsPerSec,
                        ttftMs = res.ttftMs,
                        gpuFallbackReason = res.gpuFallbackReason,
                    ),
                )
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                android.util.Log.w("SidekickLlm", "streamConversationSummary failed", t)
                val cachedTouched = existing?.touchedFilesCsv.orEmpty().split(',').filter { it.isNotBlank() }
                send(
                    SummaryStreamState(
                        cachedUsed = !existing?.summaryMarkdown.isNullOrBlank(),
                        updatedMs = existing?.updatedMs ?: 0L,
                        smartTitle = existing?.smartTitle.orEmpty(),
                        markdown = existing?.summaryMarkdown.orEmpty(),
                        touchedFiles = cachedTouched,
                        modelId = existing?.modelId.orEmpty(),
                        error = t.message ?: "生成概要失败",
                    ),
                )
            }
        }
    }

    /**
     * Runs one local-model generation with the streaming plumbing both summary
     * and briefing need: 50ms delta coalescing, backend/timing capture and the
     * GPU->CPU restarted-text reset.
     *
     * The two callers differ only in prompts, temperature and which state object
     * they emit, so the retry/throttle rules live here once. A duplicated copy
     * means a fix to the fallback behaviour has to be made twice.
     */
    private suspend fun generateLocalAnswer(
        installed: InstalledLocalModel,
        prefs: SecretPrefs,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double,
        maxOutputTokens: Int,
        onDelta: (accumulated: String) -> Unit,
    ): LlmGenerationResult {
        val deltaThrottle = DeltaThrottle()
        return engine.generateStreaming(
            modelId = installed.spec.id,
            backendPref = LocalBackendPreference.fromKey(prefs.localLlmBackend),
            idleUnloadSec = prefs.localLlmIdleUnloadSec,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            priority = LlmTaskPriority.FOREGROUND,
            temperature = temperature,
            maxOutputTokens = maxOutputTokens,
            requestedMaxTokens = prefs.localLlmMaxTokens,
            onDelta = { acc -> deltaThrottle.tryEmit(acc) { onDelta(acc) } },
        )
    }

    fun streamWorkstationBriefing(
        bridgeId: String,
        mode: AiRefreshMode = AiRefreshMode.OPEN,
    ): Flow<BriefingStreamState> = channelFlow {
        withContext(Dispatchers.IO) {
            val existing = db.sessionAiMetaDao().getOne(bridgeId, WORKSTATION_BRIEFING_KEY)
            var sessionsSnapshot: List<SessionEntity> = emptyList()
            var approvalCount = 0
            var inputCount = 0
            var workingCount = 0
            var idleCount = 0
            try {
                val prefs = secretStore.current()
                val installed = storage.resolveInstalled(prefs.localLlmModelId)
                val budget = resolveBudgetForPrefs(prefs, installed)
                val allSessions = db.sessionDao().listByBridge(bridgeId)
                val candidates = allSessions.filter { it.live }.ifEmpty { allSessions.take(8) }
                val nowMs = System.currentTimeMillis()
                val liveMap = notifier.liveActivities.value
                val aiMetas = db.sessionAiMetaDao().listByBridge(bridgeId)
                    .filter { it.sessionKey != WORKSTATION_BRIEFING_KEY }
                    .associateBy { it.sessionKey }

                val built = ArrayList<Triple<SessionEntity, BriefingSessionDigest, SessionActivityState>>(candidates.size)

                for (s in candidates) {
                    val live = liveMap["$bridgeId:${s.sid}"] ?: s.toFallbackActivity()
                    when (live.state) {
                        SessionActivityState.APPROVAL -> approvalCount++
                        SessionActivityState.INPUT -> inputCount++
                        SessionActivityState.WORKING -> workingCount++
                        SessionActivityState.IDLE, SessionActivityState.ERROR -> idleCount++
                    }
                    // One key only: a sid row holds an earlier chat's title and digest, so reading it
                    // after the conversation id is known puts month-old text in the briefing.
                    val meta = metaKeyFor(s.convId.orEmpty(), s.sid)?.let { aiMetas[it] }
                    val title = meta?.smartTitle?.takeIf { it.isNotBlank() } ?: s.title ?: s.sid
                    val stateLabel = when (live.state) {
                        SessionActivityState.APPROVAL -> "等待审批"
                        SessionActivityState.INPUT -> "等待回答"
                        SessionActivityState.WORKING -> "工作中"
                        SessionActivityState.ERROR -> "异常中断"
                        SessionActivityState.IDLE -> "空闲"
                    }
                    val isRecentIdle = live.state == SessionActivityState.IDLE &&
                        s.lastActivityMs > 0L &&
                        (nowMs - s.lastActivityMs) <= 24L * 3_600_000L
                    val digestText = when (live.state) {
                        SessionActivityState.IDLE -> {
                            // Recent idle sessions (<=24h) contribute a compact outcome snippet so
                            // "近期已完成" stays grounded in facts; older idle sessions stay title-only.
                            if (!isRecentIdle) {
                                ""
                            } else {
                                meta?.shortDigest?.takeIf { it.isNotBlank() }?.take(budget.idleDigestMaxChars) ?: run {
                                    val rows = loadRows(bridgeId, s.convId.orEmpty(), s.sid, limit = budget.idleRowLimit)
                                    if (rows.isEmpty()) ""
                                    else TranscriptCompactor.extractBriefingDigest(
                                        messages = toCompactMessages(rows),
                                        stateLabel = stateLabel,
                                        statusText = "",
                                        maxChars = budget.idleDigestMaxChars,
                                    )
                                }
                            }
                        }
                        SessionActivityState.APPROVAL, SessionActivityState.INPUT, SessionActivityState.ERROR -> {
                            // Live blockers/errors must inspect fresh rows so stale cached summaries
                            // never mask the active tool error or pending approval command.
                            val rows = loadRows(bridgeId, s.convId.orEmpty(), s.sid, limit = budget.urgentRowLimit)
                            val liveDigest = TranscriptCompactor.extractBriefingDigest(
                                messages = toCompactMessages(rows),
                                stateLabel = stateLabel,
                                statusText = live.statusText,
                                maxChars = budget.urgentDigestMaxChars,
                            )
                            liveDigest.ifBlank { meta?.shortDigest.orEmpty() }
                        }
                        SessionActivityState.WORKING -> {
                            val rows = loadRows(bridgeId, s.convId.orEmpty(), s.sid, limit = budget.workingRowLimit)
                            val liveDigest = if (rows.isNotEmpty()) {
                                TranscriptCompactor.extractBriefingDigest(
                                    messages = toCompactMessages(rows),
                                    stateLabel = stateLabel,
                                    statusText = live.statusText,
                                    maxChars = budget.workingDigestMaxChars,
                                )
                            } else {
                                ""
                            }
                            liveDigest.ifBlank { meta?.shortDigest.orEmpty() }.ifBlank { live.statusText }
                        }
                    }
                    built += Triple(
                        s,
                        BriefingSessionDigest(
                            bridgeId = bridgeId,
                            sid = s.sid,
                            tool = s.tool,
                            title = title,
                            stateLabel = stateLabel,
                            cwd = s.cwd,
                            digest = digestText,
                            sinceLabel = TranscriptCompactor.formatAgeLabel(nowMs, s.lastActivityMs),
                        ),
                        live.state,
                    )
                }

                // Briefing order doubles as the [n] numbering the model uses and as the order of the
                // "快速直达会话" buttons, so anything waiting on the user comes first and idle last.
                val ordered = built
                    .sortedWith(
                        compareBy<Triple<SessionEntity, BriefingSessionDigest, SessionActivityState>> {
                            briefingStatePriority(it.third)
                        }.thenByDescending { it.first.lastActivityMs },
                    )
                    .take(budget.briefingMaxSessions)
                val sessions = ordered.map { it.first }
                val digests = ordered.map { it.second }
                sessionsSnapshot = sessions
                val entryFingerprints = digests.associate { it.sid to TranscriptCompactor.briefingEntryFingerprint(it) }
                val storedFingerprints = TranscriptCompactor.decodeBriefingFingerprints(
                    existing?.touchedFilesCsv?.substringAfter('\n', "").orEmpty(),
                )

                val snapshotFingerprint = computeBriefingFingerprint(digests)

                if (existing != null && existing.summaryMarkdown.isNotBlank() && mode == AiRefreshMode.OPEN) {
                    send(
                        BriefingStreamState(
                            cachedUsed = true,
                            hasPendingUpdates = existing.shortDigest != snapshotFingerprint,
                            cachedUpdatedMs = existing.updatedMs,
                            markdown = existing.summaryMarkdown,
                            sessionCount = sessions.size,
                            approvalCount = approvalCount,
                            inputCount = inputCount,
                            workingCount = workingCount,
                            idleCount = idleCount,
                            sessions = sessions,
                            modelId = existing.modelId,
                            backendUsed = existing.touchedFilesCsv.substringBefore('\n'),
                        ),
                    )
                    return@withContext
                }

                if (installed == null) {
                    send(
                        BriefingStreamState(
                            cachedUsed = existing != null && existing.summaryMarkdown.isNotBlank(),
                            cachedUpdatedMs = existing?.updatedMs ?: 0L,
                            markdown = existing?.summaryMarkdown.orEmpty(),
                            sessionCount = sessions.size,
                            approvalCount = approvalCount,
                            inputCount = inputCount,
                            workingCount = workingCount,
                            idleCount = idleCount,
                            sessions = sessions,
                            missingModel = true,
                            error = "尚未安装端侧模型，请先在设置中从 HuggingFace 下载",
                        ),
                    )
                    return@withContext
                }

                if (digests.isEmpty()) {
                    send(
                        BriefingStreamState(
                            sessions = emptyList(),
                            error = "当前工作站暂无可汇总的会话",
                            modelId = installed.spec.id,
                        ),
                    )
                    return@withContext
                }

                val activeSids = digests.mapTo(HashSet()) { it.sid }
                val allBySid = allSessions.associateBy { it.sid }
                val endedTitlesBySid = storedFingerprints.keys
                    .filter { it !in activeSids }
                    .mapNotNull { sid ->
                        val s = allBySid[sid]
                        val metaTitle = s?.let { metaKeyFor(it.convId.orEmpty(), it.sid) }?.let { aiMetas[it]?.smartTitle }
                            ?: aiMetas[sid]?.smartTitle
                        val resolved = metaTitle?.takeIf { it.isNotBlank() } ?: s?.title?.takeIf { it.isNotBlank() }
                        resolved?.let { sid to it }
                    }
                    .toMap()

                val isIncrementalRequested = mode == AiRefreshMode.INCREMENTAL && !existing?.summaryMarkdown.isNullOrBlank()
                val changedEntries = if (isIncrementalRequested && storedFingerprints.isNotEmpty()) {
                    digests.filter { storedFingerprints[it.sid] != entryFingerprints[it.sid] }
                } else {
                    emptyList()
                }
                val canIncremental = isIncrementalRequested && (
                    if (storedFingerprints.isEmpty()) {
                        digests.size <= budget.briefingBatchMaxSessions
                    } else {
                        changedEntries.size <= budget.briefingBatchMaxSessions &&
                            TranscriptCompactor.partitionForWorkstationBriefing(
                                entries = changedEntries,
                                maxCharsPerBatch = (budget.briefingIncrementalMaxChars - budget.briefingExistingKeepChars - 420).coerceAtLeast(600),
                                maxSessionsPerBatch = budget.briefingBatchMaxSessions,
                                maxBatches = 2,
                            ).size <= 1
                    }
                )
                val batches = if (canIncremental) {
                    emptyList()
                } else {
                    TranscriptCompactor.partitionForWorkstationBriefing(
                        entries = digests,
                        maxCharsPerBatch = budget.briefingInputMaxChars,
                        maxSessionsPerBatch = budget.briefingBatchMaxSessions,
                        maxBatches = budget.briefingMaxBatches,
                    )
                }

                val isIncremental = canIncremental
                val keptMarkdown = if (isIncremental) existing!!.summaryMarkdown else ""
                val initialProgressNote = if (!isIncremental && batches.size > 1) {
                    "正在分批汇总（1/${batches.size} 批，共 ${digests.size} 个会话）…"
                } else {
                    ""
                }
                send(
                    BriefingStreamState(
                        loadingModel = engine.status.value.loadedModelId != installed.spec.id,
                        streaming = true,
                        cachedUsed = isIncremental,
                        updatingIncremental = isIncremental,
                        cachedUpdatedMs = existing?.updatedMs ?: 0L,
                        markdown = keptMarkdown,
                        progressNote = initialProgressNote,
                        sessionCount = sessions.size,
                        approvalCount = approvalCount,
                        inputCount = inputCount,
                        workingCount = workingCount,
                        idleCount = idleCount,
                        sessions = sessions,
                        modelId = installed.spec.id,
                        backendUsed = if (isIncremental) existing?.touchedFilesCsv?.substringBefore('\n').orEmpty() else "",
                        contextMaxTokens = engine.status.value.activeMaxTokens,
                    ),
                )

                val fullSystemPrompt = """你是一个手机端远程开发工作站简报助手。请用中文输出一份一眼看清重点的工作站全局简报，严格分为以下小节（无内容的小节可略过）：
### 需优先处理
（列出等待审批或异常中断的会话、具体卡点）
### 进行中
（列出正在工作的会话进度）
### 近期已完成
（简要列出空闲/已完成会话的关键成果）
禁止编造未提供的事实。直接用会话标题自然表述，绝不输出 sid 或内部编号。"""

                val incSystemPrompt = """你是一个手机端远程开发工作站简报助手。请结合历史简报与最新工作站状态，增量合并并输出更新后的简洁中文简报（无内容的小节可略过）：
### 需优先处理
（列出等待审批或异常中断的会话、具体卡点）
### 进行中
（列出正在工作的会话进度）
### 近期已完成
（简要列出空闲/已完成会话的关键成果）
禁止编造未提供的事实。未变化的会话沿用上次描述，只改写“变化或新增的会话”里列出的行。直接用会话标题自然表述，绝不输出 sid 或内部编号。"""

                val res = when {
                    isIncremental -> {
                        val promptInput = TranscriptCompactor.compactForWorkstationBriefingIncremental(
                            existingBriefing = existing!!.summaryMarkdown,
                            entries = digests,
                            previousFingerprints = storedFingerprints,
                            maxChars = budget.briefingIncrementalMaxChars,
                            endedTitlesBySid = endedTitlesBySid,
                            existingMaxChars = budget.briefingExistingKeepChars,
                        )
                        val userPrompt = "请基于上次简报并结合当前 ${digests.size} 个会话的最新状态，输出增量更新后的简报：\n\n$promptInput"
                        generateLocalAnswer(
                            installed = installed,
                            prefs = prefs,
                            systemPrompt = incSystemPrompt,
                            userPrompt = userPrompt,
                            temperature = 0.25,
                            maxOutputTokens = budget.briefingOutputTokens,
                        ) { acc ->
                            trySend(
                                BriefingStreamState(
                                    loadingModel = false,
                                    streaming = true,
                                    updatingIncremental = true,
                                    markdown = acc,
                                    sessionCount = sessions.size,
                                    approvalCount = approvalCount,
                                    inputCount = inputCount,
                                    workingCount = workingCount,
                                    idleCount = idleCount,
                                    sessions = sessions,
                                    modelId = installed.spec.id,
                                    backendUsed = engine.status.value.backendUsed,
                                    contextMaxTokens = engine.status.value.activeMaxTokens,
                                ),
                            )
                        }
                    }

                    batches.size <= 1 -> {
                        val promptInput = TranscriptCompactor.compactForWorkstationBriefing(
                            entries = digests,
                            maxChars = budget.briefingInputMaxChars,
                        )
                        val userPrompt = "以下是当前工作站的 ${digests.size} 个会话快照，请生成全局简报：\n\n$promptInput"
                        generateLocalAnswer(
                            installed = installed,
                            prefs = prefs,
                            systemPrompt = fullSystemPrompt,
                            userPrompt = userPrompt,
                            temperature = 0.25,
                            maxOutputTokens = budget.briefingOutputTokens,
                        ) { acc ->
                            trySend(
                                BriefingStreamState(
                                    loadingModel = false,
                                    streaming = true,
                                    updatingIncremental = false,
                                    markdown = acc,
                                    sessionCount = sessions.size,
                                    approvalCount = approvalCount,
                                    inputCount = inputCount,
                                    workingCount = workingCount,
                                    idleCount = idleCount,
                                    sessions = sessions,
                                    modelId = installed.spec.id,
                                    backendUsed = engine.status.value.backendUsed,
                                    contextMaxTokens = engine.status.value.activeMaxTokens,
                                ),
                            )
                        }
                    }

                    else -> {
                        val mapSystemPrompt = """你是工作站分批简报提炼助手。请从当前批次会话快照中提炼高信号要点，分以下三类简明列出（无内容的小节略过）：
### 需优先处理
### 进行中
### 近期已完成
禁止编造未提供的事实。直接用会话标题表述，绝不输出 sid 或内部编号。"""
                        val batchSummaries = ArrayList<String>(batches.size)
                        batches.forEachIndexed { idx, batch ->
                            send(
                                BriefingStreamState(
                                    loadingModel = engine.status.value.loadedModelId != installed.spec.id,
                                    streaming = true,
                                    markdown = "",
                                    progressNote = "正在分批汇总（${idx + 1}/${batches.size} 批，共 ${digests.size} 个会话）…",
                                    sessionCount = sessions.size,
                                    approvalCount = approvalCount,
                                    inputCount = inputCount,
                                    workingCount = workingCount,
                                    idleCount = idleCount,
                                    sessions = sessions,
                                    modelId = installed.spec.id,
                                    backendUsed = engine.status.value.backendUsed,
                                    contextMaxTokens = engine.status.value.activeMaxTokens,
                                ),
                            )
                            val batchSnapshot = TranscriptCompactor.compactForWorkstationBriefing(
                                entries = batch,
                                maxChars = budget.briefingInputMaxChars,
                            )
                            val mapRes = generateLocalAnswer(
                                installed = installed,
                                prefs = prefs,
                                systemPrompt = mapSystemPrompt,
                                userPrompt = "以下是第 ${idx + 1}/${batches.size} 批工作站会话快照（${batch.size} 个会话），请提炼要点：\n\n$batchSnapshot",
                                temperature = 0.2,
                                maxOutputTokens = budget.briefingMapOutputTokens,
                                onDelta = {},
                            )
                            if (mapRes.text.isNotBlank()) {
                                batchSummaries += mapRes.text
                            }
                        }

                        send(
                            BriefingStreamState(
                                loadingModel = false,
                                streaming = true,
                                markdown = "",
                                progressNote = "正在合并 ${batches.size} 批要点生成最终简报…",
                                sessionCount = sessions.size,
                                approvalCount = approvalCount,
                                inputCount = inputCount,
                                workingCount = workingCount,
                                idleCount = idleCount,
                                sessions = sessions,
                                modelId = installed.spec.id,
                                backendUsed = engine.status.value.backendUsed,
                                contextMaxTokens = engine.status.value.activeMaxTokens,
                            ),
                        )
                        val reduceUserPrompt = TranscriptCompactor.compactForWorkstationBriefingReduce(
                            batchSummaries = batchSummaries,
                            totalSessions = digests.size,
                            maxChars = budget.briefingInputMaxChars,
                        )
                        generateLocalAnswer(
                            installed = installed,
                            prefs = prefs,
                            systemPrompt = fullSystemPrompt,
                            userPrompt = reduceUserPrompt,
                            temperature = 0.25,
                            maxOutputTokens = budget.briefingOutputTokens,
                        ) { acc ->
                            trySend(
                                BriefingStreamState(
                                    loadingModel = false,
                                    streaming = true,
                                    markdown = acc,
                                    progressNote = "",
                                    sessionCount = sessions.size,
                                    approvalCount = approvalCount,
                                    inputCount = inputCount,
                                    workingCount = workingCount,
                                    idleCount = idleCount,
                                    sessions = sessions,
                                    modelId = installed.spec.id,
                                    backendUsed = engine.status.value.backendUsed,
                                    contextMaxTokens = engine.status.value.activeMaxTokens,
                                ),
                            )
                        }
                    }
                }

                val savedAtMs = System.currentTimeMillis()
                db.sessionAiMetaDao().upsert(
                    SessionAiMetaEntity(
                        bridgeId = bridgeId,
                        sessionKey = WORKSTATION_BRIEFING_KEY,
                        smartTitle = "",
                        shortDigest = snapshotFingerprint,
                        summaryMarkdown = res.text,
                        touchedFilesCsv = res.backendUsed + "\n" + TranscriptCompactor.encodeBriefingFingerprints(entryFingerprints),
                        coveredMsgSeq = sessions.size.toLong(),
                        modelId = res.modelId,
                        updatedMs = savedAtMs,
                    ),
                )

                send(
                    BriefingStreamState(
                        loadingModel = false,
                        streaming = false,
                        cachedUsed = false,
                        hasPendingUpdates = false,
                        cachedUpdatedMs = savedAtMs,
                        markdown = res.text,
                        progressNote = "",
                        sessionCount = sessions.size,
                        approvalCount = approvalCount,
                        inputCount = inputCount,
                        workingCount = workingCount,
                        idleCount = idleCount,
                        sessions = sessions,
                        modelId = res.modelId,
                        backendUsed = res.backendUsed,
                        contextMaxTokens = res.maxTokensUsed,
                        speedCharsPerSec = res.charsPerSec,
                        gpuFallbackReason = res.gpuFallbackReason,
                    ),
                )
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                android.util.Log.w("SidekickLlm", "streamWorkstationBriefing failed", t)
                send(
                    BriefingStreamState(
                        cachedUsed = !existing?.summaryMarkdown.isNullOrBlank(),
                        cachedUpdatedMs = existing?.updatedMs ?: 0L,
                        markdown = existing?.summaryMarkdown.orEmpty(),
                        sessionCount = sessionsSnapshot.size,
                        approvalCount = approvalCount,
                        inputCount = inputCount,
                        workingCount = workingCount,
                        idleCount = idleCount,
                        sessions = sessionsSnapshot,
                        modelId = existing?.modelId.orEmpty(),
                        backendUsed = existing?.touchedFilesCsv?.substringBefore('\n').orEmpty(),
                        error = t.message ?: "生成工作站简报失败",
                    ),
                )
            }
        }
    }

    private fun computeBriefingFingerprint(digests: List<BriefingSessionDigest>): String {
        val raw = digests.sortedBy { it.sid }.joinToString("\n") { d ->
            "${d.sid}|${d.stateLabel}|${d.title}|${d.digest.take(120)}"
        }
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }

    fun askBriefingFollowUp(
        bridgeId: String,
        briefingMarkdown: String,
        priorTurns: List<Pair<String, String>>,
        question: String,
    ): Flow<FollowUpStreamState> = channelFlow {
        withContext(Dispatchers.IO) {
            val toolLogs = ArrayList<String>()
            try {
                val prefs = secretStore.current()
                val installed = storage.resolveInstalled(prefs.localLlmModelId)
                if (installed == null) {
                    send(FollowUpStreamState(error = "请先安装端侧模型"))
                    return@withContext
                }

                val allSessions = db.sessionDao().listByBridge(bridgeId)
                val liveMap = notifier.liveActivities.value
                val orderedSessions = allSessions.sortedWith(
                    compareByDescending<SessionEntity> { it.live }
                        .thenBy { s ->
                            val st = (liveMap["$bridgeId:${s.sid}"] ?: s.toFallbackActivity()).state
                            briefingStatePriority(st)
                        }
                        .thenByDescending { it.lastActivityMs },
                )
                val aiTitles = db.sessionAiMetaDao().listByBridge(bridgeId)
                    .filter { it.sessionKey != WORKSTATION_BRIEFING_KEY }
                    .mapNotNull { meta -> meta.smartTitle.trim().takeIf { it.isNotEmpty() }?.let { meta.sessionKey to it } }
                    .toMap()

                val budget = resolveBudgetForPrefs(prefs, installed)
                val tools = WorkstationBriefingTools(
                    bridgeId = bridgeId,
                    db = db,
                    decodeParts = repo::decodeParts,
                    orderedSessions = orderedSessions,
                    aiTitles = aiTitles,
                    onStep = { step ->
                        synchronized(toolLogs) { toolLogs += step }
                    },
                    onRequestSend = { request -> queuePendingSend(request) },
                    toolListMaxChars = budget.toolListMaxChars,
                    toolDetailMaxChars = budget.toolDetailMaxChars,
                )

                send(FollowUpStreamState(running = true))

                // Micro-compaction for multi-turn follow-up: capped question + budget-packed
                // prior turns around the current briefing (see TranscriptCompactor.buildFollowUpPrompt).
                val built = TranscriptCompactor.buildFollowUpPrompt(
                    briefingMarkdown = briefingMarkdown,
                    priorTurns = priorTurns,
                    question = question,
                    maxChars = budget.followUpContextMaxChars,
                    questionMaxChars = budget.followUpQuestionMaxChars,
                    maxPriorTurns = budget.followUpMaxPriorTurns,
                    briefingMaxChars = budget.followUpBriefingMaxChars,
                )
                val contextPrompt = built.userPrompt

                val deltaThrottle = DeltaThrottle()
                val res = engine.generateStreaming(
                    modelId = installed.spec.id,
                    backendPref = LocalBackendPreference.fromKey(prefs.localLlmBackend),
                    idleUnloadSec = prefs.localLlmIdleUnloadSec,
                    systemPrompt = "你是工作站简报的本地下钻助手。如果简报里细节不足以回答，可调用只读工具查询具体会话详情、报错或改动文件（只读工具最多 4 次，同样的调用重复一次不会带来新信息），只基于查到的真实内容用简明中文作答。" +
                        "被问到「这件事该交给哪个会话」时，先调用 listSessionsWithState，再回答「建议：会话标题 — 一句理由」，不要自己发消息。" +
                        "提及会话时直接写会话标题，绝不输出 sid 或内部编号。" +
                        "只有用户明确要求「把这段话发给某个会话」时才调用 requestSendToSession；它只会生成待确认卡片，不会发送。" +
                        "绝不能声称消息已发送、已提交或已转达，只能说已生成待确认请求、等待用户确认。",
                    userPrompt = contextPrompt,
                    priority = LlmTaskPriority.FOREGROUND,
                    toolSets = listOf(tools),
                    temperature = 0.25,
                    // Tool-call JSON plus the answer has to fit: 420 tokens truncated answers
                    // mid-sentence once the model had called two tools.
                    maxOutputTokens = budget.followUpOutputTokens,
                    requestedMaxTokens = prefs.localLlmMaxTokens,
                    onDelta = { acc ->
                        deltaThrottle.tryEmit(acc) {
                            val snapshot = synchronized(toolLogs) { toolLogs.toList() }
                            trySend(
                                FollowUpStreamState(
                                    running = true,
                                    toolLogs = snapshot,
                                    answerMarkdown = acc,
                                ),
                            )
                        }
                    },
                )

                val finalLogs = synchronized(toolLogs) { toolLogs.toList() }
                send(
                    FollowUpStreamState(
                        running = false,
                        toolLogs = finalLogs,
                        answerMarkdown = res.text.ifBlank { "未查到更多相关信息" },
                    ),
                )
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                android.util.Log.w("SidekickLlm", "askBriefingFollowUp failed", t)
                val finalLogs = synchronized(toolLogs) { toolLogs.toList() }
                send(FollowUpStreamState(toolLogs = finalLogs, error = t.message ?: "追问推理失败"))
            }
        }
    }

    private fun firstUserGoal(messages: List<CompactMessage>): String {
        val goal = messages.firstOrNull { it.isUser }
            ?.textParts
            ?.joinToString(" ")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        return TranscriptCompactor.sanitizeSmartTitle(goal)
    }

    private fun extractThemeTitle(summaryMd: String): String {
        val lines = summaryMd.lines().map { it.trim() }
        val themeIdx = lines.indexOfFirst { it.startsWith("### 主题") || it.startsWith("## 主题") }
        val candidate = if (themeIdx >= 0) {
            lines.drop(themeIdx + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }.orEmpty()
        } else {
            lines.firstOrNull { it.isNotBlank() && !it.startsWith("#") }.orEmpty()
        }
        return TranscriptCompactor.sanitizeSmartTitle(candidate)
    }

    private fun extractShortDigest(summaryMd: String): String {
        val plain = summaryMd
            .replace(Regex("###\\s+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (plain.length > 160) plain.take(159) + "…" else plain
    }

    private class WorkstationBriefingTools(
        private val bridgeId: String,
        private val db: SidekickDatabase,
        private val decodeParts: (String) -> List<UiPart>,
        private val orderedSessions: List<SessionEntity>,
        private val aiTitles: Map<String, String>,
        private val onStep: (String) -> Unit,
        private val onRequestSend: (PendingSessionSend) -> Unit,
        private val toolListMaxChars: Int = 1800,
        private val toolDetailMaxChars: Int = 500,
    ) : ToolSet {
        private val ledger = ToolCallLedger(maxReads = MAX_READ_TOOL_CALLS, maxWrites = MAX_WRITE_TOOL_CALLS)

        private fun allSessions(): List<SessionEntity> = orderedSessions

        /**
         * The single meta key for a session: the conversation id once the provider assigned one, the
         * session id only before that. The two are never mixed, because a sid row survives the rebind
         * and describes an earlier chat.
         */
        private fun metaKeyOf(s: SessionEntity): String =
            s.convId?.takeIf { it.isNotBlank() && !it.startsWith("_pending_") } ?: s.sid

        /** The name the model was shown for a session: its smart title, else the bridge's own. */
        private fun labelOf(s: SessionEntity): String =
            aiTitles[metaKeyOf(s)]
                ?: s.title?.takeIf { it.isNotBlank() }
                ?: s.sid

        private fun fuzzyMatches(sessions: List<SessionEntity>, q: String): List<SessionEntity> {
            return sessions.filter { s ->
                s.sid.contains(q, ignoreCase = true) ||
                    s.convId?.contains(q, ignoreCase = true) == true ||
                    s.title?.contains(q, ignoreCase = true) == true ||
                    // Only the key the session is on right now: a stale sid title belongs to an
                    // earlier chat and would make an unrelated session answer to that name.
                    aiTitles[metaKeyOf(s)]?.contains(q, ignoreCase = true) == true
            }
        }

        private fun resolveSession(sidOrConvId: String): SessionEntity? {
            val raw = sidOrConvId.trim().trim('[', ']', '【', '】', '「', '」', '《', '》', ' ')
            if (raw.isEmpty()) return null
            val sessions = allSessions()
            sessions.firstOrNull { it.sid == raw || it.convId == raw }?.let { return it }
            sessions.firstOrNull { s ->
                val key = metaKeyOf(s)
                aiTitles[key]?.equals(raw, ignoreCase = true) == true ||
                    s.title?.equals(raw, ignoreCase = true) == true
            }?.let { return it }
            // A fuzzy title match is only safe when it is unambiguous: with two sessions named
            // "sidekick" a queued send must never point at the wrong one.
            return fuzzyMatches(sessions, raw).singleOrNull()
        }

        /** Names the candidates instead of failing silently when a reference matches several sessions. */
        private fun notFoundMessage(rawRef: String): String {
            val q = rawRef.trim().trim('[', ']', '【', '】', ' ')
            val fuzzy = fuzzyMatches(allSessions(), q)
            if (fuzzy.size <= 1) return "未找到会话 $q。"
            val names = fuzzy.take(4).map { labelOf(it) }
            return "「$q」匹配到多个会话：${names.joinToString("；")}。请用更完整的标题重新调用。"
        }

        /** The newest [limit] cached rows of a session, oldest first. */
        private suspend fun recentRows(sess: SessionEntity, rawRef: String, limit: Int): List<MessageEntity> {
            val conv = sess.convId?.takeIf { it.isNotBlank() } ?: rawRef.trim()
            val byConv = db.messageDao().latestMessages(bridgeId, conv, limit)
            if (byConv.isNotEmpty()) return byConv.asReversed()
            return db.messageDao().observeMessagesBySid(bridgeId, sess.sid).first().takeLast(limit)
        }

        /** Runs one read tool under the read budget; an identical repeat answers from the cache. */
        private suspend fun readTool(label: String, key: String, produce: suspend () -> String): String {
            ledger.cached(key)?.let {
                onStep("$label（复用上次结果）")
                return it
            }
            if (!ledger.tryRead()) return READ_BUDGET_EXHAUSTED
            onStep(label)
            return produce().also { ledger.remember(key, it) }
        }

        @Tool(description = "列出当前工作站所有会话的标题、工具、工作目录、状态与最近改动文件，用于判断某项工作适合交给哪个会话（只读）")
        fun listSessionsWithState(): String = runBlocking(Dispatchers.IO) {
            readTool("列出全部会话状态", "listSessionsWithState") {
                val sessions = allSessions()
                if (sessions.isEmpty()) return@readTool "当前工作站没有会话。"
                val lines = sessions.map { sess ->
                    val conv = sess.convId?.takeIf { it.isNotBlank() } ?: sess.sid
                    // Only the tail matters for state, last user turn and recent files; reading
                    // every full transcript made this the slowest tool of the agent.
                    val rows = db.messageDao().latestMessages(bridgeId, conv, LIST_ROW_LIMIT)
                        .ifEmpty { db.messageDao().observeMessagesBySid(bridgeId, sess.sid).first().takeLast(LIST_ROW_LIMIT) }
                    val compact = rows.sortedBy { it.seq }.map { r ->
                    val parts = decodeParts(r.partsJson)
                    CompactMessage(
                        seq = r.seq,
                        role = r.role,
                        textParts = parts.filterIsInstance<UiPart.Text>().map { it.text },
                        toolCalls = parts.filterIsInstance<UiPart.ToolCall>().map {
                            it.name to extractToolTargetSummary(it.name, it.inputJson)
                        },
                    )
                }
                val files = TranscriptCompactor.extractTouchedFiles(compact, limit = 6)
                val lastUser = compact.lastOrNull { it.isUser }
                    ?.textParts?.joinToString(" ")?.replace(Regex("\\s+"), " ")?.trim()?.take(60).orEmpty()
                buildString {
                    append(labelOf(sess))
                    append(" · tool=${sess.tool} · cwd=${sess.cwd}")
                    sess.statusText?.takeIf { it.isNotBlank() }?.let { append(" · status=$it") }
                    if (files.isNotEmpty()) append(" · files=${files.joinToString(", ")}")
                    if (lastUser.isNotBlank()) append(" · lastUser=$lastUser")
                    }
                }
                TranscriptCompactor.compactToolOutputForChat(lines.joinToString("\n"), maxChars = toolListMaxChars)
            }
        }

        @Tool(description = "请求把一段消息发给指定会话。只会生成一张待确认卡片，不会立即发送；用户点击发送后才真正发出")
        fun requestSendToSession(
            @ToolParam(description = "会话 sid、convId 或标题关键字") sessionRef: String,
            @ToolParam(description = "要发给该会话的完整消息文本") message: String,
        ): String = runBlocking(Dispatchers.IO) {
            val text = message.trim()
            if (text.isEmpty()) return@runBlocking "消息内容为空，未生成待确认请求。"
            val key = "requestSendToSession|${sessionRef.trim()}|$text"
            // A repeated request must not queue a second card for the same message.
            ledger.cached(key)?.let {
                onStep("生成发给会话 $sessionRef 的待确认消息（复用上次结果）")
                return@runBlocking it
            }
            if (!ledger.tryWrite()) return@runBlocking WRITE_BUDGET_EXHAUSTED
            onStep("生成发给会话 $sessionRef 的待确认消息")
            val capped = if (text.length > 2000) text.take(2000) else text
            val sess = resolveSession(sessionRef)
                ?: return@runBlocking notFoundMessage(sessionRef) + "未生成待确认请求。"
            onRequestSend(
                PendingSessionSend(
                    id = java.util.UUID.randomUUID().toString(),
                    bridgeId = bridgeId,
                    sid = sess.sid,
                    tool = sess.tool,
                    title = labelOf(sess),
                    text = capped,
                    createdMs = System.currentTimeMillis(),
                ),
            )
            val reply = "已生成待确认的发送请求，尚未发送。目标：${labelOf(sess)}（${sess.tool}）。" +
                "请告诉用户：消息已排队，等待用户在卡片上确认；不要声称已发送。"
            ledger.remember(key, reply)
            reply
        }

        @Tool(description = "读取指定会话最近的对话细节（已压缩）")
        fun getSessionDetail(
            @ToolParam(description = "会话 sid、convId 或标题关键字") sessionRef: String,
        ): String = runBlocking(Dispatchers.IO) {
            val q = sessionRef.trim()
            readTool("读取会话 $q 最近细节", "getSessionDetail|$q") {
                val sess = resolveSession(q) ?: return@readTool notFoundMessage(q)
                val rows = recentRows(sess, q, DETAIL_ROW_LIMIT)
                if (rows.isEmpty()) return@readTool "未找到会话 $q 的本地缓存消息。"
                val tail = rows.sortedBy { it.seq }.takeLast(DETAIL_ROW_LIMIT).mapNotNull { row ->
                    val txt = decodeParts(row.partsJson)
                        .filterIsInstance<UiPart.Text>()
                        .joinToString(" ") { it.text.trim() }
                    if (txt.isBlank()) null else "${row.role}: $txt"
                }.joinToString("\n")
                val header = "[${labelOf(sess)} · ${sess.cwd}] "
                TranscriptCompactor.compactToolOutputForChat(header + tail, maxChars = toolDetailMaxChars)
            }
        }

        @Tool(description = "查看指定会话最近的工具报错与异常输出")
        fun getSessionErrors(
            @ToolParam(description = "会话 sid、convId 或标题关键字") sessionRef: String,
        ): String = runBlocking(Dispatchers.IO) {
            val q = sessionRef.trim()
            readTool("排查会话 $q 报错日志", "getSessionErrors|$q") {
                val sess = resolveSession(q) ?: return@readTool notFoundMessage(q)
                val rows = recentRows(sess, q, ERROR_ROW_LIMIT)
                val errs = ArrayList<String>()
                for (r in rows.sortedBy { it.seq }.takeLast(ERROR_ROW_LIMIT)) {
                    for (p in decodeParts(r.partsJson)) {
                        if (p is UiPart.ToolResult && p.isError && p.output.isNotBlank()) {
                            errs += p.output.trim()
                        }
                    }
                }
                if (errs.isEmpty()) "会话 $q 近期没有工具报错记录。"
                else TranscriptCompactor.compactToolOutputForChat(errs.takeLast(3).joinToString("\n---\n"), maxChars = toolDetailMaxChars)
            }
        }

        @Tool(description = "列出指定会话中修改或涉及的文件路径")
        fun getSessionFiles(
            @ToolParam(description = "会话 sid、convId 或标题关键字") sessionRef: String,
        ): String = runBlocking(Dispatchers.IO) {
            val q = sessionRef.trim()
            readTool("提取会话 $q 涉及文件", "getSessionFiles|$q") {
                val sess = resolveSession(q) ?: return@readTool notFoundMessage(q)
                val rows = recentRows(sess, q, FILES_ROW_LIMIT)
                val compactMsgs = rows.sortedBy { it.seq }.map { r ->
                    val parts = decodeParts(r.partsJson)
                    CompactMessage(
                        seq = r.seq,
                        role = r.role,
                        textParts = parts.filterIsInstance<UiPart.Text>().map { it.text },
                        toolCalls = parts.filterIsInstance<UiPart.ToolCall>().map {
                            it.name to extractToolTargetSummary(it.name, it.inputJson)
                        },
                    )
                }
                val files = TranscriptCompactor.extractTouchedFiles(compactMsgs, limit = 15)
                if (files.isEmpty()) "未检测到明确的文件路径记录。" else files.joinToString(", ")
            }
        }

        private companion object {
            const val MAX_READ_TOOL_CALLS = 4
            const val MAX_WRITE_TOOL_CALLS = 1
            const val LIST_ROW_LIMIT = 30
            const val DETAIL_ROW_LIMIT = 6
            const val ERROR_ROW_LIMIT = 30
            const val FILES_ROW_LIMIT = 60
            const val READ_BUDGET_EXHAUSTED =
                "已达到本轮只读工具调用上限（$MAX_READ_TOOL_CALLS 次）。不要再调用工具，请基于已有结果直接回答。"
            const val WRITE_BUDGET_EXHAUSTED =
                "本轮已经生成过一张待确认发送卡片，不能再生成第二张。请直接告诉用户：卡片已排队，等待用户确认。"
        }
    }
}
