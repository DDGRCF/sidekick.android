package dev.ddgrcf.sidekick.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.AiRefreshMode
import dev.ddgrcf.sidekick.data.BriefingStreamState
import dev.ddgrcf.sidekick.data.LocalAiCoordinator
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.toFallbackActivity
import dev.ddgrcf.sidekick.service.AgentEventNotifier
import dev.ddgrcf.sidekick.ui.BriefingFollowUpTurn
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.proto.v1.Workspace
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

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
    val history: StateFlow<List<HistoryEntity>> = combine(_history, _sessions, ::resolveLiveHistory)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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
            .filter { s -> s.convId?.let { c -> c.isNotBlank() && !c.startsWith("_pending_") } == true }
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

    suspend fun refreshPickerQuotas() {
        val bid = _bridgeId.value
        if (bid.isNotBlank()) runCatchingNonCancel { repo.refreshToolQuotas(bid) }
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
        briefingJob?.cancel()
        followUpJob?.cancel()
        _briefingSheet.value = BriefingSheetHostState()
        quietRefreshJob?.cancel()
        _sessions.value = emptyList()
        _history.value = emptyList()
        _tools.value = emptyList()
        _workspaces.value = emptyList()
        _bridgeId.value = bridgeId
        browseDirJob?.cancel()
        _workspacePicker.value = WorkspacePickerUiState()
        repo.cachedHello(bridgeId)?.let { (toolsList, wsList) ->
            _tools.value = toolsList
            _workspaces.value = wsList
        }
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            launch { repo.observeSessions(bridgeId).collect { _sessions.value = it.filter(SessionEntity::live) } }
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
                runCatchingNonCancel {
                    coroutineScope {
                        val helloDeferred = async { repo.hello(bid) }
                        val sessionsDeferred = async { repo.refreshSessions(bid) }
                        val (toolsList, wsList) = helloDeferred.await()
                        coordinator.markHelloDone(bid)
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
                    if (!isTransientConnectionError(e)) {
                        _error.value = formatUserFacingError(e, "连接工作站失败")
                    }
                }
                _loading.value = false
                _pullRefreshing.value = false
            }

            val historyJob = launch {
                runCatchingNonCancel {
                    repo.refreshHistory(bid)
                }.onFailure { e ->
                    if (_error.value == null && !isTransientConnectionError(e)) {
                        _error.value = formatUserFacingError(e, "历史同步失败")
                    }
                }
                _syncingHistory.value = false
            }

            fastJob.join()
            historyJob.join()
        }
    }

    fun isStructured(tool: String): Boolean {
        if (tool.equals("shell", ignoreCase = true)) return false
        val info = _tools.value.firstOrNull { it.name == tool }
        return info?.structured_history ?: true
    }

    fun startShellTerminal(
        cwd: String,
        cols: Int = 60,
        rows: Int = 28,
        onStarted: (sid: String, title: String) -> Unit,
    ) {
        val bid = _bridgeId.value
        if (bid.isBlank() || cwd.isBlank()) return
        viewModelScope.launch {
            _startingSession.value = true
            _error.value = null
            runCatchingNonCancel {
                val sess = repo.startSession(
                    bridgeId = bid,
                    tool = "shell",
                    cwd = cwd,
                    preferMux = true,
                    cols = cols,
                    rows = rows,
                )
                if (sess != null) {
                    onStarted(sess.id, sess.title.ifBlank { "终端 · ${cwd.trimEnd('/').substringAfterLast('/')}" })
                }
            }.onFailure { e ->
                _error.value = formatUserFacingError(e, "启动原生终端失败")
            }
            _startingSession.value = false
        }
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
        if (bid.isBlank() || _startingSession.value) return
        viewModelScope.launch {
            _startingSession.value = true
            _error.value = null
            runCatchingNonCancel {
                val sess = if (resumeConvId.isBlank()) repo.startSession(bid, tool, cwd)
                else repo.resumeSession(bid, tool, cwd, resumeConvId)
                if (sess != null) {
                    onStarted(sess.id, sess.conversation?.id ?: resumeConvId, isStructured(tool))
                }
            }.onFailure { e ->
                _error.value = formatUserFacingError(e, "启动会话失败")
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
            state = BriefingStreamState(
                streaming = true,
                updatingIncremental = mode == AiRefreshMode.INCREMENTAL,
                progressNote = "正在读取工作站会话…",
            ),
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
                            updatingIncremental = false,
                            progressNote = "",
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

// 历史页缓存的 sid 可能已经退出或复用，只有当前会话快照能确定归属。
internal fun resolveLiveHistory(history: List<HistoryEntity>, sessions: List<SessionEntity>): List<HistoryEntity> {
    val active = sessions.filter { it.live && !it.convId.isNullOrBlank() }
        .associateBy { Triple(it.bridgeId, it.tool, it.convId) }
    return history.map { entry ->
        val owner = active[Triple(entry.bridgeId, entry.tool, entry.convId)]
        val sid = owner?.takeIf { it.cwd == entry.cwd }?.sid
        if (entry.liveSid == sid) entry else entry.copy(liveSid = sid)
    }
}
