// 2026-12-22 补足历史重置后缺失的标题依据，复用已生成的概要。
package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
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
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.last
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
    val mode: String = "", // "download" 或 "import"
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

    private val summaries = SummaryRuns(scope)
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

    private val SecretPrefs.summaryModel get() = LocalModelCatalog.byId(localLlmModelId).id
    private val selectedModel = secretStore.prefs.map { it.summaryModel }.distinctUntilChanged()

    fun observeMetaByBridge(bridgeId: String): Flow<Map<String, SessionAiMetaEntity>> =
        db.sessionAiMetaDao().observeByBridge(bridgeId).combine(selectedModel) { list, model ->
            list.filter { it.matchesModel(model) }.associateBy { it.sessionKey }
        }.flowOn(Dispatchers.Default)

    fun observeMetaForSession(bridgeId: String, convId: String, sid: String): Flow<SessionAiMetaEntity?> =
        metaKeyFor(convId, sid)?.let { key ->
            db.sessionAiMetaDao().observeOne(bridgeId, key).combine(selectedModel) { row, model ->
                row?.takeIf { it.matchesModel(model) }
            }.flowOn(Dispatchers.Default)
        }
            ?: kotlinx.coroutines.flow.flowOf(null)

    fun refreshInstalledModels() {
        _installedModels.value = storage.listInstalled()
    }

    fun modelsDirPath(): String = storage.modelsDir().absolutePath

    fun cancelTransfer() {
        transferJob?.cancel()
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

    fun downloadModel(modelId: String, customUrl: String = "") =
        transferModel(modelId, customUrl, null)

    fun importModel(modelId: String, uri: android.net.Uri) = transferModel(modelId, "", uri)

    private fun transferModel(modelId: String, customUrl: String, uri: android.net.Uri?) {
        if (transferJob?.isCompleted == false) return
        val spec = LocalModelCatalog.byId(modelId)
        val action = if (uri == null) tr(R.string.docklet_download) else tr(R.string.docklet_import)
        transferJob = scope.launch {
            _transferState.value = ModelTransferState(
                activeModelId = spec.id,
                mode = if (uri == null) "download" else "import",
                sourceLabel = tr(R.string.docklet_in_progress, action, spec.displayName),
            )
            val progress = { written: Long, total: Long ->
                _transferState.value = _transferState.value.copy(transferredBytes = written, totalBytes = total)
            }
            runCatching {
                val installed = if (uri != null) {
                    storage.importDocument(spec.id, uri, progress)
                } else {
                    val url = customUrl.trim().ifBlank { secretStore.current().localLlmCustomUrls[spec.id].orEmpty() }
                    storage.downloadFromUrl(spec.id, url, progress)
                }
                refreshInstalledModels()
                secretStore.updateLocalLlmPrefs(enabled = true, modelId = installed.spec.id)
            }.onSuccess {
                _transferState.value = ModelTransferState()
            }.onFailure { err ->
                if (err !is CancellationException) {
                    _transferState.value = ModelTransferState(error = err.message?.takeIf { it.isNotBlank() } ?: tr(R.string.docklet_failed_check_the_model_file_and, action))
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
                    error = err.message ?: tr(R.string.docklet_benchmark_failed),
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

    private fun SessionAiMetaEntity.snapshot(newCount: Int = 0) = SummaryStreamState(
        cachedUsed = true,
        hasPendingNewMessages = newCount > 0,
        newMessageCount = newCount,
        updatedMs = updatedMs,
        smartTitle = smartTitle,
        markdown = summaryMarkdown,
        touchedFiles = touchedFilesCsv.split(',').filter { it.isNotBlank() },
        modelId = modelId,
    )

    private suspend fun cachedSummary(meta: SessionAiMetaEntity, convId: String, sid: String): SummaryStreamState {
        val count = if (convId.isNotBlank() && !convId.startsWith("_pending_")) {
            db.messageDao().countAfter(meta.bridgeId, convId, meta.coveredMsgSeq)
        } else {
            loadRows(meta.bridgeId, convId, sid).count { it.seq > meta.coveredMsgSeq }
        }
        return meta.snapshot(count)
    }

    suspend fun updateSummaryIfNeeded(bridgeId: String, sid: String, tool: String, convId: String) =
        withContext(Dispatchers.IO) {
            val prefs = secretStore.current()
            if (!prefs.localLlmEnabled || !prefs.localLlmAutoTitle || !hasLocalEngine(context)) return@withContext
            if (prefs.localLlmPauseLowBattery && engine.isLowBattery()) return@withContext
            val key = SummaryKey(bridgeId, aiSessionKey(convId, sid))
            // 若上一轮仍在生成，先等它落库，再判断是否有下一轮，避免漏掉推理期间到达的消息。
            summaries.active(key, prefs.summaryModel, AiRefreshMode.INCREMENTAL)?.last()
            val existing = db.sessionAiMetaDao().getOne(bridgeId, key.session)
            val covered = existing?.takeIf { it.matchesModel(prefs.summaryModel) }?.coveredMsgSeq ?: 0L
            if (covered > 0L && convId == key.session && db.messageDao().maxSeq(bridgeId, convId) <= covered) {
                return@withContext
            }
            val installed = storage.resolveInstalled(prefs.localLlmModelId) ?: return@withContext
            val memory = android.app.ActivityManager.MemoryInfo()
            val manager = context.getSystemService(android.app.ActivityManager::class.java) ?: return@withContext
            manager.getMemoryInfo(memory)
            val coldBytes = if (engine.status.value.loadedModelId == installed.spec.id) 0L else installed.sizeBytes
            if (!automaticSummaryFits(memory.availMem, memory.threshold, memory.lowMemory, coldBytes)) {
                engine.unloadIfIdleAsync()
                android.util.Log.i("SidekickLlm", tr(R.string.docklet_automatic_summary_skipped_due_to_low))
                return@withContext
            }
            val compact = toCompactMessages(loadRows(bridgeId, convId, sid))
            if (!needsAutomaticSummary(compact, covered)) return@withContext
            val trace = SummaryTrace(key, AiRefreshMode.INCREMENTAL)
            summaries.startOrJoin(key, prefs.summaryModel, AiRefreshMode.INCREMENTAL, trace) { progress ->
                generateSummary(key, sid, tool, convId, prefs.summaryModel, AiRefreshMode.INCREMENTAL, LlmTaskPriority.BACKGROUND, progress, trace, compact)
            }.last()
            Unit
        }

    // 结果生成后，详情页继续观察同一条缓存，便于另一入口刷新时同步显示。
    fun observeSummarySheet(
        bridgeId: String,
        sid: String,
        tool: String,
        convId: String,
        mode: AiRefreshMode,
    ): Flow<SummaryStreamState> = flow {
        var displayed = SummaryStreamState()
        streamConversationSummary(bridgeId, sid, tool, convId, mode).collect {
            displayed = it
            emit(it)
        }
        observeMetaForSession(bridgeId, convId, sid).collect { meta ->
            if (meta == null && displayed.modelId.isNotBlank() && displayed.modelId != secretStore.current().summaryModel) {
                displayed = SummaryStreamState()
                emit(displayed)
            }
            if (meta != null && (meta.updatedMs != displayed.updatedMs ||
                    meta.smartTitle != displayed.smartTitle || meta.summaryMarkdown != displayed.markdown)
            ) {
                SummaryTrace(key = SummaryKey(bridgeId, aiSessionKey(convId, sid)), mode = mode)
                    .event("observe updated=${meta.updatedMs} replacedError=${displayed.error != null}")
                displayed = cachedSummary(meta, convId, sid)
                emit(displayed)
            }
        }
    }.flowOn(Dispatchers.IO)

    /** 仅在前台且会话已分配时向前补页。后台任务继续只用本地记录。 */
    private suspend fun withTitleContext(
        bridge: String, tool: String, conv: String, sid: String, rows: List<CompactMessage>, trace: SummaryTrace,
    ): List<CompactMessage> {
        if (conv.isBlank() || conv.startsWith("_pending_")) return rows
        return summaryWithRequests(rows, { db.messageDao().minSeq(bridge, conv) }, {
            trace.event("fetch missingRequests=true")
            repo.fetchOlderMessages(bridge, tool, conv, sid, limit = 96)
        }, { toCompactMessages(loadRows(bridge, conv, sid)) })
    }

    /** 打开空标题缓存也进入共享任务，防止多个入口重复补页。 */
    fun streamConversationSummary(
        bridgeId: String,
        sid: String,
        tool: String,
        convId: String,
        mode: AiRefreshMode = AiRefreshMode.OPEN,
    ): Flow<SummaryStreamState> = flow {
        val key = SummaryKey(bridgeId, aiSessionKey(convId, sid))
        val model = secretStore.current().summaryModel
        val existing = db.sessionAiMetaDao().getOne(bridgeId, key.session)
        val cache = existing?.takeIf { mode != AiRefreshMode.FULL && it.matchesModel(model) }
            ?.let { cachedSummary(it, convId, sid) }
        val active = summaries.active(key, model, mode)
        val trace = SummaryTrace(key, mode)
        val reuse = cache != null && (mode == AiRefreshMode.OPEN || !cache.hasPendingNewMessages)
        val repair = mode == AiRefreshMode.OPEN && cache?.smartTitle?.isBlank() == true && convId == key.session && convId.isNotBlank()
        trace.request(existing, model, active != null, reuse, convId.isNotBlank() && convId == key.session)
        if (cache != null && reuse) {
            emit(cache)
            if (active == null && !repair) return@flow
        }
        emitAll(active ?: summaries.startOrJoin(key, model, mode, trace) { progress ->
            generateSummary(key, sid, tool, convId, model, mode, LlmTaskPriority.FOREGROUND, progress, trace)
        })
    }.flowOn(Dispatchers.IO)

    /** 优先在不加载模型的情况下修复已有概要。 */
    private suspend fun generateSummary(
        key: SummaryKey,
        sid: String,
        tool: String,
        convId: String,
        model: String,
        mode: AiRefreshMode,
        priority: LlmTaskPriority,
        progress: (SummaryStreamState) -> Unit,
        trace: SummaryTrace,
        prepared: List<CompactMessage>? = null,
    ): SummaryStreamState {
        val existing = db.sessionAiMetaDao().getOne(key.bridge, key.session)?.takeIf { it.matchesModel(model) }
        val cached = existing?.snapshot()
        val fallback = cached?.copy(
            smartTitle = TranscriptCompactor.summaryTitle(cached.markdown).ifBlank { cached.smartTitle },
        ) ?: SummaryStreamState()
        try {
            // 注册共享任务前另一页可能刚好完成了同一批消息。
            if (mode != AiRefreshMode.FULL && existing != null) {
                val current = cachedSummary(existing, convId, sid)
                if (mode == AiRefreshMode.OPEN && existing.smartTitle.isBlank() &&
                    convId.isNotBlank() && convId == key.session && !convId.startsWith("_pending_")
                ) {
                    val rows = withTitleContext(key.bridge, tool, convId, sid,
                        toCompactMessages(loadRows(key.bridge, convId, sid)), trace)
                    val title = existing.recoveredTitle(rows)
                    trace.event("repair users=${rows.count { it.isUser }} titleLen=${title.length}")
                    if (title.isBlank()) return current
                    val repaired = db.sessionAiMetaDao().repairMissingTitle(existing, title, System.currentTimeMillis())
                    return repaired?.takeIf { it.matchesModel(model) }?.let { cachedSummary(it, convId, sid) } ?: current
                }
                if (mode == AiRefreshMode.OPEN || !current.hasPendingNewMessages) {
                    trace.event("reuse updated=${current.updatedMs}")
                    return current
                }
            }
            val prefs = secretStore.current()
            check(prefs.summaryModel == model) { tr(R.string.docklet_model_changed_generate_again) }
            val installed = storage.resolveInstalled(model)
            val engineReady = hasLocalEngine(context)
            if (!engineReady || installed == null) {
                trace.event("unavailable engine=$engineReady installed=${installed != null}")
                return fallback.copy(
                    missingModel = true,
                    error = if (installed == null) tr(R.string.docklet_download_an_on_device_model_in) else tr(R.string.docklet_install_the_on_device_inference_engine),
                )
            }

            val compact = prepared ?: run {
                var rows = loadRows(key.bridge, convId, sid)
                if (rows.isEmpty() && convId.isNotBlank() && !convId.startsWith("_pending_")) {
                    trace.event("fetch emptyLocal=true")
                    progress(fallback.copy(fetchingMessages = true, modelId = installed.spec.id))
                    repo.fetchMessages(key.bridge, tool, convId, sid = sid)
                    rows = loadRows(key.bridge, convId, sid)
                }
                withTitleContext(key.bridge, tool, convId, sid, toCompactMessages(rows), trace)
            }
            if (compact.isEmpty()) trace.event("empty messages=0")
            check(compact.isNotEmpty()) { tr(R.string.docklet_this_session_has_no_structured_messages) }
            val budget = resolveBudgetForPrefs(prefs, installed)
            val prior = existing?.takeUnless { mode == AiRefreshMode.FULL }
            val compacted = TranscriptCompactor.compactForSummary(
                messages = compact,
                existingSummary = prior?.summaryMarkdown.orEmpty(),
                coveredSeq = prior?.coveredMsgSeq ?: 0L,
                maxChars = budget.summaryInputMaxChars,
            )
            val touched = (compacted.touchedFiles + if (compacted.isIncremental) fallback.touchedFiles else emptyList())
                .distinct().take(10)
            val initial = fallback.copy(
                streaming = true,
                updatingIncremental = compacted.isIncremental,
                loadingModel = engine.status.value.loadedModelId != installed.spec.id,
                modelId = installed.spec.id,
            )
            trace.event("infer priority=$priority model=${SummaryTrace.model(installed.spec.id)} " +
                "stored=${SummaryTrace.model(existing?.modelId)} incremental=${compacted.isIncremental} " +
                "oldLen=${existing?.smartTitle?.length} rows=${compact.size} users=${compact.count { it.isUser }} " +
                "covered=${prior?.coveredMsgSeq ?: 0} to=${compacted.coveredToSeq} inputLen=${compacted.userPrompt.length}")
            progress(initial)
            val res = generateLocalAnswer(
                installed = installed,
                prefs = prefs,
                systemPrompt = compacted.systemPrompt,
                userPrompt = compacted.userPrompt,
                priority = priority,
                temperature = 0.25,
                maxOutputTokens = budget.outputLimit(compacted.userPrompt.length),
            ) { acc ->
                val partial = TranscriptCompactor.streamingContent(acc)
                progress(initial.copy(
                    loadingModel = false,
                    smartTitle = fallback.smartTitle,
                    markdown = partial.ifBlank { fallback.markdown },
                    touchedFiles = touched,
                    backendUsed = engine.status.value.backendUsed,
                ))
            }
            trace.event("output model=${SummaryTrace.model(res.modelId)} chars=${res.text.length}")
            val generated = TranscriptCompactor.linkedSummary(
                res.text, compact,
                previousTitle = prior?.smartTitle.orEmpty(),
                coveredSeq = prior?.coveredMsgSeq ?: 0L,
                knownFiles = touched,
                onDecision = trace::decision,
            )
            check(res.modelId == model && secretStore.current().summaryModel == model) { tr(R.string.docklet_model_changed_generate_again) }
            val summary = generated.forPublication(existing, mode)
            if (summary == null) {
                trace.event("skip reason=no_full_title")
                return fallback.copy(error = tr(R.string.docklet_no_clear_title_found_kept_the))
            }
            val retained = generated.title.isBlank() && summary.title.isNotBlank()
            val item = SessionAiMetaEntity(
                bridgeId = key.bridge,
                sessionKey = key.session,
                smartTitle = summary.title,
                shortDigest = extractShortDigest(summary.markdown),
                summaryMarkdown = summary.markdown,
                touchedFilesCsv = touched.joinToString(","),
                coveredMsgSeq = compacted.coveredToSeq,
                titleMsgSeq = compacted.coveredToSeq,
                modelId = res.modelId,
                updatedMs = System.currentTimeMillis(),
            )
            check(item.isLinked()) { tr(R.string.docklet_the_title_and_summary_did_not) }
            val dao = db.sessionAiMetaDao()
            val saved = if (priority == LlmTaskPriority.BACKGROUND) {
                dao.saveAutomaticSummary(item, byConversation = convId.isNotBlank() && convId == key.session)
            } else dao.saveSummary(item)
            if (saved == null) {
                trace.event("skip reason=new_request covered=${item.coveredMsgSeq}")
                return existing?.let { cachedSummary(it, convId, sid) }
                    ?: fallback.copy(error = tr(R.string.docklet_new_messages_arrived_the_summary_will))
            }
            trace.event("save covered=${saved.coveredMsgSeq} newer=${saved.coveredMsgSeq != compacted.coveredToSeq} " +
                "retained=$retained titleLen=${saved.smartTitle.length} updated=${saved.updatedMs}")
            if (saved.coveredMsgSeq != compacted.coveredToSeq) {
                check(saved.matchesModel(model)) { tr(R.string.docklet_session_history_changed_generate_again) }
                return cachedSummary(saved, convId, sid)
            }
            return saved.snapshot().copy(
                cachedUsed = false,
                backendUsed = res.backendUsed,
                speedCharsPerSec = res.charsPerSec,
                ttftMs = res.ttftMs,
                gpuFallbackReason = res.gpuFallbackReason,
            )
        } catch (cancel: CancellationException) {
            trace.event("cancelled")
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            return fallback.copy(error = tr(R.string.docklet_generation_interrupted_try_again), cachedUsed = false)
        } catch (e: Exception) {
            trace.event("failed type=${e.javaClass.simpleName} fallbackLen=${fallback.smartTitle.length}")
            android.util.Log.w("SidekickLlm", tr(R.string.docklet_could_not_generate_a_session_title), e)
            return fallback.copy(error = e.message ?: tr(R.string.docklet_could_not_generate_a_summary), cachedUsed = false)
        }
    }

    private suspend fun generateLocalAnswer(
        installed: InstalledLocalModel,
        prefs: SecretPrefs,
        systemPrompt: String,
        userPrompt: String,
        priority: LlmTaskPriority,
        temperature: Double,
        maxOutputTokens: Int,
        onDelta: (accumulated: String) -> Unit,
    ): LlmGenerationResult {
        val deltaThrottle = DeltaThrottle()
        return engine.generateStreaming(
            modelId = installed.spec.id,
            backendPref = LocalBackendPreference.fromKey(prefs.localLlmBackend),
            idleUnloadSec = if (priority == LlmTaskPriority.BACKGROUND) 0 else prefs.localLlmIdleUnloadSec,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            priority = priority,
            temperature = temperature,
            maxOutputTokens = maxOutputTokens,
            requestedMaxTokens = prefs.localLlmMaxTokens,
            onDelta = { acc -> deltaThrottle.tryEmit(acc) { onDelta(acc) } },
        )
    }

    private fun extractShortDigest(summaryMd: String): String {
        val plain = summaryMd
            .replace(Regex("(?m)^#{1,6}\\s+.*$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (plain.length > 160) plain.take(159) + "…" else plain
    }
}
