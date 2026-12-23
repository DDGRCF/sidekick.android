// 2026-12-22 历史查找支持返回定位和已同步正文跳转。
package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.AiRefreshMode
import dev.ddgrcf.sidekick.data.LocalAiCoordinator
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.toFallbackActivity
import dev.ddgrcf.sidekick.service.AgentEventNotifier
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
import javax.inject.Inject

/** null 表示本机还未返回首批数据，空列表表示确实没有当前会话。 */
internal data class BridgeSessions(val bridgeId: String, val rows: List<SessionEntity>)

@HiltViewModel
class BridgeViewModel @Inject constructor(
    private val repo: SessionRepository,
    private val notifier: AgentEventNotifier,
    private val coordinator: dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator,
    private val localAi: LocalAiCoordinator,
) : ViewModel() {
    private val _bridgeId = MutableStateFlow("")
    private val _sessionSnapshot = MutableStateFlow<BridgeSessions?>(null)
    internal val sessionSnapshot = _sessionSnapshot.asStateFlow()
    private val sessions = sessionSnapshot.map { it?.rows.orEmpty() }

    val sessionActivities: StateFlow<Map<String, SessionLiveActivity>> =
        combine(sessionSnapshot, notifier.liveActivities) { snapshot, liveMap ->
            if (snapshot == null) {
                emptyMap()
            } else {
                val bid = snapshot.bridgeId
                snapshot.rows.associate { s ->
                    s.sid to (liveMap["$bid:${s.sid}"] ?: s.toFallbackActivity())
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _history = MutableStateFlow<List<HistoryEntity>>(emptyList())
    val history = _history.asStateFlow()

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

    internal val restoreStatus = repo.restoreStatus
    private val _summarySheet = MutableStateFlow(SummarySheetHostState())
    val summarySheet: StateFlow<SummarySheetHostState> = _summarySheet.asStateFlow()

    private val _workspacePicker = MutableStateFlow(WorkspacePickerUiState())
    val workspacePicker: StateFlow<WorkspacePickerUiState> = _workspacePicker.asStateFlow()

    private var observeJob: Job? = null
    private var refreshJob: Job? = null
    private var quietRefreshJob: Job? = null
    private var summaryJob: Job? = null
    private var browseDirJob: Job? = null

    /** 将正文搜索限定在请求发起时的电脑。 */
    internal suspend fun searchHistoryText(bridge: String, term: String) = repo.searchHistoryText(bridge, term)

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
        quietRefreshJob?.cancel()
        _sessionSnapshot.value = null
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
            launch {
                repo.observeSessions(bridgeId).collect {
                    _sessionSnapshot.value = BridgeSessions(bridgeId, it.filter(SessionEntity::live))
                }
            }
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
                        _error.value = formatUserFacingError(e, tr(R.string.docklet_failed_to_connect_to_workstation))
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
                        _error.value = formatUserFacingError(e, tr(R.string.docklet_history_sync_failed))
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
                    onStarted(sess.id, sess.title.ifBlank { tr(R.string.docklet_terminal_2, cwd.trimEnd('/').substringAfterLast('/')) })
                }
            }.onFailure { e ->
                _error.value = formatUserFacingError(e, tr(R.string.docklet_failed_to_start_native_terminal))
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
                    _error.value = tr(R.string.docklet_handoff_completed_but_no_target_session)
                }
            }.onFailure { err ->
                _error.value = tr(R.string.docklet_handoff_failed, err.message ?: err)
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
                _error.value = formatUserFacingError(e, tr(R.string.docklet_failed_to_start_session))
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
                .onFailure { e -> _error.value = e.message ?: tr(R.string.docklet_failed_to_stop_or_remove_session) }
        }
    }

    fun deleteHistory(entry: HistoryEntity) {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.hideHistory(bid, entry.convId) }
                .onFailure { e -> _error.value = e.message ?: tr(R.string.docklet_failed_to_remove_history) }
        }
    }

    fun restoreHiddenHistory() {
        val bid = _bridgeId.value
        if (bid.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.restoreHiddenHistory(bid) }
                .onFailure { e -> _error.value = e.message ?: tr(R.string.docklet_failed_to_restore_history) }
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
        // 同一会话的面板还在观察缓存时，复用现有订阅。
        val cur = _summarySheet.value
        if (mode == AiRefreshMode.OPEN && summaryJob?.isActive == true && cur.bridgeId == bid && cur.sid == sid && cur.convId == convId) {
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
                localAi.observeSummarySheet(
                    bridgeId = bid,
                    sid = sid,
                    tool = tool,
                    convId = convId,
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
                            error = t.message ?: tr(R.string.docklet_failed_to_generate_conversation_summary),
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
        // 页面只负责观察，关闭后应用内的生成任务仍继续写入缓存。
        summaryJob?.cancel()
        _summarySheet.update { it.copy(visible = false) }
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
                        error = err.message ?: tr(R.string.docklet_unable_to_read_computer_directory),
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
            _workspacePicker.update { it.copy(error = tr(R.string.docklet_enter_a_folder_name)) }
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
                    it.copy(busy = false, error = err.message ?: tr(R.string.docklet_failed_to_create_folder))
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
                    it.copy(busy = false, error = err.message ?: tr(R.string.docklet_failed_to_add_workspace))
                }
            }
        }
    }

    override fun onCleared() {
        summaryJob?.cancel()
        browseDirJob?.cancel()
        super.onCleared()
    }
}

// 与 Bridge 的实时归属键一致。不要使用会复用的 sid 或工作目录判断是否同一段对话。
internal data class ConversationKey(val bridgeId: String, val tool: String, val convId: String)

internal fun SessionEntity.liveKey(): ConversationKey? =
    convId?.takeIf { live && it.isNotBlank() }?.let { ConversationKey(bridgeId, tool, it) }

internal fun liveConversations(sessions: List<SessionEntity>): Map<ConversationKey, SessionEntity> =
    sessions.mapNotNull { session -> session.liveKey()?.let { it to session } }.toMap()
