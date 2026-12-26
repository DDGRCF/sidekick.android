// 2026-12-22 历史查找支持返回定位和已同步正文跳转。
package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SecretPrefs
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.GroupUploadReceipt
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.toFallbackActivity
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.Workspace
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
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

// 名称可能晚于通知或恢复的路由到达，路由只保存工作站编号。
internal fun Flow<SecretPrefs>.workstationName(id: String): Flow<String?> =
    map { prefs -> prefs.bridgeNames[id]?.trim()?.takeUnless { it.isEmpty() || it == id } }
        .distinctUntilChanged()

@HiltViewModel
class BridgeViewModel @Inject constructor(
    private val repo: SessionRepository,
    private val secretStore: SecretStore,
    private val coordinator: dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator,
) : ViewModel() {
    internal fun bridgeOnline(id: String) = repo.observeBridgeOnline(id)
    internal fun workstationName(id: String) = secretStore.prefs.workstationName(id)
    private val _desktopStation = MutableStateFlow<String?>(null)
    internal val desktopStation = _desktopStation.asStateFlow()
    internal suspend fun desktopSessions(id: String, action: String, token: String) =
        repo.desktopSessions(id, action, token).also {
            if (it.session != null && _bridgeId.value == id) refreshSessionsQuietly(id)
        }

    internal suspend fun desktopPage(id: String, entry: dev.ddgrcf.sidekick.proto.v1.HistoryEntry,
        before: Long, tail: dev.ddgrcf.sidekick.proto.v1.Message?) =
        repo.desktopPage(id, entry, before, tail)

    private val _groupStation = MutableStateFlow<String?>(null)
    internal val groupStation = _groupStation.asStateFlow()
    internal suspend fun agentGroup(id: String, request: AgentGroupRequest) =
        repo.agentGroup(id, request)

    internal suspend fun uploadGroupMedia(
        id: String, room: String, item: PendingAttachment, receipt: GroupUploadReceipt, progress: (Int) -> Unit,
    ) = repo.uploadGroupMedia(id, room, item.kind.name, item.mimeType, item.name, item.uri, receipt, progress)

    internal suspend fun fetchGroupMedia(id: String, part: dev.ddgrcf.sidekick.proto.v1.MediaPart, progress: (Long, Long) -> Unit) =
        repo.fetchMedia(id, part.media_id, part.mime_type, part.filename, part.size_bytes, progress)

    private val _bridgeId = MutableStateFlow("")
    private val _sessionSnapshot = MutableStateFlow<BridgeSessions?>(null)
    internal val sessionSnapshot = _sessionSnapshot.asStateFlow()
    private val sessions = sessionSnapshot.map { it?.rows.orEmpty() }

    val sessionActivities: StateFlow<Map<String, SessionLiveActivity>> =
        combine(sessionSnapshot, repo.activityFeed.snapshots) { snapshot, liveMap ->
            if (snapshot == null) {
                emptyMap()
            } else {
                val bid = snapshot.bridgeId
                snapshot.rows.associate { s ->
                    val current = liveMap["$bid:${s.sid}"]?.takeIf { it.matches(s.tool, s.convId.orEmpty()) }
                    s.sid to (current ?: s.toFallbackActivity())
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

    internal val restoreStatus = repo.restoreStatus

    private val _workspacePicker = MutableStateFlow(WorkspacePickerUiState())
    val workspacePicker: StateFlow<WorkspacePickerUiState> = _workspacePicker.asStateFlow()

    private var observeJob: Job? = null
    private var refreshJob: Job? = null
    private var quietRefreshJob: Job? = null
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
        _desktopStation.value = null
        _groupStation.value = null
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
                // 冷启动从 Room 预热工具、工作区与能力集合，避免连接前首页空白。
                repo.loadCachedHello(bridgeId)?.let { (toolsList, wsList) ->
                    if (_bridgeId.value == bridgeId && _tools.value.isEmpty()) {
                        _tools.value = toolsList
                        _workspaces.value = wsList
                    }
                }
            }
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
                        if (_bridgeId.value == bid) _desktopStation.value = bid.takeIf { repo.supportsDesktopSessions(it) }
                        if (_bridgeId.value == bid) _groupStation.value = bid.takeIf { repo.supportsGroups(it) }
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
        onStarted: (session: Session, convId: String, structured: Boolean) -> Unit,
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
                    onStarted(sess, sess.conversation?.id ?: resumeConvId, isStructured(tool))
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
