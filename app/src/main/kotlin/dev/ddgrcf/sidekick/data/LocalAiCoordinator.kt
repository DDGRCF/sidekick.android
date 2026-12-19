package dev.ddgrcf.sidekick.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.sidekick.core.llm.CompactMessage
import dev.ddgrcf.sidekick.core.llm.InstalledLocalModel
import dev.ddgrcf.sidekick.core.llm.LlmEngineStatus
import dev.ddgrcf.sidekick.core.llm.LlmGenerationResult
import dev.ddgrcf.sidekick.core.llm.LlmTaskPriority
import dev.ddgrcf.sidekick.core.llm.LocalBackendPreference
import dev.ddgrcf.sidekick.core.llm.LocalContextBudget
import dev.ddgrcf.sidekick.core.llm.LocalLlmEngine
import dev.ddgrcf.sidekick.core.llm.hasLocalEngine
import dev.ddgrcf.sidekick.core.llm.LocalModelCatalog
import dev.ddgrcf.sidekick.core.llm.LocalModelStorage
import dev.ddgrcf.sidekick.core.llm.TranscriptCompactor
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.SecretPrefs
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.core.store.SessionAiMetaEntity
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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
 * Coordinates on-device LLM lifecycle, incremental Room summary caching and per-session titles.
 */
