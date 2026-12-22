package dev.ddgrcf.sidekick.vm

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.sidekick.core.ansi.AnsiLine
import dev.ddgrcf.sidekick.core.ansi.AnsiParser
import dev.ddgrcf.sidekick.core.protocol.RpcRemoteException
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.AiRefreshMode
import dev.ddgrcf.sidekick.data.LocalAiCoordinator
import dev.ddgrcf.sidekick.data.RestoreKey
import dev.ddgrcf.sidekick.data.RestoreStatus
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.data.compactionTail
import dev.ddgrcf.sidekick.proto.v1.AgentAction
import dev.ddgrcf.sidekick.proto.v1.Backend
import dev.ddgrcf.sidekick.proto.v1.ErrorCode
import dev.ddgrcf.sidekick.proto.v1.Key
import dev.ddgrcf.sidekick.proto.v1.PresenceSource
import dev.ddgrcf.sidekick.proto.v1.RuntimeAnswer
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SlashCommandSource
import dev.ddgrcf.sidekick.proto.v1.Stream
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.ui.ChatTurn
import dev.ddgrcf.sidekick.ui.IncrementalTurnGrouper
import dev.ddgrcf.sidekick.ui.SessionAttachmentEntry
import dev.ddgrcf.sidekick.ui.ToolVisuals
import dev.ddgrcf.sidekick.ui.AttachmentIndex
import dev.ddgrcf.sidekick.ui.chatReadingKey
import dev.ddgrcf.sidekick.ui.chatReadingPositions
import dev.ddgrcf.sidekick.ui.hasNonQuestionToolCall
import dev.ddgrcf.sidekick.util.ChatTrace
import dev.ddgrcf.sidekick.vm.session.FirstOutput
import dev.ddgrcf.sidekick.vm.session.MessageTarget
import dev.ddgrcf.sidekick.vm.session.MessageWriter
import dev.ddgrcf.sidekick.vm.session.RuntimeRequests
import dev.ddgrcf.sidekick.vm.session.StreamingCoordinator
import dev.ddgrcf.sidekick.vm.session.SubscriptionCursor
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Idle-event threshold before the watchdog asks the bridge for authoritative state. */
private const val RUNNING_WATCHDOG_MS = 20_000L
private const val RUNNING_WATCHDOG_TICK_MS = 5_000L
/** PTY output this recent means the terminal agent is still working. */
private const val PTY_BUSY_WINDOW_MS = 3_000L

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SessionViewModel @Inject constructor(
    val downloads: dev.ddgrcf.sidekick.ui.Downloads,
    private val repo: SessionRepository,
    private val coordinator: dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator,
    private val localAi: LocalAiCoordinator,
    private val secretStore: SecretStore,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private fun route() = SessionRoute(bridgeId, sid, tool, convId, _activeConvId.value, sessionCwd)
    val connectionState: StateFlow<ConnectionState> = repo.connectionState

    /** Terminal display preferences from settings; the terminal pane re-creates on change. */
    val terminalFontId: StateFlow<String> = secretStore.prefs
        .map { it.terminalFontId }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    val terminalFontSize: StateFlow<Float> = secretStore.prefs
        .map { it.terminalFontSize }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 11.5f)

    fun setTerminalFontSize(size: Float) {
        viewModelScope.launch { secretStore.updateTerminalFont(fontSize = size) }
    }

    @Volatile private var window: dev.ddgrcf.sidekick.data.TranscriptWindow? = null

    fun expandTranscript(): Boolean = window?.takeIf {
        it.bridge == bridgeId && it.conversation == _activeConvId.value
    }?.expandAll() == true

    private fun observeWindow(bridge: String, conversation: String) =
        repo.transcriptWindow(bridge, conversation) {
            chatReadingKey(bridge, conversation)?.let { key ->
                appContext.chatReadingPositions().getString(key, null)?.substringBefore(':')
                    ?.substringAfter('-')?.substringBefore('-')?.toLongOrNull()?.takeIf { it > 0L }
            }
        }.also { window = it }.observe()

    private val _messages = MutableStateFlow<List<MessageEntity>>(emptyList())
    val messages: StateFlow<List<MessageEntity>> = _messages.asStateFlow()

    // StateFlow already conflates snapshots. Finish the current render even
    // when tool updates arrive faster than a long transcript can be grouped.
    val turns: StateFlow<List<ChatTurn>> = flow {
        val grouper = IncrementalTurnGrouper(repo::decodeParts)
        _messages.collect { rows -> emit(grouper.group(rows)) }
    }
        .flowOn(Dispatchers.Default)
        .conflate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L, 30_000L), emptyList())

    val sessionAttachments: StateFlow<List<SessionAttachmentEntry>> = flow {
        val index = AttachmentIndex()
        turns.collect { emit(index.update(it, ToolVisuals.label(tool))) }
    }.flowOn(Dispatchers.Default).conflate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L, 30_000L), emptyList())

    private val _streamingDraft = MutableStateFlow(StreamingMessageState())
    val streamingDraft: StateFlow<StreamingMessageState> = _streamingDraft.asStateFlow()

    val isStreamingActive: StateFlow<Boolean> = _streamingDraft
        .map { it.active }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _interactiveDialog = MutableStateFlow<InteractiveDialogState?>(null)
    val interactiveDialog: StateFlow<InteractiveDialogState?> = _interactiveDialog.asStateFlow()

    private var latestToolQuota: QuotaInfoUi? = null
    private val _sessionConfig = MutableStateFlow<SessionConfigUi?>(null)
    val sessionConfig: StateFlow<SessionConfigUi?> = _sessionConfig.asStateFlow()

    private val agentDefaults = AgentDefaultsController(viewModelScope, repo, ::route, _toast, sessionConfig)
    val agentDefault = agentDefaults.agentDefault
    val agentDefaultBusy = agentDefaults.agentDefaultBusy

    private val requests = RuntimeRequests(viewModelScope)
    val pendingRuntimeRequests = requests.pending
    val recoveredAnswer = requests.recoveredText
    fun consumeRecoveredAnswer() = requests.consumeRecovery()
    val answeredRuntimeRequestIds = requests.answeredIds

    private val _isRpcSession = MutableStateFlow(false)
    val isRpcSession: StateFlow<Boolean> = _isRpcSession.asStateFlow()

    private val _previewOwner = MutableStateFlow<String?>(null)
    val previewOwner = _previewOwner.asStateFlow()
    private var previewingHistory = false
    private val _sessionClosed = MutableStateFlow(false)
    val sessionClosed = _sessionClosed.asStateFlow()
    private val _switchingMode = MutableStateFlow<String?>(null)
    val switchingMode: StateFlow<String?> = _switchingMode.asStateFlow()

    private val _pendingTerminalSwitch = MutableStateFlow(false)
    val pendingTerminalSwitch: StateFlow<Boolean> = _pendingTerminalSwitch.asStateFlow()
    private var pendingTerminalSwitchJob: Job? = null

    private val optimistic = OptimisticMessageStore(::route, ::extractPlainText)
    val optimisticUserMessages = optimistic.optimisticUserMessages
    private val _screenLines = MutableStateFlow<List<AnsiLine>>(emptyList())
    val screenLines: StateFlow<List<AnsiLine>> = _screenLines.asStateFlow()

    private val _screenRevision = MutableStateFlow(0L)
    val screenRevision: StateFlow<Long> = _screenRevision.asStateFlow()

    private val _localTyping = MutableStateFlow(false)
    val localTyping: StateFlow<Boolean> = _localTyping.asStateFlow()

    private val _pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<PendingAttachment>> = _pendingAttachments.asStateFlow()

    private val mediaController = MediaController(viewModelScope, repo, ::route, _toast, appContext)
    val fetchedMediaPaths = mediaController.fetchedMediaPaths
    val loadingMediaIds = mediaController.loadingMediaIds
    val mediaDownloadProgress = mediaController.mediaDownloadProgress
    val mediaDownloadError = mediaController.mediaDownloadError
    val mediaDownloadNames = mediaController.mediaDownloadNames
    val mediaDownloadSpeed = mediaController.mediaDownloadSpeed
    val snackbarAction = mediaController.snackbarAction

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

    private val btw = BtwController(viewModelScope, repo, ::route, _toast)
    val btwState = btw.btwState

    private val _syncingHistory = MutableStateFlow(false)
    val syncingHistory: StateFlow<Boolean> = _syncingHistory.asStateFlow()

    private val _cacheLoaded = MutableStateFlow(false)
    private val _pendingConvAwaiting = MutableStateFlow(false)
    private val _livePtyStreamEnabled = MutableStateFlow(false)

    private val _viewMode = MutableStateFlow(SessionViewMode.CHAT)
    val viewMode: StateFlow<SessionViewMode> = _viewMode.asStateFlow()

    private val _nativeTerminal = MutableStateFlow(NativeTerminalState())
    val nativeTerminal: StateFlow<NativeTerminalState> = _nativeTerminal.asStateFlow()

    private val _ptyOutputEvents = MutableSharedFlow<PtyOutputChunk>(
        // The initial snapshot may arrive before Compose mounts the terminal.
        replay = 16,
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.SUSPEND,
    )
    val ptyOutputEvents: SharedFlow<PtyOutputChunk> = _ptyOutputEvents.asSharedFlow()
    private var lastSentPtyResize: Triple<Int, Int, Boolean>? = null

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

    private val browser = WorkspaceBrowser(viewModelScope, repo, ::route, ::fileBrowseCwd)
    val fileBrowser = browser.fileBrowser
    val fileViewer = browser.fileViewer

    private var workspaceJob: Job? = null
    private var workspaceRequest: Pair<String, Boolean>? = null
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
    private var autoSummaryJob: Job? = null
    private var manualSummaryJob: Job? = null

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
    private val cursor = SubscriptionCursor()
    private fun resetEvents() {
        cursor.reset()
        streaming.reset()
    }

    private var activeJob: Job? = null
    private var eventsJob: Job? = null
    private var messagesJob: Job? = null
    private var resumeJob: Job? = null
    private var resumeError: String? = null
    private var nvimHandoverJob: Job? = null
    private var fileSearchJob: Job? = null
    private val _compactingInFlight = MutableStateFlow(false)
    val isCompacting: StateFlow<Boolean> = combine(_compactingInFlight, _messages, _sessionConfig) { inFlight, msgs, cfg ->
        inFlight || (isCompactingTail(msgs) && cfg?.isRunning != false)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private var compactGuardUntilMs: Long = 0L
    private var compactSawRunning: Boolean = false
    private var compactRequestJob: Job? = null
    private var lastStaleCompactRefreshSeq: Long = 0L
    private var lastPresenceSentMs = 0L
    private var selectionJob: Job? = null
    private var selectionBackfill: Job? = null
    private var selectionGeneration = 0L
    private val writer = MessageWriter(
        viewModelScope,
        write = { key, batch ->
            withContext(Dispatchers.IO) {
                repo.saveIncomingMessages(key.bridge, key.conversation, key.session, batch)
            }
        },
        onFailure = { key, error ->
            ChatTrace.w("vm.incoming", "write failed", error)
            if (bridgeId == key.bridge && sid == key.session && _activeConvId.value == key.conversation) {
                _toast.value = "消息保存失败，正在重新同步"
                resyncAfterGap()
            }
        },
    )
    private val firstOutput = FirstOutput(android.os.SystemClock::elapsedRealtime)
    private var incomingTiming: dev.ddgrcf.sidekick.vm.session.OutputTiming? = null
    private val streaming = StreamingCoordinator(
        viewModelScope, android.os.SystemClock::elapsedRealtime, { _streamingDraft.value }, ::applyStreamingDraftNow,
    )
    // One sample for the next observed content, not a per-token log or a delivery receipt.
    private var replyStartedMs: Long? = null

    private fun traceNextContent(source: String) {
        val start = replyStartedMs ?: return
        replyStartedMs = null
        val elapsed = android.os.SystemClock.elapsedRealtime() - start
        ChatTrace.i("question.next", "sid=$sid source=$source elapsedMs=$elapsed")
    }

    private suspend fun awaitResumeReady(): String? {
        if (previewingHistory || _sessionClosed.value) return null
        resumeJob?.let { job ->
            if (job.isActive) job.join()
        }
        // If this session was previously opened in local Neovim without mux co-control,
        // typing and sending from the phone seamlessly re-attaches/resumes it on demand
        // instead of blocking input behind a read-only handover lock.
        if (_nvimHandover.value.active && !_nvimHandover.value.switching) {
            val targetConv = convId.ifBlank { _activeConvId.value.takeUnless { it.startsWith("_pending_") }.orEmpty() }
            val cwd = sessionCwd.ifBlank { _workspaceContext.value?.cwd.orEmpty() }
            if (bridgeId.isNotBlank() && targetConv.isNotBlank() && cwd.isNotBlank()) {
                val resumed = runCatchingNonCancel {
                    repo.resumeSession(bridgeId, tool, cwd, targetConv) { _toast.value = "会话已恢复" }
                }.getOrElse { err ->
                    _toast.value = formatUserFacingError(err, "续接会话失败")
                    return null
                }
                _nvimHandover.value = NvimHandoverState()
                sid = resumed.id
                _isRpcSession.value = repo.isRpcSession(bridgeId, resumed.id)
                dev.ddgrcf.sidekick.nav.ActiveSessionTracker.enter(bridgeId, resumed.id)
                coordinator.setContentDemand(
                    bridgeId,
                    resumed.id,
                    desiredStreams(structured, _livePtyStreamEnabled.value),
                    resumed.conversation?.id?.ifBlank { targetConv } ?: targetConv,
                )
                return resumed.id
            }
            _toast.value = "当前会话尚无完整上下文，无法续接发送"
            return null
        }
        val cur = sid
        if (cur.startsWith("_resume_")) {
            _toast.value = resumeError ?: "会话尚未就绪，请稍候重试"
            return null
        }
        return cur
    }

    private suspend fun closeChat(target: String) {
        if (target != sid || _sessionClosed.value || _switchingMode.value != null ||
            _nativeTerminal.value.switchingToTerminal || _nvimHandover.value.active || _stoppingSession.value
        ) return
        _sessionClosed.value = true
        clearCompaction()
        compactRequestJob?.cancel()
        compactRequestJob = null
        optimistic.clearOptimisticUserMessages()
        _streamingDraft.value = StreamingMessageState()
        _interactiveDialog.value = null
        requests.reset()
        _sessionConfig.update { it?.copy(isRunning = false, turnStartedUnixMs = 0L) }
        updateTurnClockAndContext()
        coordinator.clearContentDemand(bridgeId, target)
        repo.markSessionClosed(bridgeId, target)
    }

    private suspend fun checkMissingSession(target: String, err: Throwable) {
        if (err is RpcRemoteException && err.codeName == ErrorCode.ERROR_CODE_NOT_FOUND.name &&
            repo.knownIsRpcSession(bridgeId, target) == true
        ) closeChat(target)
    }

    private var forking = false

    fun forkConversation(parent: String, cwd: String, open: (String, String, String, String, Boolean) -> Unit) {
        if (forking || tool != "codex" || parent.isBlank() || parent != _activeConvId.value) return
        val workspace = cwd.ifBlank { fileBrowseCwd() }
        if (workspace.isBlank()) {
            _toast.value = "工作目录尚未加载"
            return
        }
        if (_streamingDraft.value.active || _sessionConfig.value?.isRunning == true) {
            _toast.value = "请等本轮结束后再创建分支"
            return
        }
        val bridge = bridgeId
        forking = true
        viewModelScope.launch {
            try {
                runCatchingNonCancel {
                    val branch = checkNotNull(repo.startSession(bridge, "codex", workspace, forkFrom = parent))
                    val id = branch.conversation?.id.orEmpty()
                    check(id.isNotBlank() && id != parent)
                    if (bridge == bridgeId && parent == _activeConvId.value) {
                        open(branch.id, "codex", branch.title.ifBlank { "Codex 分支" }, id, true)
                    }
                }.onFailure { _toast.value = formatUserFacingError(it, "创建分支失败，请确认 Bridge 支持 Fork") }
            } finally {
                forking = false
            }
        }
    }

    fun taskHistory(bridge: String) = repo.observeHistory(bridge)

    fun refreshTaskHistory() {
        val bridge = bridgeId
        if (bridge.isNotBlank()) viewModelScope.launch {
            runCatchingNonCancel { repo.refreshHistory(bridge) }
                .onFailure { _toast.value = "子任务历史刷新失败" }
        }
    }

    fun historyEntry(bridge: String, provider: String, id: String) =
        repo.observeHistoryEntry(bridge, provider, id)

    fun resumeConversation(joinOnly: Boolean = false, onReady: (String, String) -> Unit) {
        if ((!previewingHistory && !_sessionClosed.value) || _switchingMode.value != null) return
        val target = sid
        val cid = _activeConvId.value
        val cwd = sessionCwd.ifBlank { _workspaceContext.value?.cwd.orEmpty() }
        val key = RestoreKey(bridgeId, tool, cid, cwd)
        if (joinOnly) {
            val status = repo.restoreStatus.value[key]
            if (status != RestoreStatus.RUNNING && status != RestoreStatus.RETRYING) return
        }
        if (cid.isBlank() || cid.startsWith("_pending_") || cwd.isBlank()) {
            _toast.value = "缺少会话信息，请从历史记录恢复"
            return
        }
        _switchingMode.value = "rpc"
        resumeJob = viewModelScope.launch {
            try {
                val session = if (joinOnly) {
                    repo.joinRestore(key) ?: return@launch
                } else {
                    repo.resumeSession(bridgeId, tool, cwd, cid) { _toast.value = "会话已恢复" }
                }
                if (target == sid && (previewingHistory || _sessionClosed.value)) onReady(session.id, cid)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                if (target == sid) _toast.value = formatUserFacingError(err, "恢复会话失败")
            } finally {
                if (target == sid) _switchingMode.value = null
            }
        }
    }

    // 配置推送可能先于 Hello，只暂存权限字段，握手完成后不重复请求整个配置。
    private var pendingAccess: Pair<RuntimeModeUi, List<RuntimeModeUi>>? = null

    private fun applyPendingAccess(bid: String) {
        if (bridgeId != bid) return
        val (mode, modes) = pendingAccess ?: return
        pendingAccess = null
        val current = _sessionConfig.value ?: return
        if (current.sessionId == sid && repo.supportsNativeAccess(bid)) {
            _sessionConfig.value = current.copy(runtimeMode = mode, supportedRuntimeModes = modes)
        }
    }

    private fun applyServerConfig(received: SessionConfigUi) {
        if (_sessionClosed.value) return
        if (received.sessionId.isNotBlank() && received.sessionId != sid) return
        val verified = repo.supportsNativeAccess(bridgeId)
        pendingAccess = if (verified) null else received.runtimeMode to received.supportedRuntimeModes
        val incoming = if (verified) received else received.copy(
            runtimeMode = RuntimeModeUi.UNSPECIFIED,
            supportedRuntimeModes = emptyList(),
        )
        if (incoming.sessionId == sid && repo.knownIsRpcSession(bridgeId, sid) != false &&
            bridgeId.isNotBlank() &&
            sid.isNotBlank() &&
            !sid.startsWith("_resume_")
        ) {
            repo.markRpcSession(bridgeId, sid)
            _isRpcSession.value = true
        }
        _sessionConfig.value = incoming.resolveQuota(tool, _sessionConfig.value?.quota, latestToolQuota)
        if (incoming.isRunning && !_streamingDraft.value.active && !_compactingInFlight.value && !isCompactingTail()) {
            val fallbackModel = _messages.value
                .lastOrNull { it.role.contains("ASSISTANT", ignoreCase = true) && !it.model.isNullOrBlank() }
                ?.model
            _streamingDraft.value = reconcileDraftWithRunningConfig(
                current = _streamingDraft.value,
                config = incoming,
                fallbackModel = fallbackModel,
            )
        } else if (!incoming.isRunning) {
            clearStreamingDraftIfIdle()
        }
        // Joining a turn that is already running: the bridge owns the start time, so the
        // elapsed clock continues instead of restarting here. A start time in the future
        // means the two clocks disagree — falling back to "now" keeps the timer sane
        // instead of counting from a negative offset.
        val bridgeTurnStart = incoming.turnStartedUnixMs
        if (incoming.isRunning && bridgeTurnStart > 0L && bridgeTurnStart <= System.currentTimeMillis()) {
            _turnStartedMs.value = bridgeTurnStart
        }
        updateTurnClockAndContext()
    }

    /**
     * Fills the usage/context badge after an attach that did not carry it.
     *
     * `config_updated` is a push with no replay: the bridge refreshes usage on a goroutine
     * while the phone is subscribing, so the first push can land before the subscription
     * exists. Reading the config back a couple of times converges on the values the agent
     * already has, without a spinner.
     */
    private suspend fun backfillSessionUsage() {
        val targetBridge = bridgeId
        val targetSid = sid
        repeat(USAGE_BACKFILL_DELAYS_MS.size) { attempt ->
            if (bridgeId != targetBridge || !shouldBackfillUsage(_sessionConfig.value)) return
            delay(USAGE_BACKFILL_DELAYS_MS[attempt])
            val currentSid = sid
            if (!shouldBackfillUsage(_sessionConfig.value)) return
            if (bridgeId != targetBridge || currentSid != targetSid || currentSid.isBlank() || currentSid.startsWith("_resume_")) return
            val cfg = runCatchingNonCancel { repo.getSessionConfig(targetBridge, currentSid) }.getOrNull()
            if (cfg == null) return@repeat
            if (bridgeId != targetBridge || sid != targetSid) return
            // A live push may have overtaken the request. Never roll back model or running state.
            val incoming = cfg.toUi()
            val current = _sessionConfig.value
            if (current == null) {
                applyServerConfig(incoming)
                return@repeat
            }
            if (!shouldBackfillUsage(current)) return
            if (incoming.sessionId.isNotBlank() && incoming.sessionId != targetSid) return
            if (current.model.isNotBlank() && current.model != incoming.model) return@repeat
            val usage = incoming.contextUsage ?: return@repeat
            if (usage.percent !in 0..100 && current.contextUsage != null) return@repeat
            ChatTrace.i(
                "vm.config",
                "backfill attempt=${attempt + 1} sid=$currentSid ctx=${cfg.context_usage?.percent} model='${cfg.model}'",
            )
            _sessionConfig.value = current.copy(contextUsage = usage)
        }
    }

    private fun clearStreamingDraftIfIdle() {
        if (!shouldClearDraftOnIdle(_streamingDraft.value, optimisticUserMessages.value, System.currentTimeMillis())) return
        _streamingDraft.value = _streamingDraft.value.copy(active = false, text = "", thinking = "", status = "")
    }

    private fun desiredStreams(
        structuredHistory: Boolean,
        livePty: Boolean,
        viewMode: SessionViewMode = _viewMode.value,
    ): List<Stream> = when {
        repo.isRpcSession(bridgeId, sid) -> listOf(Stream.STREAM_MESSAGES)
        viewMode == SessionViewMode.TERMINAL -> {
            if (structuredHistory) listOf(Stream.STREAM_PTY, Stream.STREAM_MESSAGES)
            else listOf(Stream.STREAM_PTY)
        }
        structuredHistory && livePty -> listOf(Stream.STREAM_SCREEN, Stream.STREAM_MESSAGES)
        structuredHistory -> listOf(Stream.STREAM_MESSAGES)
        else -> listOf(Stream.STREAM_PTY)
    }

    fun setLivePtyStreamEnabled(enabled: Boolean) {
        if (previewingHistory) return
        if (_livePtyStreamEnabled.value == enabled) return
        _livePtyStreamEnabled.value = enabled
        if (bridgeId.isNotBlank() && sid.isNotBlank() && structured) {
            coordinator.setContentDemand(bridgeId, sid, desiredStreams(structured, enabled), convId)
        }
    }

    fun setViewMode(mode: SessionViewMode) {
        if (previewingHistory) return
        val effective = if (tool.equals("shell", ignoreCase = true)) {
            SessionViewMode.TERMINAL
        } else {
            mode
        }
        if (_viewMode.value == effective) return
        _ptyOutputEvents.resetReplayCache()
        _viewMode.value = effective
        if (effective == SessionViewMode.TERMINAL) {
            lastSentPtyResize = null
            _nativeTerminal.update { it.copy(error = null) }
        }
        if (bridgeId.isNotBlank() && sid.isNotBlank() && !sid.startsWith("_resume_")) {
            coordinator.setContentDemand(
                bridgeId,
                sid,
                desiredStreams(structured, _livePtyStreamEnabled.value, effective),
                convId,
            )
        }
    }

    fun sendPtyBytes(bytes: ByteArray) {
        if (bridgeId.isBlank() || sid.isBlank() || bytes.isEmpty()) return
        if (sid.startsWith("_resume_")) return
        viewModelScope.launch {
            runCatching { repo.ptyWrite(bridgeId, sid, bytes) }
                .onFailure { err ->
                    ChatTrace.w("vm.pty", "ptyWrite failed sid=$sid: ${err.message}")
                }
        }
    }

    fun resizePty(cols: Int, rows: Int, force: Boolean = _nativeTerminal.value.forceFitPhone) {
        if (bridgeId.isBlank() || sid.isBlank() || cols < 20 || rows < 8) return
        if (sid.startsWith("_resume_") || _isRpcSession.value) return
        val key = Triple(cols, rows, force)
        if (lastSentPtyResize == key) return
        lastSentPtyResize = key
        viewModelScope.launch {
            runCatching { repo.ptyResize(bridgeId, sid, cols, rows, force) }
                .onFailure { err ->
                    ChatTrace.w("vm.pty", "ptyResize failed sid=$sid: ${err.message}")
                }
        }
    }

    fun toggleTerminalForceFit(phoneCols: Int, phoneRows: Int) {
        val nextForce = !_nativeTerminal.value.forceFitPhone
        _nativeTerminal.update { it.copy(forceFitPhone = nextForce) }
        lastSentPtyResize = null
        if (phoneCols >= 20 && phoneRows >= 8) {
            resizePty(phoneCols, phoneRows, force = nextForce)
        }
    }

    /**
     * Whether this session is mid-turn right now.
     *
     * Switching transport (terminal <-> streaming) is a process hand-over, so both
     * directions kill the running agent. There is no single authority for "busy"
     * across the two modes: a streaming session reports it in its config, a terminal
     * session only through recent output, so both signals are consulted.
     */
    private fun isTurnInFlight(): Boolean {
        if (_streamingDraft.value.active) return true
        if (_sessionConfig.value?.isRunning == true) return true
        // Terminal mode has no config channel: recent PTY traffic is the only clue.
        if (_viewMode.value == SessionViewMode.TERMINAL && _lastEventMs.value > 0L) {
            return System.currentTimeMillis() - _lastEventMs.value < PTY_BUSY_WINDOW_MS
        }
        return false
    }

    fun cancelPendingTerminalSwitch() {
        pendingTerminalSwitchJob?.cancel()
        pendingTerminalSwitchJob = null
        if (_pendingTerminalSwitch.value) {
            _pendingTerminalSwitch.value = false
            _toast.value = "已取消自动切终端"
        }
    }

    fun switchToNativeTerminal(
        cols: Int = 60,
        rows: Int = 28,
        onReady: (sid: String, tool: String, title: String, convId: String, structured: Boolean, initialTerminalMode: Boolean) -> Unit,
    ) {
        val currentBridgeId = bridgeId
        val currentSid = sid
        if (currentBridgeId.isBlank() || currentSid.isBlank() || currentSid.startsWith("_resume_")) {
            _toast.value = "当前会话尚未就绪，暂无法切换到终端"
            return
        }
        if (!_isRpcSession.value) {
            pendingTerminalSwitchJob?.cancel()
            pendingTerminalSwitchJob = null
            _pendingTerminalSwitch.value = false
            setViewMode(SessionViewMode.TERMINAL)
            return
        }
        if (_switchingMode.value != null || _nativeTerminal.value.switchingToTerminal) return
        // Switching transport restarts the agent process, so a turn in flight cannot be
        // hand-over mid-stream. Queue the switch instead and execute it once the turn settles.
        if (isTurnInFlight()) {
            if (_pendingTerminalSwitch.value) {
                cancelPendingTerminalSwitch()
                return
            }
            _pendingTerminalSwitch.value = true
            _toast.value = "已排队：本轮结束后自动切入终端"
            pendingTerminalSwitchJob?.cancel()
            pendingTerminalSwitchJob = viewModelScope.launch {
                val idleFlow = combine(_streamingDraft, _sessionConfig, _isRpcSession) { draft, cfg, rpc ->
                    !rpc || (!draft.active && cfg?.isRunning != true)
                }
                while (true) {
                    idleFlow.first { it }
                    // Guard against brief idle gaps between consecutive tool calls in the same turn.
                    delay(400L)
                    if (bridgeId != currentBridgeId || sid != currentSid) {
                        _pendingTerminalSwitch.value = false
                        return@launch
                    }
                    if (!isTurnInFlight()) break
                }
                _pendingTerminalSwitch.value = false
                pendingTerminalSwitchJob = null
                switchToNativeTerminal(cols, rows, onReady)
            }
            return
        }
        pendingTerminalSwitchJob?.cancel()
        pendingTerminalSwitchJob = null
        _pendingTerminalSwitch.value = false
        viewModelScope.launch {
            _switchingMode.value = "terminal"
            _nativeTerminal.update { it.copy(switchingToTerminal = true, error = null) }
            runCatchingNonCancel {
                repo.switchToTerminal(currentBridgeId, currentSid, cols, rows)
            }.onSuccess { sess ->
                _switchingMode.value = null
                _nativeTerminal.update { it.copy(switchingToTerminal = false) }
                if (sess != null) {
                    repo.unmarkRpcSession(currentBridgeId, sess.id)
                    _toast.value = "已切换为终端"
                    onReady(
                        sess.id,
                        sess.tool,
                        sess.title.ifBlank { "${sess.tool} · terminal" },
                        sess.conversation?.id.orEmpty(),
                        !sess.tool.equals("shell", ignoreCase = true),
                        true,
                    )
                } else {
                    _toast.value = "切换终端失败：未返回新会话"
                }
            }.onFailure { err ->
                val msg = formatUserFacingError(err, "切换终端失败")
                _switchingMode.value = null
                _nativeTerminal.update { it.copy(switchingToTerminal = false, error = msg) }
                _toast.value = msg
            }
        }
    }

    fun attach(
        bridgeId: String,
        sid: String,
        tool: String,
        convId: String,
        structuredHistory: Boolean,
        historyOnly: Boolean = false,
        pendingResume: Boolean = false,
        resumeCwd: String = "",
        initialTerminalMode: Boolean = false,
    ) {
        android.util.Log.i(
            "SidekickAttach",
            "attach bridge=$bridgeId sid=$sid convId='$convId' structured=$structuredHistory pendingResume=$pendingResume " +
                "currentBridge=${this.bridgeId} currentSid=${this.sid} currentConv=${this.convId}",
        )
        if (activeJob?.isActive == true && this.bridgeId == bridgeId && previewingHistory == historyOnly && (this.sid == sid || this.routeSid == sid)) {
            if (convId.isNotBlank() && _activeConvId.value.startsWith("_pending_")) {
                android.util.Log.i("SidekickAttach", "attach late-binding convId='$convId' on active sid=$sid")
                ChatTrace.i("vm.attach", "late-bind convId=$convId sid=$sid (was ${_activeConvId.value})")
                this.convId = convId
                _activeConvId.value = convId
                _pendingConvAwaiting.value = false
                OptimisticPromptCache.migrate(bridgeId, sid, convId)
                optimistic.restoreOptimisticUserMessages(convId)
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
                    activeJob?.let { parent ->
                        CoroutineScope(viewModelScope.coroutineContext + parent).launch {
                            runCatchingNonCancel {
                                writer.flush()
                                repo.rebindConversation(bridgeId, sid, "_pending_$sid", convId)
                            }
                                .onFailure { ChatTrace.w("vm.attach", "late-bind rebind failed", it) }
                            if (_activeConvId.value == convId) checkHistory(convId)
                        }
                    }
                }
            } else {
                recoverForeground()
            }
            return
        }
        nvimHandoverJob?.cancel()
        // Every attach starts fresh collectors. Without cancelling the previous ones they piled
        // up per session switch, each still writing `_messages` for its own conversation, so the
        // transcript could be overwritten by a stale observer.
        autoSummaryJob?.cancel()
        manualSummaryJob?.cancel()
        resumeJob?.cancel()
        resumeJob = null
        resumeError = null
        streaming.reset()
        firstOutput.reset()
        incomingTiming = null
        replyStartedMs = null
        historySync.cancel()
        requests.reset()
        writer.drain()
        val previousBridgeId = this.bridgeId
        val previousSid = this.sid
        if (previousBridgeId.isNotBlank() && previousSid.isNotBlank() && (previousBridgeId != bridgeId || previousSid != sid)) {
            dev.ddgrcf.sidekick.nav.ActiveSessionTracker.leave(previousBridgeId, previousSid)
            if (!_nvimHandover.value.active) {
                coordinator.clearContentDemand(previousBridgeId, previousSid)
            }
            sendingAttachments?.cancel()
            _sentAttachmentText.value = null
            _sendingFiles.value = false
            _pendingAttachments.value = emptyList()
            mediaController.reset()
        }
        this.bridgeId = bridgeId
        this.sid = sid
        this.routeSid = sid
        previewingHistory = historyOnly
        _previewOwner.value = null
        _sessionClosed.value = false
        this.tool = tool
        this.convId = convId
        if (!historyOnly) repo.notifySessionOpened(bridgeId, sid)
        this.sessionCwd = resumeCwd
        this.structured = structuredHistory
        this.lastPromptMaxSeq = 0L
        accessJob?.cancel()
        _changingAccess.value = false
        maintenanceJob?.cancel()
        _maintenance.value = AgentMaintenanceUi()
        resetEvents()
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
            btw.reset()
            clearCompaction()
            compactRequestJob?.cancel()
            compactRequestJob = null
            lastStaleCompactRefreshSeq = 0L
        }
        optimistic.bind(historyOnly)
        _streamingDraft.value = StreamingMessageState()
        _interactiveDialog.value = null
        latestToolQuota = null
        pendingAccess = null
        _sessionConfig.value = null
        workspaceJob?.cancel()
        workspaceRequest = null
        _workspaceContext.value = null
        _workspaceContextLoading.value = false
        configRefreshGen++
        configRefreshJob?.cancel()
        configRefreshJob = null
        agentDefaults.reset()
        pendingConfigRefreshSignal?.cancel()
        pendingConfigRefreshSignal = null
        _sessionConfigRefreshing.value = false
        interruptResetJob?.cancel()
        interruptResetJob = null
        _interruptingTurn.value = false
        _stoppingSession.value = false
        browser.reset()
        _turnStartedMs.value = null
        _lastEventMs.value = 0L
        _lastResumeCommand.value = null
        _nvimHandover.value = NvimHandoverState()
        _isRpcSession.value = repo.isRpcSession(bridgeId, sid)
        _switchingMode.value = null
        pendingTerminalSwitchJob?.cancel()
        pendingTerminalSwitchJob = null
        _pendingTerminalSwitch.value = false
        _cacheLoaded.value = false
        _livePtyStreamEnabled.value = false
        _viewMode.value = if (initialTerminalMode || tool.equals("shell", ignoreCase = true)) {
            SessionViewMode.TERMINAL
        } else {
            SessionViewMode.CHAT
        }
        _ptyOutputEvents.resetReplayCache()
        _nativeTerminal.value = NativeTerminalState()
        lastSentPtyResize = null
        selectionGeneration++
        selectionJob?.cancel()
        selectionBackfill?.cancel()
        val freshSession = !historyOnly && !pendingResume && repo.consumeFreshSession(bridgeId, sid)
        _syncingHistory.value = !freshSession && structuredHistory && convId.isNotBlank()
        _pendingConvAwaiting.value = !freshSession && structuredHistory && convId.isBlank()
        _activeConvId.value = convId.ifBlank { "_pending_$sid" }
        android.util.Log.i("SidekickAttach", "initial _activeConvId='${_activeConvId.value}'")
        _slashCommands.value = coreBuiltinSlashCommands(tool)

        val cachedTools = repo.cachedTools(bridgeId)
        if (cachedTools != null) {
            _availableTools.value = cachedTools
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            if (structuredHistory || historyOnly) {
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
            }
            if (historyOnly) {
                // 预览期间其他设备也可能恢复同一段对话。只观察本地缓存，不创建远端订阅。
                val key = ConversationKey(bridgeId, tool, convId)
                launch {
                    repo.observeSessions(bridgeId).collect { rows ->
                        _previewOwner.value = rows.firstOrNull { it.liveKey() == key }?.sid
                    }
                }
                messagesJob = launch {
                    observeWindow(bridgeId, convId).conflate().collect { rows ->
                        _cacheLoaded.value = true
                        _messages.value = rows
                    }
                }
                checkHistory(convId)
                return@launch
            }
            if (!tool.usesModelQuota()) launch {
                val key = tool.trim().lowercase().let { if (it == "agy") "antigravity" else it }
                repo.observeToolQuotas(bridgeId).map { it[key] }.distinctUntilChanged().collect { q ->
                    latestToolQuota = q?.toUi()
                    _sessionConfig.update { it?.withLatestQuota(latestToolQuota) }
                }
            }
            var resolvedConvId = convId.ifBlank {
                repo.getCachedSession(bridgeId, sid)?.convId.orEmpty()
            }
            if (resolvedConvId.isNotBlank() && this@SessionViewModel.convId != resolvedConvId) {
                if (structuredHistory && _activeConvId.value.startsWith("_pending_")) {
                    val pending = _activeConvId.value
                    runCatchingNonCancel {
                        writer.flush()
                        repo.rebindConversation(bridgeId, sid, pending, resolvedConvId)
                    }.onFailure { ChatTrace.w("vm.attach", "cached conversation rebind failed", it) }
                    if (_activeConvId.value != pending) resolvedConvId = _activeConvId.value
                }
                this@SessionViewModel.convId = resolvedConvId
                _activeConvId.value = resolvedConvId
                _pendingConvAwaiting.value = false
                OptimisticPromptCache.migrate(bridgeId, sid, resolvedConvId)
                optimistic.restoreOptimisticUserMessages(resolvedConvId)
                if (structuredHistory) {
                    _syncingHistory.value = true
                }
            }

            if (cachedTools == null) {
                launch {
                    runCatchingNonCancel { repo.hello(bridgeId) }
                        .onSuccess { (toolsList, _) ->
                            coordinator.markHelloDone(bridgeId)
                            applyPendingAccess(bridgeId)
                            _availableTools.value = toolsList
                        }
                        .onFailure { e ->
                            ChatTrace.e("vm.attach", "hello failed: ${e.message}")
                            if (!isTransientConnectionError(e)) {
                                _toast.value = formatUserFacingError(e, "连接工作站失败")
                            }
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
                    if (self != null && !sid.startsWith("_resume_")) {
                        repo.knownIsRpcSession(bridgeId, sid)?.let { rpc ->
                            if (_isRpcSession.value != rpc) {
                                _isRpcSession.value = rpc
                            }
                        }
                    }
                    self?.cwd?.takeIf { it.isNotBlank() }?.let { cwd ->
                        if (sessionCwd != cwd) {
                            sessionCwd = cwd
                            if (_workspaceContext.value?.cwd != cwd) refreshWorkspaceContext()
                        }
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
                        OptimisticPromptCache.migrate(bridgeId, sid, knownConv)
                        optimistic.restoreOptimisticUserMessages(knownConv)
                        // Keep the subscription cursor on the conversation the screen now shows.
                        coordinator.setContentDemand(
                            bridgeId,
                            sid,
                            desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                            knownConv,
                        )
                        if (structuredHistory) launch {
                            runCatchingNonCancel {
                                writer.flush()
                                repo.rebindConversation(bridgeId, sid, prevPending, knownConv)
                            }
                                .onFailure { ChatTrace.w("vm.conv", "late conv rebind failed", it) }
                            if (_activeConvId.value == knownConv) checkHistory(knownConv)
                        }
                    }
                }
            }
            if (structuredHistory) {
                messagesJob = observeTranscript(bridgeId, sid)
            } else {
                _cacheLoaded.value = true
            }
            eventsJob = observeSessionEvents(bridgeId, tool, structuredHistory)

            suspend fun runPendingResume() {
                val res = runCatchingNonCancel {
                    repo.resumeSession(bridgeId, tool, resumeCwd, convId) { _toast.value = "会话已恢复" }
                }
                val sess = res.getOrNull()
                if (sess == null) {
                    val err = res.exceptionOrNull()
                    val msg = formatUserFacingError(err, "恢复会话失败")
                    resumeError = msg
                    _toast.value = msg
                    return
                }
                resumeError = null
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
                runCatchingNonCancel { repo.getSessionConfig(bridgeId, sess.id) }.getOrNull()?.let { cfg ->
                    applyServerConfig(cfg.toUi())
                }
            }

            if (pendingResume && convId.isNotBlank()) {
                resumeJob = launch { runPendingResume() }
                if (structuredHistory && resolvedConvId.isNotBlank()) checkHistory(resolvedConvId)
            } else if (structuredHistory && resolvedConvId.isNotBlank()) {
                // 在历史 RPC 前登记订阅。Room 会拒绝用迟到的历史页覆盖更新的推送。
                coordinator.setContentDemand(
                    bridgeId, sid, desiredStreams(structuredHistory, _livePtyStreamEnabled.value), resolvedConvId,
                )
                checkHistory(resolvedConvId, showProgress = !freshSession)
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
                    checkHistory(_activeConvId.value)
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
                if (_isRpcSession.value) launch { refreshSessionConfig(false) }
                // Switching back from the terminal view arrives on a freshly started session
                // whose context usage/usage metrics are still empty: the bridge refreshes them
                // asynchronously and pushes `config_updated`, but that event has no replay, so a
                // push racing the subscribe is simply lost and the Ctx badge stays blank until
                // the next turn. Poll a bounded couple of times instead of showing nothing.
                if (_isRpcSession.value) launch { backfillSessionUsage() }
            }
            launch {
                var hadConnectedOnce = false
                repo.connectionState.collect { state ->
                    if (state == ConnectionState.CONNECTED) {
                        if (_availableTools.value.isEmpty()) {
                            launch {
                                runCatchingNonCancel { repo.hello(bridgeId) }
                                    .onSuccess { (toolsList, _) ->
                                        coordinator.markHelloDone(bridgeId)
                                        applyPendingAccess(bridgeId)
                                        _availableTools.value = toolsList
                                    }
                            }
                        }
                        val activeSid = this@SessionViewModel.sid
                        if (activeSid.startsWith("_resume_")) {
                            if (pendingResume && convId.isNotBlank() && resumeJob?.isActive != true) {
                                ChatTrace.i("vm.resume", "relaunch on reconnect conv=$convId")
                                resumeJob = launch { runPendingResume() }
                            }
                            hadConnectedOnce = true
                            return@collect
                        }
                        if (structuredHistory && hadConnectedOnce) {
                            recoverForeground()
                        }
                        if ((hadConnectedOnce || repo.knownIsRpcSession(bridgeId, activeSid) == null) &&
                            repo.knownIsRpcSession(bridgeId, activeSid) != false
                        ) runCatchingNonCancel { repo.getSessionConfig(bridgeId, activeSid) }.onFailure { checkMissingSession(activeSid, it) }.getOrNull()?.let { cfg ->
                            applyServerConfig(cfg.toUi())
                        }
                        if (hadConnectedOnce) {
                            refreshWorkspaceContext(includeDiff = false)
                        }
                        hadConnectedOnce = true
                    }
                }
            }
        }
    }

    private fun CoroutineScope.observeTranscript(bridgeId: String, sid: String) = launch {
        _activeConvId
            .flatMapLatest { cid ->
                // A resumed or mux-owned session often has no conversation id yet: the
                // route carries the session id only, and `list_sessions` fills convId in
                // later. Reading the sid partition shows the cached transcript now
                // instead of an empty `_pending_` page until that round trip lands.
                if (cid.startsWith("_pending_")) {
                    window = null
                    ChatTrace.i("vm.observe", "watch by sid (pending) sid=$sid")
                    repo.observeMessagesBySid(bridgeId, sid)
                } else {
                    ChatTrace.i("vm.observe", "watch by conv sid=$sid conv=$cid")
                    observeWindow(bridgeId, cid)
                }
            }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .conflate() // Room emits complete snapshots. Live events are persisted separately.
            .collect { msgs ->
                // A throw inside this collector used to kill the Room subscription for the
                // rest of the screen's life: rows kept arriving in the database while the
                // transcript froze, and only re-entering the session (fresh collector)
                // showed them again.
                try {
                    _cacheLoaded.value = true
                    _messages.value = msgs
                    reconcileStreamingWithMessages(msgs)
                    maybeUpdateSummary(msgs)
                } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    ChatTrace.e("vm.observe", "transcript observer crashed sid=$sid", t)
                }
            }
    }

    // The owning job is cancelled on detach. Resolve sid from the live session after resume.
    private fun CoroutineScope.observeSessionEvents(
        bridgeId: String,
        tool: String,
        structuredHistory: Boolean,
    ) = launch {
        // A re-subscribe (reconnect, bridge restart, conversation switch) starts a new
        // generation on the bridge: event_seq and draft revisions restart from the
        // beginning. Keeping the old baselines made every event of the new generation
        // look stale, so the screen froze until the counter passed the old high-water
        // mark — and only re-entering the session reset it.
        launch {
            coordinator.established.collect { est ->
                if (est.bridgeId != bridgeId || est.sid != this@SessionViewModel.sid) return@collect
                if (cursor.sequence == 0L && cursor.revision == 0L && cursor.turn.isEmpty()) return@collect
                ChatTrace.i(
                    "vm.sub",
                    "subscription (re)established conv=${est.convId} streams=${est.streams}; " +
                        "resetting baselines (eventSeq=${cursor.sequence} draftRev=${cursor.revision})",
                )
                resetEvents()
                resyncAfterGap()
            }
        }
        // Terminal events are pushes: if one is lost the spinner stays up until the
        // screen is recreated. Probe the authoritative config when the session claims to
        // be running but nothing has arrived for a while.
        launch {
            var lastProbeMs = 0L
            while (true) {
                if (!_streamingDraft.value.active && _sessionConfig.value?.isRunning != true) {
                    combine(isStreamingActive, _sessionConfig) { active, cfg -> active || cfg?.isRunning == true }
                        .first { it }
                }
                delay(RUNNING_WATCHDOG_TICK_MS)
                val running = _streamingDraft.value.active || _sessionConfig.value?.isRunning == true
                if (!running || _sessionConfigRefreshing.value) continue
                val nowMs = System.currentTimeMillis()
                val silentMs = nowMs - maxOf(_lastEventMs.value, lastProbeMs)
                if (silentMs < RUNNING_WATCHDOG_MS) continue
                lastProbeMs = nowMs
                ChatTrace.i("vm.watchdog", "no event for ${silentMs}ms while running; refreshing config sid=$sid")
                refreshSessionConfig(false)
                if (structuredHistory) resyncAfterGap()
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
                if (_sessionClosed.value) return@collect
                if (se.session_id != activeSid) {
                    ChatTrace.d("vm.event", "drop event for other sid=${se.session_id} (active=$activeSid)")
                    return@collect
                }
                _lastEventMs.value = System.currentTimeMillis()
                val evSeq = se.event_seq
                val previous = cursor.sequence
                when (cursor.event(evSeq)) {
                    SubscriptionCursor.Event.STALE -> {
                        ChatTrace.w("event.sequence", "drop seq=$evSeq last=$previous sid=$activeSid")
                        return@collect
                    }
                    SubscriptionCursor.Event.GAP -> {
                        ChatTrace.w("event.sequence", "gap $previous -> $evSeq sid=$activeSid")
                        resyncAfterGap()
                    }
                    SubscriptionCursor.Event.ACCEPT -> Unit
                }
                ChatTrace.d(
                    "vm.event",
                    "event sid=${se.session_id} conv=${_activeConvId.value} seq=$evSeq " +
                        "message=${se.message?.seq} draft=${se.draft?.active} screen=${se.screen?.revision} " +
                        "updated=${se.updated?.conversation?.id} reset=${se.reset}",
                )
                when {
                    se.pty_output != null -> {
                        val po = se.pty_output!!
                        _nativeTerminal.update { cur ->
                            cur.copy(
                                remoteCols = if (po.cols > 0) po.cols else cur.remoteCols,
                                remoteRows = if (po.rows > 0) po.rows else cur.remoteRows,
                                attachedLocally = po.attached_locally,
                                streamConnected = true,
                                error = null,
                            )
                        }
                        val bytes = po.data_.toByteArray()
                        if (bytes.isNotEmpty() || po.reset) {
                            if (po.reset) _ptyOutputEvents.resetReplayCache()
                            _ptyOutputEvents.emit(
                                PtyOutputChunk(
                                    data = bytes,
                                    reset = po.reset,
                                    cols = po.cols,
                                    rows = po.rows,
                                ),
                            )
                        }
                    }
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
                                writer.flush()
                                val prevCid = _activeConvId.value
                                ChatTrace.i(
                                    "vm.conv",
                                    "updated event conv $prevCid -> $updatedCid sid=$sid",
                                )
                                this@SessionViewModel.convId = updatedCid
                                _pendingConvAwaiting.value = false
                                if (prevCid.startsWith("_pending_") && prevCid != updatedCid) {
                                    repo.rebindConversation(bridgeId, activeSid, prevCid, updatedCid)
                                }
                                android.util.Log.i("SidekickAttach", "updated event: convId '$prevCid' -> '$updatedCid'")
                                _activeConvId.value = updatedCid
                                OptimisticPromptCache.migrate(bridgeId, sid, updatedCid)
                                optimistic.restoreOptimisticUserMessages(updatedCid)
                                // Same cursor rule as the other late-binding paths: the
                                // subscription must resume from the new conversation's seq.
                                coordinator.setContentDemand(
                                    bridgeId,
                                    sid,
                                    desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                                    updatedCid,
                                )
                                checkHistory(updatedCid)
                            }
                        }
                    }
                    se.draft != null && structuredHistory -> {
                        val d = se.draft!!
                        if (ChatTrace.verbose) ChatTrace.d(
                            "vm.draft",
                            "draft active=${d.active} textLen=${d.text.length} thinkLen=${d.thinking.length} " +
                                "status='${d.status}' model='${d.model}' turn='${d.turn_id}' rev=${d.revision} " +
                                "conv=${_activeConvId.value}",
                        )
                        val previousTurn = cursor.turn
                        val latestUser = _messages.value.lastOrNull { it.role.contains("USER", ignoreCase = true) }?.seq ?: 0L
                        if (!cursor.draft(d.turn_id, d.revision, latestUser)) {
                            ChatTrace.w("vm.draft", "drop turn=${d.turn_id} rev=${d.revision} latest=$latestUser")
                            return@collect
                        }
                        if (previousTurn != cursor.turn) {
                            streaming.reset()
                            incomingTiming = null
                        }
                        if (d.active && (d.text.isNotEmpty() || d.thinking.isNotEmpty())) {
                            firstOutput.receive(d.turn_id)?.let {
                                incomingTiming = it
                                ChatTrace.i("output.first", "source=draft waitMs=${it.waitMs}")
                            }
                        }
                        if (replyStartedMs != null && d.active && (d.text.isNotBlank() || d.thinking.isNotBlank())) {
                            traceNextContent("draft")
                        }
                        // 压缩已有独立进度行，状态草稿不能再画一行“思考中”。
                        if (d.active && d.text.isBlank() && d.thinking.isBlank() &&
                            (_compactingInFlight.value || isCompactingTail())
                        ) return@collect
                        streaming.submit(d.active, d.text, d.thinking, d.status, d.model)
                    }
                    se.config_updated != null -> {
                        if (evSeq == 1L) requests.startSnapshot()
                        val cfg = se.config_updated!!.toUi()
                        if (!tool.usesModelQuota()) {
                            se.config_updated!!.quota?.let { repo.mergeToolQuotas(bridgeId, mapOf(tool to it)) }
                        }
                        val nowMs = System.currentTimeMillis()
                        if (cfg.isRunning) {
                            if (_compactingInFlight.value) {
                                compactSawRunning = true
                            }
                        } else {
                            if (_compactingInFlight.value && (compactSawRunning || nowMs >= compactGuardUntilMs)) {
                                clearCompaction()
                            }
                            // Self-heal: if the local transcript tail is still stuck on `compact_started`
                            // while the bridge reports idle outside our launch guard window, pull the tail
                            // once so the in-place `compact_completed`/`compact_failed` update overwrites it.
                            val staleTailSeq = pendingCompactTailSeq(_messages.value)
                            if (staleTailSeq != null &&
                                !_compactingInFlight.value &&
                                nowMs >= compactGuardUntilMs &&
                                staleTailSeq != lastStaleCompactRefreshSeq
                            ) {
                                lastStaleCompactRefreshSeq = staleTailSeq
                                val targetCid = _activeConvId.value.takeUnless { it.isBlank() || it.startsWith("_pending_") }
                                if (targetCid != null && bridgeId.isNotBlank()) {
                                    launch {
                                        runCatchingNonCancel {
                                            repo.fetchMessages(bridgeId, tool, targetCid, sid = sid, forceTailRefresh = true)
                                        }
                                    }
                                }
                            }
                        }
                        applyServerConfig(cfg)
                        pendingConfigRefreshSignal?.complete(Unit)
                        // An idle config clears the draft inside applyServerConfig: the bridge is
                        // authoritative, and a prompt that has not been confirmed yet is protected
                        // there by a bounded optimistic guard instead of an open-ended one.
                        if (cfg.isRunning || cfg.model.isNotBlank()) {
                            _pendingConvAwaiting.value = false
                        }
                        updateTurnClockAndContext()
                    }
                    se.runtime_request != null -> {
                        val req = se.runtime_request!!
                        ChatTrace.i("question.event", "sid=$activeSid resolved=${req.resolved} count=${req.questions.size} options=${req.questions.sumOf { it.options.size }}")
                        if (req.resolved) requests.resolve(req.request_id) else requests.receive(req.toUi())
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
                        // 仅允许通过会话校验的事件改变压缩状态。旧快照不能重启已结束的进度。
                        val compactEvent = msg.parts.firstNotNullOfOrNull { it.system_event?.kind }
                        when (compactEvent) {
                            "compact_started" -> {
                                val cached = _messages.value.lastOrNull { it.seq == msg.seq }
                                if (cached != null && cached.convId == msgConv && cached.messageId == msg.id &&
                                    cached.role == "ROLE_SYSTEM" && repo.decodeParts(cached.partsJson).any {
                                        it is UiPart.SystemEvent && (it.kind == "compact_completed" || it.kind == "compact_failed")
                                    }
                                ) return@collect
                                _compactingInFlight.value = true
                                compactSawRunning = true
                                compactGuardUntilMs = 0L
                                val draft = _streamingDraft.value
                                if (draft.active && draft.text.isBlank() && draft.thinking.isBlank()) {
                                    streaming.reset()
                                    _streamingDraft.value = StreamingMessageState()
                                }
                            }
                            "compact_completed", "compact_failed" -> {
                                // Bridge 先改写消息，再清草稿，最后发空闲配置。不要在这两帧之间补出“思考中”。
                                compactGuardUntilMs = 0L
                                compactSawRunning = _compactingInFlight.value && _sessionConfig.value?.isRunning == true
                                _compactingInFlight.value = compactSawRunning
                            }
                        }
                        if (replyStartedMs != null && msg.role.name == "ROLE_ASSISTANT") traceNextContent("assistant")
                        if (msgConv.isNotBlank() && targetCid.startsWith("_pending_")) {
                            ChatTrace.i(
                                "vm.event",
                                "message seq=${msg.seq} carries conv=$msgConv while pending; " +
                                    "updated event should rebind sid=$sid",
                            )
                        }
                        if (targetCid.startsWith("_pending_")) {
                            launch {
                                val convs = runCatching { repo.convIdsForSid(bridgeId, sid) }.getOrDefault(emptyList())
                                if (convs.size > 1) {
                                    ChatTrace.w(
                                        "vm.event",
                                        "message seq=${msg.seq} routed to pending conv while sid=$sid spans $convs",
                                    )
                                }
                            }
                        }
                        val urgent = when (msg.role.name) {
                            "ROLE_USER" -> firstOutput.user(msg.seq)
                            "ROLE_ASSISTANT" -> firstOutput.receive()?.also {
                                ChatTrace.i("output.first", "source=message waitMs=${it.waitMs}")
                            } != null
                            else -> false
                        }
                        writer.append(MessageTarget(bridgeId, activeSid, targetCid), msg, urgent)
                    }
                    se.reset == true && structuredHistory -> {
                        writer.flush()
                        // The bridge keeps counting event_seq across a reset but starts a
                        // fresh turn, so the draft revision baseline resets with it.
                        cursor.resetDraft()
                        firstOutput.reset()
                        incomingTiming = null
                        streaming.reset()
                        reanchorOptimisticAfterReset()
                        val realCid = this@SessionViewModel.convId
                        if (realCid.isNotBlank()) {
                            _syncingHistory.value = true
                            try {
                                runCatchingNonCancel {
                                    repo.fetchMessages(bridgeId, tool, realCid, sid = activeSid, replaceTail = true)
                                }.onSuccess {
                                    _toast.value = "历史已刷新"
                                }.onFailure {
                                    ChatTrace.w("vm.event", "reset fetch failed", it)
                                    _toast.value = "刷新失败，已保留本地消息"
                                    resyncAfterGap(replaceTail = true)
                                }
                            } finally {
                                _syncingHistory.value = false
                                maybeUpdateSummary()
                            }
                        }
                    }
                    se.closed != null -> {
                        if (se.closed?.reason != "restarting") closeChat(activeSid)
                    }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                // One bad frame must not silence the whole session: the collector used to die
                // here, so every later event was dropped until the user re-entered the screen.
                // The event_seq baseline already moved, so pull the transcript tail to recover
                // whatever this frame was carrying.
                ChatTrace.e("vm.event", "event handler crashed sid=$sid seq=${cursor.sequence}", t)
                resyncAfterGap()
            }
        }
    }

    fun decodeParts(partsJson: String): List<UiPart> = repo.decodeParts(partsJson)

    private fun guardHandedOff(): Boolean {
        if (previewingHistory) return true
        val ho = _nvimHandover.value
        if (!ho.active || !ho.switching) return false
        _toast.value = "正在同步本地 Neovim 会话，请稍候…"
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
            val pendingApproval = pendingRuntimeRequests.value.firstOrNull { it.kind == RuntimeRequestKindUi.APPROVAL }
            if (pendingApproval != null) {
                respondApproval(pendingApproval.requestId, "decline", normalized)
                return
            }
            val pendingUserInput = pendingRuntimeRequests.value.firstOrNull { it.kind == RuntimeRequestKindUi.USER_INPUT && it.blocking }
            if (pendingUserInput != null) {
                val answers = pendingUserInput.withComposerText(normalized)
                if (answers == null) _toast.value = "请在问题卡片中完成选择"
                else respondUserInput(pendingUserInput.requestId, answers)
                return
            }
        }
        val optId = enqueueOptimisticTurnIfSubmitted(normalized, submit)
        ChatTrace.i(
            "vm.send",
            "sendInput submit=$submit sid=$sid conv=${_activeConvId.value} " +
                "chars=${normalized.length} optId=$optId",
        )
        viewModelScope.launch {
            val targetSid = awaitResumeReady()
            if (targetSid == null) {
                rollbackOptimisticTurn(optId)
                return@launch
            }
            runCatchingNonCancel { repo.sendInput(bridgeId, targetSid, normalized, submit, optId) }
                .onFailure {
                    rollbackOptimisticTurn(optId)
                    checkMissingSession(targetSid, it)
                    _toast.value = formatUserFacingError(it, "发送失败")
                }
        }
    }

    fun addAttachments(files: List<PendingAttachment>) {
        _pendingAttachments.update { pending -> (pending + files).distinctBy { it.uri } }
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
        if (_loadingOlder.value) return
        val current = window?.takeIf { it.bridge == bridgeId && it.conversation == cid } ?: return
        val owner = if (previewingHistory) "" else sid
        val provider = tool
        _loadingOlder.value = true
        viewModelScope.launch {
            try {
                runCatchingNonCancel {
                    if (current.expandOlder() || current !== window || _historyExhausted.value) return@runCatchingNonCancel
                    val added = repo.fetchOlderMessages(current.bridge, provider, cid, sid = owner)
                    if (!added && current === window) _historyExhausted.value = true
                }.onFailure {
                    if (current === window) _toast.value = formatUserFacingError(it, "加载更早消息失败")
                }
            } finally {
                _loadingOlder.value = false
            }
        }
    }

    private val uploadSlots = kotlinx.coroutines.sync.Semaphore(3)
    private var sendingAttachments: kotlinx.coroutines.Job? = null
    private val _sendingFiles = MutableStateFlow(false)
    val sendingFiles = _sendingFiles.asStateFlow()
    private val _sentAttachmentText = MutableStateFlow<String?>(null)
    val sentAttachmentText = _sentAttachmentText.asStateFlow()
    fun consumeAttachmentReceipt() { _sentAttachmentText.value = null }

    fun sendWithAttachments(text: String) {
        val submit = true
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
        if (sendingAttachments?.isActive == true) return
        _sendingFiles.value = true
        val job = viewModelScope.launch {
            val resolvedSid = awaitResumeReady() ?: return@launch
            _toast.value = "正在加密上传 ${atts.size} 个附件…"
            val uploadedResults = coroutineScope {
                atts.map { att ->
                    async {
                        val cached = att.uploadedRelPath
                        if (!cached.isNullOrBlank()) {
                            return@async att to Result.success(cached)
                        }
                        fun updateProgress(value: Int?, failed: Boolean = false) {
                            _pendingAttachments.update { list ->
                                list.map { if (it.id == att.id) it.copy(uploadPercent = value, uploadFailed = failed) else it }
                            }
                        }
                        updateProgress(0)
                        val res = runCatchingNonCancel {
                            uploadSlots.withPermit {
                            repo.uploadMedia(
                                bridgeId = currentBridgeId,
                                sid = resolvedSid,
                                kind = att.kind.name.lowercase(),
                                mimeType = att.mimeType,
                                filename = att.name,
                                uriString = att.uri,
                                onProgress = { updateProgress(it) },
                            )
                            }
                        }
                        if (res.isFailure) updateProgress(null, failed = true)
                        res.getOrNull()?.let { relPath ->
                            _pendingAttachments.update { list ->
                                list.map { cur -> if (cur.id == att.id) cur.copy(uploadedRelPath = relPath, uploadPercent = null) else cur }
                            }
                        }
                        att to res
                    }
                }.awaitAll()
            }
            if (bridgeId != currentBridgeId || sid != resolvedSid ||
                atts.any { original -> _pendingAttachments.value.none { it.id == original.id } }) {
                _toast.value = "附件或会话已变化，未发送消息"
                return@launch
            }
            val firstFailure = uploadedResults.firstOrNull { it.second.isFailure }
            if (firstFailure != null) {
                val err = firstFailure.second.exceptionOrNull()
                _toast.value = "附件上传失败 (${firstFailure.first.name}): ${err?.message ?: "未知错误"}"
                return@launch
            }
            val uploadedPaths = uploadedResults.mapNotNull { it.second.getOrNull() }
            val refs = uploadedPaths.joinToString("\n") { "@$it" }
            // Keep attachment references outside a quote header even when there is no reply text.
            val payload = listOf(text.trim(), refs).filter { it.isNotBlank() }.joinToString("\n\n")
            if (payload.isNotBlank()) {
                val optId = enqueueOptimisticTurnIfSubmitted(payload, submit)
                runCatchingNonCancel { repo.sendInput(currentBridgeId, resolvedSid, payload, submit, optId) }
                    .onFailure { err ->
                        rollbackOptimisticTurn(optId)
                        _toast.value = "附件已上传，但发送指令失败（附件已保留，可重试）: ${formatUserFacingError(err, "发送失败")}"
                        return@launch
                    }
            }
            val uploadedIds = atts.mapTo(HashSet()) { it.id }
            _pendingAttachments.update { list -> list.filterNot { it.id in uploadedIds } }
            _sentAttachmentText.value = text
            _toast.value = "已发送 ${uploadedPaths.size} 个附件"
        }
        sendingAttachments = job
        job.invokeOnCompletion { if (sendingAttachments === job) _sendingFiles.value = false }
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
        val afterSeq = maxOf(lastPromptMaxSeq, _messages.value.lastOrNull()?.seq ?: 0L)
        lastPromptMaxSeq = afterSeq
        lastCommittedTurnAssistantText = null
        val optId = UUID.randomUUID().toString()
        val queued = isSerialFollowup(tool, _streamingDraft.value.active || _sessionConfig.value?.isRunning == true)
        if (!_streamingDraft.value.active && _sessionConfig.value?.isRunning != true) {
            firstOutput.start(optId, afterSeq)
            incomingTiming = null
        }
        optimistic.setOptimisticUserMessages(
            optimisticUserMessages.value + OptimisticUserMessage(
                id = optId,
                text = text.trim(),
                afterSeq = afterSeq,
                queued = queued,
            ),
        )
        ChatTrace.i(
            "vm.optimistic",
            "enqueue id=$optId chars=${text.length} afterSeq=$afterSeq pending=${optimisticUserMessages.value.size} " +
                "sid=$sid conv=${_activeConvId.value}",
        )
        // ACP 在上轮结束后才消费追加输入，保留当前轮的草稿和运行状态。
        if (queued) return optId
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
        firstOutput.reset(optId)
        val remaining = optimisticUserMessages.value.filterNot { it.id == optId }
        ChatTrace.w(
            "vm.optimistic",
            "rollback id=$optId pending=${optimisticUserMessages.value.size} -> ${remaining.size}",
        )
        optimistic.setOptimisticUserMessages(remaining)
        if (remaining.isEmpty() && _streamingDraft.value.text.isBlank()) {
            _streamingDraft.value = StreamingMessageState()
        }
    }

    private fun reanchorOptimisticAfterReset() {
        lastPromptMaxSeq = 0L
        val cur = optimisticUserMessages.value
        if (cur.isNotEmpty()) {
            optimistic.setOptimisticUserMessages(cur.map { it.copy(afterSeq = 0L) })
        }
    }

    private fun isCompactingTail(msgs: List<MessageEntity> = _messages.value): Boolean {
        return pendingCompactTailSeq(msgs) != null
    }

    private fun pendingCompactTailSeq(msgs: List<MessageEntity> = _messages.value): Long? =
        compactionTail(msgs, repo::decodeParts)?.takeIf { it.second == "compact_started" }?.first

    private fun isJustCompactedTail(): Boolean =
        compactionTail(_messages.value, repo::decodeParts)?.second == "compact_completed"

    fun openBtwSheet(quote: QuotedMessage? = null, autoSubmitQuestion: String? = null) = btw.openBtwSheet(quote, autoSubmitQuestion)
    fun dismissBtwSheet() = btw.dismissBtwSheet()
    fun clearBtwQuote() = btw.clearBtwQuote()
    fun clearBtwHistory() = btw.clearBtwHistory()
    fun cancelBtwQuery() = btw.cancelBtwQuery()
    fun sendBtwQuestion(rawQuestion: String) = btw.sendBtwQuestion(rawQuestion)
    fun retryBtwTurn(turnId: String) = btw.retryBtwTurn(turnId)

    private fun clearCompaction() {
        _compactingInFlight.value = false
        compactGuardUntilMs = 0L
        compactSawRunning = false
    }

    fun compactSession(instructions: String = "") {
        if (bridgeId.isBlank() || sid.isBlank()) return
        if (guardHandedOff()) return
        if (_compactingInFlight.value || (isCompactingTail() && _sessionConfig.value?.isRunning != false)) {
            _toast.value = "正在压缩上下文，请稍候"
            return
        }
        if (_sessionConfig.value?.isRunning == true) {
            _toast.value = "当前会话正在执行任务，请等待完成后再压缩"
            return
        }
        val trimmed = instructions.trim()
        if (trimmed.isEmpty() && isJustCompactedTail()) {
            _toast.value = "上下文已完成压缩，无需重复操作"
            return
        }
        val isRpc = _isRpcSession.value
        _compactingInFlight.value = true
        compactSawRunning = false
        compactGuardUntilMs = System.currentTimeMillis() + 5_000L
        compactRequestJob?.cancel()
        compactRequestJob = viewModelScope.launch {
            val targetSid = awaitResumeReady()
            if (targetSid == null) {
                clearCompaction()
                return@launch
            }
            val effectiveRpc = isRpc || repo.isRpcSession(bridgeId, targetSid)
            val result = runCatchingNonCancel { repo.compactSession(bridgeId, targetSid, trimmed) }
            // 进度事件可能先于受理回执到达，此时保留事件指示的实际状态。
            if (targetSid != sid || compactGuardUntilMs == 0L) return@launch
            val resp = result.getOrElse { err ->
                clearCompaction()
                _toast.value = err.message ?: "上下文压缩失败"
                return@launch
            }
            if (!resp.started) {
                clearCompaction()
                _toast.value = resp.status.ifBlank { "未能启动上下文压缩，请稍后重试" }
            } else if (!effectiveRpc) {
                if (resp.status.isNotBlank()) _toast.value = resp.status
                delay(3_000L)
                if (compactGuardUntilMs != 0L) clearCompaction()
            }
        }
    }

    private fun extractPlainText(partsJson: String): String =
        repo.decodeParts(partsJson)
            .filterIsInstance<UiPart.Text>()
            .joinToString("\n") { it.text }
            .trim()

    private val historySync = MessageSyncCoordinator(
        viewModelScope, repo, ::route, { routeSid }, { previewingHistory }, _syncingHistory,
        onReset = {
            _historyExhausted.value = false
            reanchorOptimisticAfterReset()
        },
        onReady = { maybeUpdateSummary() },
    )

    private fun resyncAfterGap(replaceTail: Boolean = false) = historySync.resyncAfterGap(replaceTail)

    private suspend fun reconcileStreamingWithMessages(msgs: List<MessageEntity>) {
        optimistic.reconcile(msgs)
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
            streaming.reset()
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
        if (changed && ChatTrace.verbose) {
            ChatTrace.d(
                "vm.draft",
                "apply active=$active textLen=${text.length} thinkLen=${thinking.length} status='$status' " +
                    "model='$model' (was active=${prev.active} textLen=${prev.text.length} status='${prev.status}')",
            )
        }
        if (!active) {
            // A committed text segment can end before the agent finishes the turn.
            val cleared = StreamingMessageState(model = model.ifBlank { prev.model })
            val config = _sessionConfig.value
            _streamingDraft.value = if (_isRpcSession.value && config?.isRunning == true &&
                pendingRuntimeRequests.value.isEmpty() && !_compactingInFlight.value && !isCompactingTail()
            ) reconcileDraftWithRunningConfig(cleared, config) else cleared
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
        _streamingDraft.value = StreamingMessageState(
            active = true,
            text = text,
            thinking = thinking,
            status = status,
            model = effectiveModel,
            timing = incomingTiming ?: prev.timing,
            ownerSeq = cursor.turn.toLongOrNull() ?: 0L,
        )
        incomingTiming = null
        updateTurnClockAndContext()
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
            autoSummaryJob?.cancel()
            val nowMs = System.currentTimeMillis()
            _turnStartedMs.value = _sessionConfig.value
                ?.turnStartedUnixMs
                ?.takeIf { it in 1L..nowMs }
                ?: nowMs
        } else if (!nowRunning && wasRunning) {
            _turnStartedMs.value = null
            refreshWorkspaceContext(includeDiff = false)
            maybeUpdateSummary()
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
                val startedSelection = selectionGeneration
                runCatchingNonCancel { repo.getSessionConfig(currentBridgeId, currentSid) }
                    .onFailure { if (bridgeId == currentBridgeId) checkMissingSession(currentSid, it) }
                    .onSuccess { cfg ->
                        if (cfg != null && startedSelection == selectionGeneration &&
                            bridgeId == currentBridgeId && sid == currentSid
                        ) {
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
        val key = currentSid to includeDiff
        val previous = workspaceRequest
        if (workspaceJob?.isActive == true && previous?.first == currentSid && (previous.second || !includeDiff)) return
        workspaceJob?.cancel()
        workspaceRequest = key
        workspaceJob = viewModelScope.launch {
            _workspaceContextLoading.value = true
            try {
                val wc = runCatchingNonCancel {
                    repo.getWorkspaceContext(currentBridgeId, currentSid, fallbackCwd, includeDiff)
                }.onFailure {
                    ChatTrace.w("vm.workspace", "workspace unavailable sid=$currentSid type=${it.javaClass.simpleName}")
                }.getOrNull()
                if (bridgeId != currentBridgeId || workspaceRequest !== key) return@launch
                val latest = sessionCwd
                if (wc == null) {
                    if (latest.isNotBlank() && latest != fallbackCwd) {
                        workspaceRequest = null
                        refreshWorkspaceContext(includeDiff)
                    }
                    return@launch
                }
                val ui = wc.toUi()
                val old = _workspaceContext.value
                _workspaceContext.value = if (!includeDiff && old?.cwd == ui.cwd && old.gitBranch == ui.gitBranch &&
                    ui.gitDiff.isBlank() && ui.changedFiles.isNotEmpty()) ui.copy(gitDiff = old.gitDiff) else ui
                if (ui.cwd.isNotBlank()) sessionCwd = ui.cwd
            } finally {
                if (workspaceRequest === key) _workspaceContextLoading.value = false
            }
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
                (runCatchingNonCancel { repo.refreshSessions(currentBridgeId) }.getOrNull().orEmpty().map { it.id } + currentSid).toSet()
            } else {
                setOf(currentSid)
            }
            runCatchingNonCancel {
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
                    if (wasRpc && stopRemoteRpc && sid == currentSid && bridgeId == currentBridgeId) {
                        recoverForeground()
                        refreshSessionConfig(userInitiated = false)
                    }
                    _lastResumeCommand.value = resp.resume_command.takeIf { it.isNotBlank() }
                    _toast.value = resp.message.ifBlank { "未检测到运行中的 Neovim" }
                    return@onSuccess
                }
                _lastResumeCommand.value = null
                if (!wasRpc || !stopRemoteRpc) {
                    _toast.value = resp.message.ifBlank { "已在本地 Neovim 打开，可双端同时控制" }
                    return@onSuccess
                }
                // Old headless RPC session was stopped by bridge; switch seamlessly to the
                // shared mux session when available, or allow immediate send-to-resume otherwise.
                activeJob?.cancel()
                _streamingDraft.value = StreamingMessageState()
                _interactiveDialog.value = null
                requests.reset()
                _turnStartedMs.value = null
                _nvimHandover.value = NvimHandoverState(
                    active = true,
                    switching = onOpenSession != null,
                    message = "已在本地 Neovim 打开，正在同步双端控制…",
                    canTakeOverBack = currentConvId.isNotBlank(),
                )
                if (onOpenSession != null) {
                    var matched: Session? = null
                    for (attempt in 0 until 8) {
                        delay(if (attempt == 0) 350L else 450L)
                        val latest = runCatchingNonCancel { repo.refreshSessions(currentBridgeId) }.getOrNull().orEmpty()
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
                        _toast.value = "已在本地 Neovim 打开，现可手机与电脑同时控制"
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
                    message = "已在本地 Neovim 打开（直接发消息即可从手机继续控制；开启 cli.mux 可双端实时同步）",
                    canTakeOverBack = currentConvId.isNotBlank(),
                )
                _toast.value = resp.message.ifBlank { "已在本地 Neovim 打开" }
            }.onFailure { err ->
                _toast.value = "在 Neovim 打开失败: ${formatUserFacingError(err, "调用失败")}"
            }
        }
    }

    fun clearResumeCommand() {
        _lastResumeCommand.value = null
    }

    fun takeOverAsRpc(onReady: (sid: String, tool: String, title: String, convId: String, structured: Boolean) -> Unit) {
        if (_switchingMode.value != null) {
            return
        }
        if (_isRpcSession.value && !_nvimHandover.value.active) {
            if (_viewMode.value == SessionViewMode.TERMINAL) {
                setViewMode(SessionViewMode.CHAT)
            }
            return
        }
        // Pi 由 Bridge 核对真实进程和忙闲。PTY 重绘不代表正在运行。
        val fromPiTerminal = tool == "pi" && !_nvimHandover.value.active
        if (!fromPiTerminal && isTurnInFlight()) {
            _toast.value = "会话正在运行，等本轮结束后再切换流式"
            return
        }
        val currentBridgeId = bridgeId
        val sourceSid = sid
        val currentConvId = if (fromPiTerminal) "" else convId
        val cwd = sessionCwd.ifBlank { _workspaceContext.value?.cwd.orEmpty() }
        if (currentBridgeId.isBlank() || sourceSid.isBlank() || (!fromPiTerminal && currentConvId.isBlank()) || cwd.isBlank()) {
            _toast.value = "正在获取会话信息，请稍后重试"
            return
        }
        viewModelScope.launch {
            _switchingMode.value = "rpc"
            runCatchingNonCancel {
                repo.startSession(
                    bridgeId = currentBridgeId,
                    tool = tool,
                    cwd = cwd,
                    resumeConvId = currentConvId,
                    attachExisting = false,
                    sourceTerminalId = if (fromPiTerminal) sourceSid else "",
                    preferMux = false,
                )
            }
                .onSuccess { sess ->
                    _switchingMode.value = null
                    if (sess != null) {
                        repo.markRpcSession(currentBridgeId, sess.id)
                        _nvimHandover.value = NvimHandoverState()
                        _toast.value = "已切换为流式"
                        onReady(
                            sess.id,
                            sess.tool,
                            sess.title.ifBlank { "${sess.tool} · rpc" },
                            sess.conversation?.id ?: currentConvId,
                            true,
                        )
                    } else {
                        _toast.value = "切换流式失败：未返回新会话"
                    }
                }
                .onFailure { err ->
                    _switchingMode.value = null
                    _toast.value = formatUserFacingError(err, "切换流式失败")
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

    fun updateModel(modelId: String) = changeSelection(model = modelId)

    fun updateThinkingLevel(level: String) = changeSelection(level = level)

    // 模型和思考档位共享同一份原生配置。仅接受当前会话的确认，不用旧快照回滚用量或运行状态。
    private fun changeSelection(model: String = "", level: String = "") {
        val bid = bridgeId
        if (bid.isBlank() || sid.isBlank() || (model.isBlank() && level.isBlank()) || guardHandedOff()) return
        if (selectionJob?.isActive == true) {
            _toast.value = "正在切换，请稍后再试"
            return
        }
        val gen = ++selectionGeneration
        selectionJob = viewModelScope.launch {
            val target = awaitResumeReady() ?: return@launch
            fun stillCurrent() = selectionGeneration == gen && bridgeId == bid && sid == target && !_sessionClosed.value
            if (!stillCurrent()) return@launch
            val prior = _sessionConfig.value
            val response = runCatchingNonCancel {
                repo.setSessionConfig(bid, target, model = model, thinkingLevel = level)?.toUi()
            }
            if (!stillCurrent()) return@launch
            val confirmed = response.getOrNull()
            if (confirmed == null || !confirmed.confirmsSelection(target, model, level)) {
                val fallback = if (model.isNotBlank()) "未确认模型切换" else "未确认思考强度切换"
                _toast.value = response.exceptionOrNull()?.let { formatUserFacingError(it, fallback) } ?: fallback
                refreshSessionConfig(userInitiated = false)
                return@launch
            }
            val latest = _sessionConfig.value
            if (latest === prior || latest == null) {
                applyServerConfig(confirmed)
            } else if (!latest.confirmsSelection(target, model, level)) {
                // 并发推送可能已经包含更新的用量或运行态，重新读取，不回放旧响应。
                refreshSessionConfig(userInitiated = false)
            }
            if (model.isNotBlank()) {
                selectionBackfill?.cancel()
                if (shouldBackfillUsage(_sessionConfig.value)) {
                    selectionBackfill = viewModelScope.launch { backfillSessionUsage() }
                }
            }
        }
    }

    private var accessJob: Job? = null
    private val _changingAccess = MutableStateFlow(false)
    val changingAccess = _changingAccess.asStateFlow()

    fun updateRuntimeMode(mode: RuntimeModeUi) {
        val bid = bridgeId
        val target = sid
        val current = _sessionConfig.value ?: return
        if (bid.isBlank() || target.isBlank() || current.sessionId != target ||
            !_isRpcSession.value || _sessionClosed.value || guardHandedOff() ||
            _switchingMode.value != null || _changingAccess.value ||
            !repo.supportsNativeAccess(bid) || mode == current.runtimeMode || mode !in current.accessModes(tool)
        ) return
        if (current.isRunning || _streamingDraft.value.active || isCompacting.value ||
            pendingRuntimeRequests.value.isNotEmpty() || optimisticUserMessages.value.isNotEmpty()
        ) {
            _toast.value = "请等当前操作完成后再切换权限"
            return
        }
        _changingAccess.value = true
        accessJob = viewModelScope.launch {
            fun stillCurrent() = bridgeId == bid && sid == target && !_sessionClosed.value
            try {
                val result = runCatchingNonCancel {
                    repo.setSessionConfig(bid, target, runtimeMode = mode.toProto())
                        ?.takeIf { it.session_id == target }?.toUi()
                }
                if (!stillCurrent()) return@launch
                val confirmed = result.getOrNull()
                if (confirmed != null) applyServerConfig(confirmed)
                if (confirmed?.runtimeMode != mode) {
                    _toast.value = result.exceptionOrNull()?.let { formatUserFacingError(it, "权限切换失败") }
                        ?: "Agent 未确认所选权限"
                    val fresh = runCatchingNonCancel { repo.getSessionConfig(bid, target) }.getOrNull()
                    if (stillCurrent() && fresh?.session_id == target) applyServerConfig(fresh.toUi())
                }
            } finally {
                if (bridgeId == bid && sid == target) _changingAccess.value = false
            }
        }
    }

    private val _maintenance = MutableStateFlow(AgentMaintenanceUi())
    val maintenance = _maintenance.asStateFlow()
    private var maintenanceJob: Job? = null

    fun checkAgentVersion() {
        val session = sid
        val bid = bridgeId
        val cid = _activeConvId.value
        if (maintenanceJob?.isActive == true || !_isRpcSession.value || cid.isBlank() || cid.startsWith("_pending_")) return
        maintenanceJob = viewModelScope.launch {
            _maintenance.value = _maintenance.value.copy(checking = true, error = "")
            val result = runCatchingNonCancel {
                repo.maintainAgent(bid, session, cid, AgentAction.AGENT_ACTION_CHECK)
            }
            if (sid != session || bridgeId != bid || _activeConvId.value != cid) return@launch
            _maintenance.value = result.fold(
                onSuccess = { AgentMaintenanceUi(it.installed_version, it.latest_version, it.update_available) },
                onFailure = { AgentMaintenanceUi(error = formatUserFacingError(it, "版本检查失败")) },
            )
        }
    }

    fun restartAgent(target: String) {
        if (_switchingMode.value != null || _changingAccess.value || !_isRpcSession.value) return
        val session = sid
        val bid = bridgeId
        val cid = _activeConvId.value
        if (cid.isBlank() || cid.startsWith("_pending_")) {
            _toast.value = "会话尚未建立"
            return
        }
        if (_streamingDraft.value.active || _sessionConfig.value?.isRunning == true ||
            pendingRuntimeRequests.value.isNotEmpty() || optimisticUserMessages.value.isNotEmpty()
        ) {
            _toast.value = "请先完成当前任务或回答待处理的问题"
            return
        }
        maintenanceJob?.cancel()
        maintenanceJob = viewModelScope.launch {
            fun current() = session == sid && bid == bridgeId && cid == _activeConvId.value
            _switchingMode.value = "restart"
            try {
                if (target.isNotBlank()) {
                    _maintenance.value = _maintenance.value.copy(phase = "正在更新 Agent…", checking = false)
                    val installed = repo.maintainAgent(bid, session, cid, AgentAction.AGENT_ACTION_INSTALL, target)
                    if (!current()) return@launch
                    check(installed.installed_version == target) { "安装后版本不符" }
                    _maintenance.value = AgentMaintenanceUi(target, target)
                }
                _maintenance.value = _maintenance.value.copy(phase = "正在重启会话…", checking = false)
                val reply = repo.maintainAgent(bid, session, cid, AgentAction.AGENT_ACTION_RESTART)
                if (!current()) return@launch
                check(reply.session != null) { "会话未恢复" }
                resetEvents()
                coordinator.clearContentDemand(bid, session)
                coordinator.setContentDemand(bid, session, desiredStreams(structured, _livePtyStreamEnabled.value), cid)
                resyncAfterGap(replaceTail = true)
                refreshSessionConfig(false)
                _toast.value = if (target.isEmpty()) "会话已重启" else "已更新至 $target，会话已重启"
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Throwable) {
                if (current()) _toast.value = formatUserFacingError(err, "维护未完成")
            } finally {
                if (current()) {
                    _switchingMode.value = null
                    _maintenance.value = _maintenance.value.copy(phase = "", checking = false)
                }
            }
        }
    }

    fun refreshAgentDefault(force: Boolean = false) = agentDefaults.refreshAgentDefault(force)
    fun saveAgentDefault() = agentDefaults.saveAgentDefault()
    fun clearAgentDefault() = agentDefaults.clearAgentDefault()

    fun respondApproval(requestId: String, decision: String, feedback: String = "") {
        val target = pendingRuntimeRequests.value.firstOrNull { it.requestId == requestId } ?: return
        if (target.kind != RuntimeRequestKindUi.APPROVAL || target.approvalOptions.none { it.id == decision }) return
        val status = when (decision) {
            "acceptForSession" -> "本会话已允许，继续执行…"
            "accept" -> "已允许，继续执行…"
            "decline" -> "已拒绝，等待回应…"
            else -> "已提交审批…"
        }
        submitReply(target, status, continuing = decision != "decline") { bridge, session ->
            repo.respondRuntimeRequest(bridge, session, requestId, decision = decision, feedback = feedback)
        }
    }

    fun respondUserInput(requestId: String, answers: List<RuntimeAnswerInput>, cancelled: Boolean = false) {
        val target = pendingRuntimeRequests.value.firstOrNull { it.requestId == requestId } ?: return
        if (target.kind != RuntimeRequestKindUi.USER_INPUT) return
        if (!cancelled && !target.validAnswers(answers)) {
            _toast.value = "请逐题回答，并检查选项是否有效"
            return
        }
        answers.forEach { answer ->
            target.custom[answer.questionId] = answer.customText
            target.selections[answer.questionId] = answer.selectedValues.toSet()
        }
        val status = if (cancelled) "已取消输入…" else "已提交回答，继续执行…"
        submitReply(target, status, continuing = !cancelled) { bridge, session ->
            repo.respondRuntimeRequest(
                bridge, session, requestId,
                answers = answers.map {
                    RuntimeAnswer(
                        question_id = it.questionId,
                        selected_values = it.selectedValues,
                        custom_text = it.customText,
                    )
                },
                cancelled = cancelled,
            )
        }
    }

    private fun submitReply(
        target: RuntimeRequestUi,
        status: String,
        continuing: Boolean,
        send: suspend (String, String) -> Unit,
    ) {
        val bridge = bridgeId
        if (bridge.isBlank() || sid.isBlank() || target.requestId.isBlank() || guardHandedOff()) return
        val question = target.kind == RuntimeRequestKindUi.USER_INPUT
        val submission = requests.begin(target, hideQuestion = question && continuing) ?: return
        val started = android.os.SystemClock.elapsedRealtime()
        if (question && target.blocking) replyStartedMs = started.takeIf { continuing }
        ChatTrace.i("question.reply", "sid=$sid kind=${target.kind} continuing=$continuing")
        val previous = _streamingDraft.value
        val hint = previous.copy(active = previous.active || continuing, status = status)
        if (target.blocking) {
            streaming.reset()
            if (hint.active) _streamingDraft.value = hint
        }
        if (continuing && target.blocking) {
            _lastEventMs.value = System.currentTimeMillis()
            updateTurnClockAndContext()
        }
        viewModelScope.launch {
            val session = awaitResumeReady()
            if (!requests.isCurrent(submission)) return@launch
            val sent = android.os.SystemClock.elapsedRealtime()
            val result = session?.takeUnless { requests.isExpired(target) }?.let {
                runCatchingNonCancel { send(bridge, it) }
            }
            if (result?.isSuccess == true) {
                requests.finish(submission, success = true)
                val elapsed = android.os.SystemClock.elapsedRealtime() - sent
                ChatTrace.i("question.ack", "sid=$session waitMs=${sent - started} roundTripMs=$elapsed")
            } else if (requests.isCurrent(submission)) {
                val error = result?.exceptionOrNull()
                val stale = error?.message in setOf("request not pending", "runtime session not found") ||
                    requests.isExpired(target)
                if (stale) requests.resolve(target.requestId, rejected = true)
                else requests.finish(submission, success = false)
                if (question && replyStartedMs == started) replyStartedMs = null
                if (_streamingDraft.value === hint) {
                    _streamingDraft.value = previous
                    updateTurnClockAndContext()
                }
                _toast.value = when {
                    stale -> if (question) "问题已结束，无法再提交" else "审批已结束"
                    error?.message == "invalid response" -> if (question) "回答不符合要求，请检查每道题的选项" else "审批选项无效"
                    error?.message == "response unsupported by driver" -> "当前 Agent 不支持这种回复"
                    else -> formatUserFacingError(error, if (question) "提交回答失败" else "提交审批失败")
                }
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

    /** Keep the current account warm without polling every installed CLI from a chat. */
    suspend fun refreshCurrentQuota() {
        val bid = bridgeId
        val current = sid
        val agent = tool
        if (bid.isBlank() || current.isBlank() || !_isRpcSession.value || _sessionConfigRefreshing.value) return
        runCatchingNonCancel { repo.getSessionConfig(bid, current) }
            .onSuccess { cfg ->
                if (!agent.usesModelQuota()) cfg?.quota?.let { repo.mergeToolQuotas(bid, mapOf(agent to it)) }
            }
            .onFailure { ChatTrace.w("vm.quota", "quota unavailable type=${it.javaClass.simpleName}") }
    }

    private fun checkHistory(cid: String, showProgress: Boolean = true) = historySync.checkHistory(cid, showProgress)

    fun recoverForeground() {
        if (!structured || bridgeId.isBlank() || activeJob?.isActive != true) return
        if (!previewingHistory) coordinator.reconcileNow()
        if (!_syncingHistory.value && !historySync.busy) {
            checkHistory(_activeConvId.value)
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

    fun cancelMediaFetch(mediaId: String) = mediaController.cancelMediaFetch(mediaId)
    fun fetchMediaIfNeeded(media: UiPart.Media) = mediaController.fetchMediaIfNeeded(media)
    fun fetchMediaAndOpen(media: UiPart.Media, onReady: (File) -> Unit) = mediaController.fetchMediaAndOpen(media, onReady)
    fun dismissMediaDownloadError(mediaId: String) = mediaController.dismissMediaDownloadError(mediaId)
    fun retryMediaDownload(mediaId: String) = mediaController.retryMediaDownload(mediaId)
    fun clearSnackbarAction() = mediaController.clearSnackbarAction()
    fun performSnackbarAction() = mediaController.performSnackbarAction()
    fun onMediaSavedToPublic(message: String, contentUri: String, mimeType: String) = mediaController.onMediaSavedToPublic(message, contentUri, mimeType)
    fun openDownloadedFile(localPath: String) = mediaController.openDownloadedFile(localPath)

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

    internal fun takeHandoverReceipt(bridge: String, targetSid: String) =
        repo.handoverInbox.take(bridge, targetSid)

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

    internal fun fileBrowseCwd(): String =
        sessionCwd.ifBlank { _workspaceContext.value?.cwd.orEmpty() }

    fun openFileBrowser() = browser.openFileBrowser()
    fun reloadFileBrowser() = browser.reloadFileBrowser()
    fun toggleDir(relPath: String) = browser.toggleDir(relPath)
    fun retryDir(relPath: String) = browser.retryDir(relPath)
    fun collapseLastExpanded(): Boolean = browser.collapseLastExpanded()
    fun openFile(relPath: String, openedFromLink: Boolean = false) = browser.openFile(relPath, openedFromLink)
    fun loadMoreFile() = browser.loadMoreFile()
    fun closeFileViewer() = browser.closeFileViewer()

    internal fun workspaceDownload(relPath: String): dev.ddgrcf.sidekick.ui.DownloadRequest? {
        val name = relPath.substringAfterLast('/')
        if (name.isBlank() || name == "." || name == "..") return null
        return dev.ddgrcf.sidekick.ui.DownloadRequest(
            bridgeId, routeSid, name, path = relPath, cwd = fileBrowseCwd(), remoteSid = sid,
        )
    }

    fun downloadWorkspaceFile(relPath: String) {
        workspaceDownload(relPath)?.let(downloads::start)
    }

    fun cancelFileDownload(relPath: String) {
        downloads.rows.value.firstOrNull {
            it.request.bridge == bridgeId && it.request.session == routeSid &&
                it.request.cwd == fileBrowseCwd() && it.request.path == relPath
        }?.let(downloads::remove)
    }

    fun dismissFileDownloadError(relPath: String) = cancelFileDownload(relPath)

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

    private var commandsAt = 0L
    fun requestCommands() {
        if (android.os.SystemClock.elapsedRealtime() - commandsAt < 3_000L) return
        viewModelScope.launch { refreshCommands() }
    }

    private suspend fun refreshCommands() {
        if (bridgeId.isBlank() || sid.isBlank()) return
        val target = sid
        val bridge = bridgeId
        commandsAt = android.os.SystemClock.elapsedRealtime()
        val remote = runCatchingNonCancel { repo.listCommands(bridge, target, tool) }.getOrNull().orEmpty()
        if (sid != target || bridgeId != bridge) return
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
        if (_isRpcSession.value) {
            _slashCommands.value = mapped
            return
        }
        val merged = LinkedHashMap<String, SlashCommandSuggestion>()
        for (c in coreBuiltinSlashCommands(tool)) merged[c.name.lowercase()] = c
        for (c in mapped) merged.putIfAbsent(c.name.lowercase(), c)
        _slashCommands.value = merged.values.toList()
    }

    internal suspend fun desktopPreview(bridgeId: String, request: dev.ddgrcf.sidekick.proto.v1.DesktopPreviewRequest) =
        repo.desktopPreview(bridgeId, request)

    fun openCurrentSummary(mode: AiRefreshMode = AiRefreshMode.OPEN) {
        val bid = bridgeId
        val s = sid
        val cid = convId
        if (bid.isBlank() || s.isBlank()) return
        // 同一会话的面板还在观察缓存时，复用现有订阅。
        val cur = _summarySheet.value
        if (mode == AiRefreshMode.OPEN && summaryJob?.isActive == true &&
            cur.bridgeId == bid && cur.sid == s && cur.convId == cid
        ) {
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
            fallbackTitle = s,
            cwd = sessionCwd,
        )
        summaryJob = viewModelScope.launch {
            try {
                localAi.observeSummarySheet(
                    bridgeId = bid,
                    sid = s,
                    tool = tool,
                    convId = cid,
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
        // 页面只负责观察，关闭后应用内的生成任务仍继续写入缓存。
        summaryJob?.cancel()
        _summarySheet.update { it.copy(visible = false) }
    }

    fun regenerateSmartTitle() {
        val bid = bridgeId
        val s = sid
        val cid = convId
        if (bid.isBlank() || s.isBlank() || manualSummaryJob?.isActive == true) return
        autoSummaryJob?.cancel()
        _toast.value = "正在更新标题和概要…"
        manualSummaryJob = viewModelScope.launch {
            val result = runCatchingNonCancel {
                localAi.streamConversationSummary(bid, s, tool, cid, AiRefreshMode.FULL).last()
            }
            if (bridgeId == bid && sid == s && convId == cid) {
                _toast.value = result.fold(
                    onSuccess = { it.error ?: if (it.smartTitle.isBlank()) "概要已更新，未提取到明确标题" else "标题和概要已更新" },
                    onFailure = { formatUserFacingError(it, "更新标题和概要失败") },
                )
            }
        }
    }

    private fun maybeUpdateSummary(msgs: List<MessageEntity> = _messages.value) {
        autoSummaryJob?.cancel()
        if (previewingHistory || !structured || msgs.size < 2 || bridgeId.isBlank() || sid.isBlank()) return
        if (_syncingHistory.value || _streamingDraft.value.active || _sessionConfig.value?.isRunning == true) return
        val bid = bridgeId
        val s = sid
        val cid = convId
        autoSummaryJob = viewModelScope.launch {
            delay(1500L)
            if (bridgeId != bid || sid != s || convId != cid || previewingHistory ||
                _syncingHistory.value || _streamingDraft.value.active || _sessionConfig.value?.isRunning == true
            ) return@launch
            runCatchingNonCancel { localAi.updateSummaryIfNeeded(bid, s, tool, cid) }
                .onFailure { android.util.Log.w("SidekickLlm", "自动更新概要失败", it) }
        }
    }

    fun detach(expectedBridgeId: String = bridgeId, expectedSid: String = sid) {
        if (expectedBridgeId.isBlank() || expectedSid.isBlank()) return
        if (bridgeId != expectedBridgeId || (sid != expectedSid && routeSid != expectedSid)) return
        historySync.cancel()
        requests.reset()
        writer.drain()
        autoSummaryJob?.cancel()
        manualSummaryJob?.cancel()
        summaryJob?.cancel()
        nvimHandoverJob?.cancel()
        eventsJob?.cancel()
        window = null
        messagesJob?.cancel()
        resumeJob?.cancel()
        streaming.reset()
        activeJob?.cancel()
        // Baselines belong to one subscription generation; a reused ViewModel (handover, route
        // replacement) must not judge the next generation's events against them.
        resetEvents()
        compactRequestJob?.cancel()
        clearCompaction()
        val curSid = sid
        if (!previewingHistory && curSid.isNotBlank()) {
            dev.ddgrcf.sidekick.nav.ActiveSessionTracker.leave(expectedBridgeId, curSid)
            if (!_nvimHandover.value.active) {
                coordinator.clearContentDemand(expectedBridgeId, curSid)
            }
        }
    }

    override fun onCleared() {
        historySync.cancel()
        requests.reset()
        writer.drain()
        summaryJob?.cancel()
        btw.reset()
        configRefreshJob?.cancel()
        pendingConfigRefreshSignal?.cancel()
        interruptResetJob?.cancel()
        nvimHandoverJob?.cancel()
        mediaController.reset()
        val bid = bridgeId
        val s = sid
        if (!previewingHistory && bid.isNotBlank() && s.isNotBlank()) {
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
