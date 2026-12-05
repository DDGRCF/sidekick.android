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
import java.util.concurrent.atomic.AtomicInteger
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
    val sessionCount: Int = 0,
    val approvalCount: Int = 0,
    val inputCount: Int = 0,
    val workingCount: Int = 0,
    val idleCount: Int = 0,
    val sessions: List<SessionEntity> = emptyList(),
    val modelId: String = "",
    val backendUsed: String = "",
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

    private val inFlightTitleKeys = ConcurrentHashMap.newKeySet<String>()
    private var transferJob: Job? = null

    companion object {
        private const val WORKSTATION_BRIEFING_KEY = "__workstation_briefing__"
        private const val BRIEFING_MAX_SESSIONS = 12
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

    fun observeMetaByBridge(bridgeId: String): Flow<Map<String, SessionAiMetaEntity>> =
        db.sessionAiMetaDao().observeByBridge(bridgeId).map { list ->
            list.filter { it.sessionKey != WORKSTATION_BRIEFING_KEY }
                .associateBy { it.sessionKey }
        }

    fun observeMetaForSession(bridgeId: String, convId: String, sid: String): Flow<SessionAiMetaEntity?> =
        db.sessionAiMetaDao().observeByBridge(bridgeId).map { list ->
            val byKey = list.associateBy { it.sessionKey }
            (convId.takeIf { it.isNotBlank() && !it.startsWith("_pending_") }?.let { byKey[it] })
                ?: byKey[sid]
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

    private suspend fun loadStoredRows(bridgeId: String, convId: String, sid: String): List<MessageEntity> {
        val byConv = if (convId.isNotBlank() && !convId.startsWith("_pending_")) {
            db.messageDao().observeMessages(bridgeId, convId).first()
        } else {
            emptyList()
        }
        return if (byConv.isNotEmpty() || sid.isBlank()) {
            byConv
        } else {
            db.messageDao().observeMessagesBySid(bridgeId, sid).first()
        }
    }

    private suspend fun loadRecentRows(bridgeId: String, convId: String, sid: String, limit: Int = 8): List<MessageEntity> {
        val byConv = if (convId.isNotBlank() && !convId.startsWith("_pending_")) {
            db.messageDao().latestMessages(bridgeId, convId, limit).sortedBy { it.seq }
        } else {
            emptyList()
        }
        return if (byConv.isNotEmpty() || sid.isBlank()) {
            byConv
        } else {
            db.messageDao().observeMessagesBySid(bridgeId, sid).first().takeLast(limit)
        }
    }

    fun requestSmartTitleAsync(
        bridgeId: String,
        sid: String,
        tool: String,
        convId: String,
        force: Boolean = false,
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
                val rows = loadStoredRows(bridgeId, convId, sid)
                if (rows.isEmpty()) return@launch
                val compact = toCompactMessages(rows)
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
                var rows = loadStoredRows(bridgeId, convId, sid)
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
                    rows = loadStoredRows(bridgeId, convId, sid)
                }
                if (rows.isEmpty()) {
                    send(SummaryStreamState(error = "该会话暂无结构化消息可供总结", modelId = installed.spec.id))
                    return@withContext
                }

                val isIncremental = mode == AiRefreshMode.INCREMENTAL && !existing?.summaryMarkdown.isNullOrBlank()
                val compact = toCompactMessages(rows)
                val compacted = TranscriptCompactor.compactForSummary(
                    messages = compact,
                    existingSummary = if (mode == AiRefreshMode.FULL) "" else existing?.summaryMarkdown.orEmpty(),
                    coveredSeq = if (mode == AiRefreshMode.FULL) 0L else existing?.coveredMsgSeq ?: 0L,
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
                    maxOutputTokens = 420,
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
                val allSessions = db.sessionDao().listByBridge(bridgeId)
                val candidates = allSessions.filter { it.live }.ifEmpty { allSessions.take(5) }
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
                    val meta = s.convId?.let { aiMetas[it] } ?: aiMetas[s.sid]
                    val title = meta?.smartTitle?.takeIf { it.isNotBlank() } ?: s.title ?: s.sid
                    // An idle session contributes its title only: its last reply describes work that is
                    // already over, and spending digest budget on it starves the sessions that need attention.
                    val digestText = if (live.state == SessionActivityState.IDLE) {
                        ""
                    } else {
                        meta?.shortDigest?.takeIf { it.isNotBlank() } ?: run {
                            val rows = loadRecentRows(bridgeId, s.convId.orEmpty(), s.sid, limit = 8)
                            if (rows.isEmpty()) {
                                live.statusText
                            } else {
                                val lastAssistant = toCompactMessages(rows).lastOrNull { it.isAssistant }
                                val fallback = lastAssistant?.let { TranscriptCompactor.extractProgressLine(it, 180) }.orEmpty()
                                if (live.statusText.isNotBlank() && fallback.isNotBlank()) "${live.statusText}；$fallback"
                                else fallback.ifBlank { live.statusText }
                            }
                        }
                    }
                    val stateLabel = when (live.state) {
                        SessionActivityState.APPROVAL -> "等待审批"
                        SessionActivityState.INPUT -> "等待回答"
                        SessionActivityState.WORKING -> "工作中"
                        SessionActivityState.ERROR -> "异常中断"
                        SessionActivityState.IDLE -> "空闲"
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
                    .take(BRIEFING_MAX_SESSIONS)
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

                val installed = storage.resolveInstalled(prefs.localLlmModelId)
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

                val isIncremental = mode == AiRefreshMode.INCREMENTAL && !existing?.summaryMarkdown.isNullOrBlank()
                val keptMarkdown = if (isIncremental) existing!!.summaryMarkdown else ""
                send(
                    BriefingStreamState(
                        loadingModel = engine.status.value.loadedModelId != installed.spec.id,
                        streaming = true,
                        cachedUsed = isIncremental,
                        updatingIncremental = isIncremental,
                        cachedUpdatedMs = existing?.updatedMs ?: 0L,
                        markdown = keptMarkdown,
                        sessionCount = sessions.size,
                        approvalCount = approvalCount,
                        inputCount = inputCount,
                        workingCount = workingCount,
                        idleCount = idleCount,
                        sessions = sessions,
                        modelId = installed.spec.id,
                        backendUsed = if (isIncremental) existing?.touchedFilesCsv?.substringBefore('\n').orEmpty() else "",
                    ),
                )

                val promptInput = if (isIncremental) {
                    TranscriptCompactor.compactForWorkstationBriefingIncremental(
                        existingBriefing = existing!!.summaryMarkdown,
                        entries = digests,
                        previousFingerprints = storedFingerprints,
                    )
                } else {
                    TranscriptCompactor.compactForWorkstationBriefing(digests)
                }
                val systemPrompt = if (isIncremental) {
                    """你是一个手机端远程开发工作站简报助手。请结合历史简报与最新工作站状态，增量合并并输出更新后的简洁中文简报（无内容的小节可略过）：
### 需优先处理
（列出等待审批或异常中断的会话、具体卡点）
### 进行中
（列出正在工作的会话进度）
### 近期已完成
（简要列出空闲/已完成会话的关键成果）
禁止编造未提供的事实。未变化的会话沿用上次描述，只改写“变化或新增的会话”里列出的行。引用会话时只用方括号编号（如 [1]），不要抄写 sid。"""
                } else {
                    """你是一个手机端远程开发工作站简报助手。请用中文输出一份一眼看清重点的工作站全局简报，严格分为以下小节（无内容的小节可略过）：
### 需优先处理
（列出等待审批或异常中断的会话、具体卡点）
### 进行中
（列出正在工作的会话进度）
### 近期已完成
（简要列出空闲/已完成会话的关键成果）
禁止编造未提供的事实。引用会话时只用方括号编号（如 [1]），不要抄写 sid。"""
                }
                val userPrompt = if (isIncremental) {
                    "请基于上次简报并结合当前 ${digests.size} 个会话的最新状态，输出增量更新后的简报：\n\n$promptInput"
                } else {
                    "以下是当前工作站的 ${digests.size} 个会话快照，请生成全局简报：\n\n$promptInput"
                }

                val res = generateLocalAnswer(
                    installed = installed,
                    prefs = prefs,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    temperature = 0.25,
                    maxOutputTokens = 420,
                ) { acc ->
                    trySend(
                        BriefingStreamState(
                            loadingModel = false,
                            streaming = true,
                            updatingIncremental = isIncremental,
                            markdown = acc,
                            sessionCount = sessions.size,
                            approvalCount = approvalCount,
                            inputCount = inputCount,
                            workingCount = workingCount,
                            idleCount = idleCount,
                            sessions = sessions,
                            modelId = installed.spec.id,
                            backendUsed = engine.status.value.backendUsed,
                        ),
                    )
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
                        sessionCount = sessions.size,
                        approvalCount = approvalCount,
                        inputCount = inputCount,
                        workingCount = workingCount,
                        idleCount = idleCount,
                        sessions = sessions,
                        modelId = res.modelId,
                        backendUsed = res.backendUsed,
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

                val tools = WorkstationBriefingTools(
                    bridgeId = bridgeId,
                    db = db,
                    decodeParts = repo::decodeParts,
                    onStep = { step ->
                        synchronized(toolLogs) { toolLogs += step }
                    },
                )

                send(FollowUpStreamState(running = true))

                // Micro-compaction for multi-turn follow-up: capped question + budget-packed
                // prior turns around the current briefing (see TranscriptCompactor.buildFollowUpPrompt).
                val built = TranscriptCompactor.buildFollowUpPrompt(
                    briefingMarkdown = briefingMarkdown,
                    priorTurns = priorTurns,
                    question = question,
                )
                val contextPrompt = built.userPrompt

                val deltaThrottle = DeltaThrottle()
                val res = engine.generateStreaming(
                    modelId = installed.spec.id,
                    backendPref = LocalBackendPreference.fromKey(prefs.localLlmBackend),
                    idleUnloadSec = prefs.localLlmIdleUnloadSec,
                    systemPrompt = "你是工作站简报的本地下钻助手。如果简报里细节不足以回答，可调用只读工具查询具体会话详情、报错或改动文件（最多调用 3 次工具），只基于查到的真实内容用简明中文作答。",
                    userPrompt = contextPrompt,
                    priority = LlmTaskPriority.FOREGROUND,
                    toolSets = listOf(tools),
                    temperature = 0.25,
                    maxOutputTokens = 320,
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
        private val onStep: (String) -> Unit,
    ) : ToolSet {
        private val calls = AtomicInteger(0)

        private fun checkBudget(label: String): Boolean {
            val n = calls.incrementAndGet()
            if (n > 3) return false
            onStep(label)
            return true
        }

        private suspend fun resolveSessionAndMessages(sidOrConvId: String): Pair<SessionEntity?, List<MessageEntity>> {
            val q = sidOrConvId.trim()
            val sessions = db.sessionDao().listByBridge(bridgeId)
            val sess = sessions.firstOrNull { it.sid == q || it.convId == q }
                ?: sessions.firstOrNull { it.sid.contains(q, ignoreCase = true) || (it.title?.contains(q, ignoreCase = true) == true) }
            val conv = sess?.convId?.takeIf { it.isNotBlank() } ?: q
            val sid = sess?.sid ?: q
            val rows = db.messageDao().observeMessages(bridgeId, conv).first()
                .ifEmpty { db.messageDao().observeMessagesBySid(bridgeId, sid).first() }
            return sess to rows
        }

        @Tool(description = "读取指定会话最近的对话细节（已压缩）")
        fun getSessionDetail(
            @ToolParam(description = "会话 sid、convId 或标题关键字") sessionRef: String,
        ): String = runBlocking(Dispatchers.IO) {
            if (!checkBudget("读取会话 $sessionRef 最近细节")) {
                return@runBlocking "已达到单次追问工具调用上限，请基于已有结果回答。"
            }
            val (sess, rows) = resolveSessionAndMessages(sessionRef)
            if (rows.isEmpty()) return@runBlocking "未找到会话 $sessionRef 的本地缓存消息。"
            val tail = rows.sortedBy { it.seq }.takeLast(6).mapNotNull { row ->
                val txt = decodeParts(row.partsJson)
                    .filterIsInstance<UiPart.Text>()
                    .joinToString(" ") { it.text.trim() }
                if (txt.isBlank()) null else "${row.role}: $txt"
            }.joinToString("\n")
            val header = sess?.let { "[${it.sid} · ${it.cwd}] " }.orEmpty()
            TranscriptCompactor.compactToolOutputForChat(header + tail, maxChars = 500)
        }

        @Tool(description = "查看指定会话最近的工具报错与异常输出")
        fun getSessionErrors(
            @ToolParam(description = "会话 sid、convId 或标题关键字") sessionRef: String,
        ): String = runBlocking(Dispatchers.IO) {
            if (!checkBudget("排查会话 $sessionRef 报错日志")) {
                return@runBlocking "已达到单次追问工具调用上限，请基于已有结果回答。"
            }
            val (_, rows) = resolveSessionAndMessages(sessionRef)
            val errs = ArrayList<String>()
            for (r in rows.sortedBy { it.seq }.takeLast(30)) {
                for (p in decodeParts(r.partsJson)) {
                    if (p is UiPart.ToolResult && p.isError && p.output.isNotBlank()) {
                        errs += p.output.trim()
                    }
                }
            }
            if (errs.isEmpty()) "会话 $sessionRef 近期没有工具报错记录。"
            else TranscriptCompactor.compactToolOutputForChat(errs.takeLast(3).joinToString("\n---\n"), maxChars = 500)
        }

        @Tool(description = "列出指定会话中修改或涉及的文件路径")
        fun getSessionFiles(
            @ToolParam(description = "会话 sid、convId 或标题关键字") sessionRef: String,
        ): String = runBlocking(Dispatchers.IO) {
            if (!checkBudget("提取会话 $sessionRef 涉及文件")) {
                return@runBlocking "已达到单次追问工具调用上限，请基于已有结果回答。"
            }
            val (_, rows) = resolveSessionAndMessages(sessionRef)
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
}