@Singleton
class LocalAiCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: SidekickDatabase,
    private val secretStore: SecretStore,
    private val repo: SessionRepository,
) {
    val storage = LocalModelStorage(context)
    val engine = LocalLlmEngine(context, storage)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    init {
        // Trimming an app that never used local AI must not initialize the model subsystem.
        (context as? dev.ddgrcf.sidekick.SidekickApp)?.let { app ->
            app.releaseIdleModel = engine::unloadIfIdleAsync
            scope.launch {
                engine.status.collect { status ->
                    app.snapshot.model(when {
                        status.loading -> "loading"
                        status.loadedModelId.isEmpty() -> "off"
                        else -> status.backendUsed
                    })
                }
            }
        }
    }

    private val _installedModels = MutableStateFlow(storage.listInstalled())
    val installedModels: StateFlow<List<InstalledLocalModel>> = _installedModels.asStateFlow()

    private val _transferState = MutableStateFlow(ModelTransferState())
    val transferState: StateFlow<ModelTransferState> = _transferState.asStateFlow()

    private val _benchmarkState = MutableStateFlow(LlmBenchmarkUiState())
    val benchmarkState: StateFlow<LlmBenchmarkUiState> = _benchmarkState.asStateFlow()

    val engineStatus: StateFlow<LlmEngineStatus> = engine.status

    private val inFlightTitleKeys = ConcurrentHashMap.newKeySet<String>()
    private var transferJob: Job? = null

    private fun resolveBudgetForPrefs(prefs: SecretPrefs, installed: InstalledLocalModel?): LocalContextBudget {
        val spec = installed?.spec ?: LocalModelCatalog.byId(prefs.localLlmModelId)
        val fileName = installed?.file?.name ?: spec.filename
        val effectiveTokens = LocalModelCatalog.resolveEffectiveMaxTokens(spec, prefs.localLlmMaxTokens, fileName)
        return LocalContextBudget.forMaxTokens(effectiveTokens)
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
            list.associateBy { it.sessionKey }
        }

    fun observeMetaForSession(bridgeId: String, convId: String, sid: String): Flow<SessionAiMetaEntity?> =
        metaKeyFor(convId, sid)?.let { db.sessionAiMetaDao().observeOne(bridgeId, it) }
            ?: kotlinx.coroutines.flow.flowOf(null)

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
        return rows.map { entity ->
            val parts = repo.decodeParts(entity.partsJson)
            val texts = ArrayList<String>()
            val calls = ArrayList<Pair<String, String>>()
            val errors = ArrayList<String>()
            val mediaNames = ArrayList<String>()
            for (p in parts) {
                when (p) {
                    is UiPart.Text -> if (p.text.isNotBlank()) texts += p.text
                    is UiPart.ToolCall -> {
                        calls += p.name to extractToolTargetSummary(p.name, p.inputJson)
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

    // 长会话只解码有限的上下文，工具密集时另取开场和最近几轮请求。不要跨会话复用 sid 的旧内容。
    private suspend fun loadRows(bridgeId: String, convId: String, sid: String): List<MessageEntity> {
        val dao = db.messageDao()
        val assigned = convId.isNotBlank() && !convId.startsWith("_pending_")
        if (assigned) {
            val tail = dao.latestMessages(bridgeId, convId, 96)
            if (tail.size == 96) {
                return (tail + dao.recentRequests(bridgeId, convId) + listOfNotNull(dao.openingRequest(bridgeId, convId)))
                    .distinctBy { it.seq }.sortedBy { it.seq }
            }
            if (tail.isNotEmpty()) return tail.asReversed()
        }
        if (sid.isBlank()) return emptyList()
        val bySid = dao.latestMessagesBySid(bridgeId, sid, 96).asReversed()
        return if (assigned && bySid.any { it.convId.isNotBlank() && it.convId != convId }) emptyList() else bySid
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
        if (!inFlightTitleKeys.add(inflightKey)) return

        scope.launch {
            try {
                val prefs = secretStore.current()
                if (!prefs.localLlmEnabled || !hasLocalEngine(context)) return@launch
                if (!force && !prefs.localLlmAutoTitle) return@launch
                if (!force && prefs.localLlmPauseLowBattery && engine.isLowBattery()) return@launch
                if (storage.resolveInstalled(prefs.localLlmModelId) == null) return@launch

                val existing = db.sessionAiMetaDao().getOne(bridgeId, key)
                // The caller already holds the messages of this conversation; re-reading the
                // database could fall back to an earlier conversation of the same session.
                val titleRows = rows ?: loadRows(bridgeId, convId, sid)
                val latestSeq = titleRows.maxOfOrNull { it.seq } ?: return@launch
                if (!force && existing != null && existing.titleMsgSeq > 0L &&
                    latestSeq <= existing.titleMsgSeq
                ) return@launch

                // 标题只需要最近几轮的文字，不解码整段历史中的工具参数、结果和附件。
                val recent = mutableListOf<CompactMessage>()
                var hasReply = false
                val intents = mutableSetOf<String>()
                for (row in titleRows.asReversed()) {
                    val user = row.role.contains("USER", true)
                    if (!user && (hasReply || !row.role.contains("ASSISTANT", true))) continue
                    val texts = repo.decodeParts(row.partsJson).filterIsInstance<UiPart.Text>()
                        .map { it.text }.filter { it.isNotBlank() }
                    if (texts.isEmpty()) continue
                    if (user) {
                        val intent = TranscriptCompactor.extractUserIntent(texts.joinToString("\n"), 200)
                        if (intent.isBlank() || !intents.add(intent)) continue
                    } else hasReply = true
                    recent += CompactMessage(row.seq, row.role, texts)
                    if (intents.size >= TranscriptCompactor.TITLE_RECENT_USER_TURNS) break
                }
                val compact = recent.asReversed()
                if (intents.isEmpty() || (!force && compact.size < 2)) return@launch
                if (!force && existing != null && existing.titleMsgSeq > 0L &&
                    recent.none { it.isUser && it.seq > existing.titleMsgSeq }
                ) return@launch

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
                if (!TranscriptCompactor.isGroundedTitle(title, promptBody)) {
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
                    }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                    title = retry?.let { TranscriptCompactor.sanitizeSmartTitle(it.text) }.orEmpty()
                }
                if (!TranscriptCompactor.isGroundedTitle(title, promptBody)) {
                    title = recentUserGoal(compact)
                    if (!TranscriptCompactor.isGroundedTitle(title, promptBody)) return@launch
                }
                db.sessionAiMetaDao().saveTitle(
                    SessionAiMetaEntity(
                        bridgeId = bridgeId,
                        sessionKey = key,
                        smartTitle = title,
                        titleMsgSeq = latestSeq,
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
                val cachedTouched = existing?.touchedFilesCsv.orEmpty().split(',').filter { it.isNotBlank() }

                if (existing != null && existing.summaryMarkdown.isNotBlank() && mode != AiRefreshMode.FULL) {
                    val newCount = if (convId.isNotBlank() && !convId.startsWith("_pending_")) {
                        db.messageDao().countAfter(bridgeId, convId, existing.coveredMsgSeq)
                    } else {
                        loadRows(bridgeId, convId, sid).count { it.seq > existing.coveredMsgSeq }
                    }
                    if (mode == AiRefreshMode.OPEN || newCount == 0) {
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
                }

                val installed = storage.resolveInstalled(prefs.localLlmModelId)
                if (installed == null || !hasLocalEngine(context)) {
                    send(
                        SummaryStreamState(
                            cachedUsed = existing != null && existing.summaryMarkdown.isNotBlank(),
                            updatedMs = existing?.updatedMs ?: 0L,
                            smartTitle = existing?.smartTitle.orEmpty(),
                            markdown = existing?.summaryMarkdown.orEmpty(),
                            touchedFiles = cachedTouched,
                            missingModel = true,
                            error = if (!hasLocalEngine(context)) "请先在设置中安装本地推理引擎" else "尚未安装端侧模型（${LocalModelCatalog.specs.joinToString(" 或 ") { it.displayName }}），请前往设置从 HuggingFace 下载",
                        ),
                    )
                    return@withContext
                }

                var rows = loadRows(bridgeId, convId, sid)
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

                val touched = (compacted.touchedFiles + if (isIncremental) cachedTouched else emptyList()).distinct().take(10)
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
                        touchedFiles = touched,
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
                            markdown = TranscriptCompactor.summaryBody(acc),
                            touchedFiles = touched,
                            modelId = installed.spec.id,
                            backendUsed = engine.status.value.backendUsed,
                        ),
                    )
                }

                val markdown = TranscriptCompactor.summaryBody(res.text)
                check(markdown.isNotBlank()) { "模型没有返回概要，请重试" }
                val titleBody = TranscriptCompactor.compactForTitle(compact)
                val summaryTitle = TranscriptCompactor.summaryTitle(markdown)
                    .takeIf { TranscriptCompactor.isGroundedTitle(it, titleBody) }
                    ?: recentUserGoal(compact).takeIf { TranscriptCompactor.isGroundedTitle(it, titleBody) }
                    ?: existing?.smartTitle.orEmpty()
                val shortDigest = extractShortDigest(markdown)
                val nowMs = System.currentTimeMillis()

                val derivedTitle = db.sessionAiMetaDao().saveSummary(
                    SessionAiMetaEntity(
                        bridgeId = bridgeId,
                        sessionKey = key,
                        smartTitle = summaryTitle,
                        shortDigest = shortDigest,
                        summaryMarkdown = markdown,
                        touchedFilesCsv = touched.joinToString(","),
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
                        markdown = markdown,
                        touchedFiles = touched,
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

    private fun recentUserGoal(messages: List<CompactMessage>): String =
        messages.asReversed().asSequence().filter { it.isUser }
            .take(TranscriptCompactor.TITLE_RECENT_USER_TURNS)
            .map { TranscriptCompactor.extractUserIntent(it.textParts.joinToString("\n"), 200) }
            .map { TranscriptCompactor.sanitizeSmartTitle(it) }
            .firstOrNull { TranscriptCompactor.isUsableSmartTitle(it) }.orEmpty()

    private fun extractShortDigest(summaryMd: String): String {
        val plain = summaryMd
            .replace(Regex("(?m)^#{1,6}\\s+.*$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (plain.length > 160) plain.take(159) + "…" else plain
    }
}
