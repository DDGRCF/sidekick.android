package dev.ddgrcf.sidekick.vm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withPermit
import dev.ddgrcf.sidekick.proto.v1.AgentAction

import android.content.Context
import dev.ddgrcf.sidekick.core.protocol.RpcRemoteException
import dev.ddgrcf.sidekick.proto.v1.ErrorCode
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.sidekick.core.ansi.AnsiLine
import dev.ddgrcf.sidekick.core.ansi.AnsiParser
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.AiRefreshMode
import dev.ddgrcf.sidekick.data.LocalAiCoordinator
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.ChatTurn
import dev.ddgrcf.sidekick.ui.SessionAttachmentEntry
import dev.ddgrcf.sidekick.ui.ToolVisuals
import dev.ddgrcf.sidekick.ui.collectSessionAttachments
import dev.ddgrcf.sidekick.ui.groupMessagesIntoChatTurns
import dev.ddgrcf.sidekick.ui.hasNonQuestionToolCall
import dev.ddgrcf.sidekick.util.ChatTrace
import dev.ddgrcf.sidekick.proto.v1.Backend
import dev.ddgrcf.sidekick.proto.v1.Key
import dev.ddgrcf.sidekick.proto.v1.PresenceSource
import dev.ddgrcf.sidekick.proto.v1.ReadFileResponse
import dev.ddgrcf.sidekick.proto.v1.RuntimeAnswer
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SlashCommandSource
import dev.ddgrcf.sidekick.proto.v1.Stream
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import javax.inject.Inject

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

    private val _messages = MutableStateFlow<List<MessageEntity>>(emptyList())
    val messages: StateFlow<List<MessageEntity>> = _messages.asStateFlow()

    // StateFlow already conflates snapshots. Finish the current render even
    // when tool updates arrive faster than a long transcript can be grouped.
    val turns: StateFlow<List<ChatTurn>> = _messages
        .map { msgs ->
            if (msgs.isEmpty()) emptyList()
            else withContext(Dispatchers.Default) {
                groupMessagesIntoChatTurns(msgs, repo::decodeParts)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000L, 30_000L), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val sessionAttachments: StateFlow<List<SessionAttachmentEntry>> = turns
        .mapLatest { list ->
            if (list.isEmpty()) emptyList()
            else withContext(Dispatchers.Default) {
                collectSessionAttachments(list, ToolVisuals.label(tool))
            }
        }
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

    private val _agentDefault = MutableStateFlow<AgentDefaultUi?>(null)
    val agentDefault: StateFlow<AgentDefaultUi?> = _agentDefault.asStateFlow()
    private val _agentDefaultBusy = MutableStateFlow(false)
    val agentDefaultBusy: StateFlow<Boolean> = _agentDefaultBusy.asStateFlow()
    private var agentDefaultJob: Job? = null
    private var agentDefaultGen = 0L
    private var agentDefaultKey = ""
    private var agentDefaultLoaded = false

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

    private val OPTIMISTIC_MAX_AGE_MS = 10 * 60_000L

    private val _optimisticUserMessages = MutableStateFlow<List<OptimisticUserMessage>>(emptyList())
    val optimisticUserMessages: StateFlow<List<OptimisticUserMessage>> = _optimisticUserMessages.asStateFlow()

    private fun setOptimisticUserMessages(list: List<OptimisticUserMessage>) {
        _optimisticUserMessages.value = list
        OptimisticPromptCache.put(bridgeId, convId, sid, list)
    }

    private fun restoreOptimisticUserMessages(targetConvId: String = convId) {
        val cached = OptimisticPromptCache.get(bridgeId, targetConvId, sid)
        val current = _optimisticUserMessages.value
        if (current.isEmpty()) {
            _optimisticUserMessages.value = cached
            return
        }
        if (cached.isEmpty()) return
        val merged = LinkedHashMap<String, OptimisticUserMessage>(cached.size + current.size)
        for (item in cached) merged[item.id] = item
        for (item in current) merged[item.id] = item
        _optimisticUserMessages.value = merged.values.sortedBy { it.createdMs }
    }

    private fun clearOptimisticUserMessages() {
        _optimisticUserMessages.value = emptyList()
        OptimisticPromptCache.clear(bridgeId, convId, sid)
    }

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
    private val _mediaDownloadError = MutableStateFlow<Map<String, String>>(emptyMap())
    val mediaDownloadError: StateFlow<Map<String, String>> = _mediaDownloadError.asStateFlow()
    private val _mediaDownloadNames = MutableStateFlow<Map<String, String>>(emptyMap())
    val mediaDownloadNames: StateFlow<Map<String, String>> = _mediaDownloadNames.asStateFlow()
    private val _mediaDownloadSpeed = MutableStateFlow<Map<String, Long>>(emptyMap())
    val mediaDownloadSpeed: StateFlow<Map<String, Long>> = _mediaDownloadSpeed.asStateFlow()
    private val mediaSpeedSamples = mutableMapOf<String, ArrayDeque<Pair<Long, Long>>>()
    private val mediaNotifyPercents = mutableMapOf<String, Int>()
    private val mediaNotifyBytes = mutableMapOf<String, Long>()
    private val lastMediaById = mutableMapOf<String, UiPart.Media>()
    private val _snackbarAction = MutableStateFlow<SnackbarActionUi?>(null)
    val snackbarAction: StateFlow<SnackbarActionUi?> = _snackbarAction.asStateFlow()

    private val mediaFetchJobs = mutableMapOf<String, Job>()
    private val mediaOpenWhenReady = mutableMapOf<String, (File) -> Unit>()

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
    private val _compactingInFlight = MutableStateFlow(false)
    val isCompacting: StateFlow<Boolean> = combine(_compactingInFlight, _messages, _sessionConfig) { inFlight, msgs, cfg ->
        inFlight || (isCompactingTail(msgs) && cfg?.isRunning != false)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private var compactGuardUntilMs: Long = 0L
    private var compactSawRunning: Boolean = false
    private var compactCooldownJob: Job? = null
    private var lastStaleCompactRefreshSeq: Long = 0L
    private var lastPresenceSentMs = 0L
    private var thinkingGuardGen = 0L
    private var pendingThinkingLevel: String? = null
    private var pendingThinkingUntilMs = 0L
    private val incomingMu = Any()
    private val incomingBuffer = ArrayList<dev.ddgrcf.sidekick.proto.v1.Message>()
    private var incomingBufferCid: String = ""
    private val incomingWriter = kotlinx.coroutines.sync.Mutex()
    private var historyCheck: Job? = null
    private var gapJob: Job? = null
    private var gapPending = false
    private var incomingFlushJob: Job? = null
    private val detachedFlushScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    // One sample for the next observed content, not a per-token log or a delivery receipt.
    private var replyStartedMs: Long? = null

    private fun traceNextContent(source: String) {
        val start = replyStartedMs ?: return
        replyStartedMs = null
        val elapsed = android.os.SystemClock.elapsedRealtime() - start
        ChatTrace.i("question.next", "sid=$sid source=$source elapsedMs=$elapsed")
    }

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
        _compactingInFlight.value = false
        compactGuardUntilMs = 0L
        compactSawRunning = false
        compactCooldownJob?.cancel()
        compactCooldownJob = null
        clearOptimisticUserMessages()
        _streamingDraft.value = StreamingMessageState()
        _interactiveDialog.value = null
        _pendingRuntimeRequests.value = emptyList()
        clearAllAnsweredRuntimeRequests()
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

    fun resumeConversation(onReady: (String, String) -> Unit) {
        if ((!previewingHistory && !_sessionClosed.value) || _switchingMode.value != null) return
        val target = sid
        val cid = _activeConvId.value
        val cwd = sessionCwd.ifBlank { _workspaceContext.value?.cwd.orEmpty() }
        if (cid.isBlank() || cid.startsWith("_pending_") || cwd.isBlank()) {
            _toast.value = "缺少会话信息，请从历史记录恢复"
            return
        }
        _switchingMode.value = "rpc"
        resumeJob = viewModelScope.launch {
            try {
                val session = repo.resumeSession(bridgeId, tool, cwd, cid) { _toast.value = "会话已恢复" }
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

    private fun applyServerConfig(incoming: SessionConfigUi) {
        if (_sessionClosed.value) return
        if (incoming.supportedRuntimeModes.isNotEmpty() &&
            bridgeId.isNotBlank() &&
            sid.isNotBlank() &&
            !sid.startsWith("_resume_")
        ) {
            repo.markRpcSession(bridgeId, sid)
            _isRpcSession.value = true
        }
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
        _sessionConfig.value = adjusted.withLatestQuota(_sessionConfig.value?.quota).withLatestQuota(latestToolQuota)
        if (adjusted.isRunning && !_streamingDraft.value.active && !_compactingInFlight.value && !isCompactingTail()) {
            val fallbackModel = _messages.value
                .lastOrNull { it.role.contains("ASSISTANT", ignoreCase = true) && !it.model.isNullOrBlank() }
                ?.model
            _streamingDraft.value = reconcileDraftWithRunningConfig(
                current = _streamingDraft.value,
                config = adjusted,
                fallbackModel = fallbackModel,
            )
        } else if (!adjusted.isRunning) {
            clearStreamingDraftIfIdle()
        }
        // Joining a turn that is already running: the bridge owns the start time, so the
        // elapsed clock continues instead of restarting here. A start time in the future
        // means the two clocks disagree — falling back to "now" keeps the timer sane
        // instead of counting from a negative offset.
        val bridgeTurnStart = adjusted.turnStartedUnixMs
        if (adjusted.isRunning && bridgeTurnStart > 0L && bridgeTurnStart <= System.currentTimeMillis()) {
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
        repeat(USAGE_BACKFILL_DELAYS_MS.size) { attempt ->
            if (bridgeId != targetBridge || !shouldBackfillUsage(_sessionConfig.value)) return
            delay(USAGE_BACKFILL_DELAYS_MS[attempt])
            val currentSid = sid
            if (bridgeId != targetBridge || currentSid.isBlank() || currentSid.startsWith("_resume_")) return
            val cfg = runCatchingNonCancel { repo.getSessionConfig(targetBridge, currentSid) }.getOrNull()
            if (cfg == null) return
            ChatTrace.i(
                "vm.config",
                "backfill attempt=${attempt + 1} sid=$currentSid ctx=${cfg.context_usage?.percent} model='${cfg.model}'",
            )
            applyServerConfig(cfg.toUi())
        }
    }

    private fun clearStreamingDraftIfIdle() {
        if (!shouldClearDraftOnIdle(_streamingDraft.value, _optimisticUserMessages.value, System.currentTimeMillis())) return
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
            incomingBufferCid = targetCid
            incomingBuffer.add(msg)
            // 固定时间窗口。持续到来的消息不会反复取消计时器而拖延首条消息。
            if (incomingFlushJob?.isActive != true) {
                incomingFlushJob = viewModelScope.launch {
                    delay(32L)
                    flushIncomingBuffer()
                }
            }
        }
    }

    private suspend fun persistBatch(
        bid: String, cid: String, session: String, batch: List<dev.ddgrcf.sidekick.proto.v1.Message>,
    ) {
        incomingWriter.lock()
        try {
            repeat(3) { attempt ->
                try {
                    repo.saveIncomingMessages(bid, cid, session, batch)
                    return
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (e: Exception) {
                    ChatTrace.w("vm.incoming", "write failed conv=$cid attempt=${attempt + 1}", e)
                    if (attempt < 2) delay(100L shl attempt)
                }
            }
            withContext(Dispatchers.Main.immediate) {
                if (bridgeId == bid && sid == session && _activeConvId.value == cid) {
                    _toast.value = "消息保存失败，正在重新同步"
                    resyncAfterGap()
                }
            }
        } finally {
            incomingWriter.unlock()
        }
    }

    private suspend fun flushIncomingBuffer() {
        val (cid, batch) = synchronized(incomingMu) {
            incomingFlushJob = null
            if (incomingBuffer.isEmpty()) return
            val c = incomingBufferCid
            val b = incomingBuffer.toList()
            incomingBuffer.clear()
            c to b
        }
        ChatTrace.d("vm.incoming", "flush n=${batch.size} conv=$cid seqs=${batch.map { it.seq }}")
        val targetBridge = bridgeId
        val targetSession = sid
        withContext(NonCancellable + Dispatchers.IO) {
            persistBatch(targetBridge, cid, targetSession, batch)
        }
    }

    private fun clearIncomingBuffer() {
        synchronized(incomingMu) {
            incomingFlushJob?.cancel()
            incomingFlushJob = null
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
                persistBatch(bid, cid, s, batch)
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
                restoreOptimisticUserMessages(convId)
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
                        kotlinx.coroutines.CoroutineScope(viewModelScope.coroutineContext + parent).launch {
                            runCatchingNonCancel { repo.rebindConversation(bridgeId, sid, "_pending_$sid", convId) }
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
        eventsJob?.cancel()
        messagesJob?.cancel()
        resumeJob?.cancel()
        resumeJob = null
        resumeError = null
        pendingDraftJob?.cancel()
        pendingDraftJob = null
        pendingDraftArgs = null
        lastDraftEmitMs = 0L
        replyStartedMs = null
        historyCheck?.cancel()
        gapJob?.cancel()
        gapPending = false
        flushIncomingBufferDetached()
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
            val obsolete = mediaFetchJobs.values.toList()
            mediaFetchJobs.clear()
            mediaOpenWhenReady.clear()
            obsolete.forEach { it.cancel() }
            _loadingMediaIds.value = emptySet()
            _fetchedMediaPaths.value = emptyMap()
            _mediaDownloadProgress.value.keys.forEach {
                dev.ddgrcf.sidekick.ui.cancelTransferNotification(appContext, "media:$it")
            }
            mediaNotifyPercents.clear()
            mediaNotifyBytes.clear()
            _mediaDownloadProgress.value = emptyMap()
            _mediaDownloadError.value = emptyMap()
            _mediaDownloadNames.value = emptyMap()
            _mediaDownloadSpeed.value = emptyMap()
            mediaSpeedSamples.clear()
            lastMediaById.clear()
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
        maintenanceJob?.cancel()
        _maintenance.value = AgentMaintenanceUi()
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
            _compactingInFlight.value = false
            compactGuardUntilMs = 0L
            compactSawRunning = false
            compactCooldownJob?.cancel()
            compactCooldownJob = null
            lastStaleCompactRefreshSeq = 0L
        }
        _optimisticUserMessages.value = if (historyOnly) emptyList() else OptimisticPromptCache.get(bridgeId, convId, sid)
        _streamingDraft.value = StreamingMessageState()
        _interactiveDialog.value = null
        latestToolQuota = null
        _sessionConfig.value = null
        _pendingRuntimeRequests.value = emptyList()
        clearAllAnsweredRuntimeRequests()
        _workspaceContext.value = null
        _workspaceContextLoading.value = false
        configRefreshGen++
        configRefreshJob?.cancel()
        configRefreshJob = null
        agentDefaultGen++
        agentDefaultJob?.cancel()
        agentDefaultJob = null
        agentDefaultKey = ""
        agentDefaultLoaded = false
        _agentDefault.value = null
        _agentDefaultBusy.value = false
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
        clearIncomingBuffer()
        thinkingGuardGen++
        pendingThinkingLevel = null
        pendingThinkingUntilMs = 0L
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
            if (historyOnly) {
                // 预览期间其他设备也可能恢复同一段对话。只观察本地缓存，不创建远端订阅。
                val key = ConversationKey(bridgeId, tool, convId)
                launch {
                    repo.observeSessions(bridgeId).collect { rows ->
                        _previewOwner.value = rows.firstOrNull { it.liveKey() == key }?.sid
                    }
                }
                messagesJob = launch {
                    repo.observeMessages(bridgeId, convId).conflate().collect { rows ->
                        _cacheLoaded.value = true
                        _messages.value = rows
                    }
                }
                checkHistory(convId)
                return@launch
            }
            launch {
                val key = tool.trim().lowercase().let { if (it == "agy") "antigravity" else it }
                repo.observeToolQuotas(bridgeId).map { it[key] }.distinctUntilChanged().collect { q ->
                    latestToolQuota = q?.toUi()
                    _sessionConfig.update { it?.withLatestQuota(latestToolQuota) }
                }
            }
            val resolvedConvId = convId.ifBlank {
                repo.getCachedSession(bridgeId, sid)?.convId.orEmpty()
            }
            if (resolvedConvId.isNotBlank() && this@SessionViewModel.convId != resolvedConvId) {
                this@SessionViewModel.convId = resolvedConvId
                _activeConvId.value = resolvedConvId
                _pendingConvAwaiting.value = false
                OptimisticPromptCache.migrate(bridgeId, sid, resolvedConvId)
                restoreOptimisticUserMessages(resolvedConvId)
                if (structuredHistory) {
                    _syncingHistory.value = true
                }
            }

            if (cachedTools == null) {
                launch {
                    runCatchingNonCancel { repo.hello(bridgeId) }
                        .onSuccess { (toolsList, _) ->
                            coordinator.markHelloDone(bridgeId)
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
                        OptimisticPromptCache.migrate(bridgeId, sid, knownConv)
                        restoreOptimisticUserMessages(knownConv)
                        // Keep the subscription cursor on the conversation the screen now shows.
                        coordinator.setContentDemand(
                            bridgeId,
                            sid,
                            desiredStreams(structuredHistory, _livePtyStreamEnabled.value),
                            knownConv,
                        )
                        if (structuredHistory) launch {
                            runCatchingNonCancel { repo.rebindConversation(bridgeId, sid, prevPending, knownConv) }
                                .onFailure { ChatTrace.w("vm.conv", "late conv rebind failed", it) }
                            if (_activeConvId.value == knownConv) checkHistory(knownConv)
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
                            "event.sequence",
                            "drop stale event seq=$evSeq (last=$lastEventSeq) sid=$activeSid",
                        )
                        return@collect
                    }
                    if (hasSessionEventGap(lastEventSeq, evSeq)) {
                        ChatTrace.w(
                            "event.sequence",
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
                                    OptimisticPromptCache.migrate(bridgeId, sid, updatedCid)
                                    restoreOptimisticUserMessages(updatedCid)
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
                                    .lastOrNull { it.role.contains("USER", ignoreCase = true) }?.seq ?: 0L
                                if (turnSeq < latestUserSeq) {
                                    ChatTrace.w(
                                        "vm.draft",
                                        "drop draft from turn $turnSeq (latest user seq=$latestUserSeq) " +
                                            "textLen=${d.text.length} status='${d.status}'",
                                    )
                                    return@collect
                                }
                            }
                            if (replyStartedMs != null && d.active && (d.text.isNotBlank() || d.thinking.isNotBlank())) {
                                traceNextContent("draft")
                            }
                            onStreamingDraftEvent(d.active, d.text, d.thinking, d.status, d.model)
                        }
                        se.config_updated != null -> {
                            val cfg = se.config_updated!!.toUi()
                            se.config_updated!!.quota?.let { repo.mergeToolQuotas(bridgeId, mapOf(tool to it)) }
                            val nowMs = System.currentTimeMillis()
                            if (cfg.isRunning) {
                                if (_compactingInFlight.value) {
                                    compactSawRunning = true
                                }
                            } else {
                                if (_compactingInFlight.value && (compactSawRunning || nowMs >= compactGuardUntilMs)) {
                                    _compactingInFlight.value = false
                                    compactGuardUntilMs = 0L
                                    compactSawRunning = false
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
                                        viewModelScope.launch {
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
                                _compactingInFlight.value = true
                                compactSawRunning = true
                                compactGuardUntilMs = 0L
                                val draft = _streamingDraft.value
                                if (draft.active && draft.text.isBlank() && draft.thinking.isBlank()) {
                                    _streamingDraft.value = StreamingMessageState()
                                }
                            } else if (sysEvents.any { it.kind == "compact_completed" || it.kind == "compact_failed" }) {
                                _compactingInFlight.value = false
                                compactGuardUntilMs = 0L
                                compactSawRunning = false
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
                            if (replyStartedMs != null && msg.role.name == "ROLE_ASSISTANT") traceNextContent("assistant")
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
                            flushIncomingBuffer()
                            // The bridge keeps counting event_seq across a reset but starts a
                            // fresh turn, so the draft revision baseline resets with it.
                            lastDraftTurnId = ""
                            lastDraftRevision = 0L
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
                                    maybeTriggerSmartTitle()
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
                    ChatTrace.e("vm.event", "event handler crashed sid=$sid seq=$lastEventSeq", t)
                    resyncAfterGap()
                  }
                }
            }

            suspend fun runPendingResume(attempt: Int): Throwable? {
                ChatTrace.i(
                    "vm.resume",
                    "attempt=$attempt sid=$sid conv=$convId cwd=$resumeCwd bridge=${bridgeId.take(8)}",
                )
                val res = runCatchingNonCancel {
                    repo.resumeSession(bridgeId, tool, resumeCwd, convId) { _toast.value = "会话已恢复" }
                }
                val sess = res.getOrNull()
                if (sess == null) {
                    val err = res.exceptionOrNull()
                    val msg = formatUserFacingError(err, "恢复会话失败")
                    resumeError = msg
                    ChatTrace.w("vm.resume", "attempt=$attempt FAILED conv=$convId: ${err?.message ?: msg}", err)
                    if (!isTransientConnectionError(err)) {
                        _toast.value = msg
                    }
                    return err ?: IllegalStateException(msg)
                }
                ChatTrace.i(
                    "vm.resume",
                    "attempt=$attempt OK sid=${sess.id} conv=${sess.conversation?.id ?: convId} " +
                        "rpc=${repo.isRpcSession(bridgeId, sess.id)}",
                )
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
                    val ui = cfg.toUi()
                    applyServerConfig(ui)
                    if (ui.supportedRuntimeModes.isNotEmpty()) {
                        _isRpcSession.value = true
                    }
                }
                return null
            }

            if (pendingResume && convId.isNotBlank()) {
                // Optimistically paint the Room cache first while startSession resumes in the background.
                resumeJob = launch {
                    val firstError = runPendingResume(attempt = 1)
                    // The writer lock is released by the *previous* agent exiting, so one
                    // quiet retry recovers the common case without user action. Without it
                    // the screen stays on the fake `_resume_` sid until the user leaves.
                    if (firstError != null && isRetryableResumeError(firstError)) {
                        // Replace the failure toast: the retry is the state the user is in now.
                        _toast.value = "会话恢复失败，正在重试…"
                        ChatTrace.i("vm.resume", "retry in ${RESUME_RETRY_DELAY_MS}ms conv=$convId")
                        delay(RESUME_RETRY_DELAY_MS)
                        runPendingResume(attempt = 2)
                    }
                }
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
                                        _availableTools.value = toolsList
                                    }
                            }
                        }
                        val activeSid = this@SessionViewModel.sid
                        if (activeSid.startsWith("_resume_")) {
                            if (pendingResume && convId.isNotBlank() && resumeJob?.isActive != true) {
                                ChatTrace.i("vm.resume", "relaunch on reconnect conv=$convId")
                                resumeJob = launch { runPendingResume(attempt = 1) }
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
                            val ui = cfg.toUi()
                            applyServerConfig(ui)
                            if (ui.supportedRuntimeModes.isNotEmpty()) {
                                _isRpcSession.value = true
                            }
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
        if (_loadingOlder.value || _historyExhausted.value) return
        _loadingOlder.value = true
        viewModelScope.launch {
            runCatchingNonCancel { repo.fetchOlderMessages(bridgeId, tool, cid, sid = if (previewingHistory) "" else sid) }
                .onSuccess { added ->
                    // Stop asking only when the provider actually confirmed there is nothing
                    // left to send; transient RPC/network failures must remain retryable.
                    if (!added) _historyExhausted.value = true
                }
                .onFailure { _toast.value = formatUserFacingError(it, "加载更早消息失败") }
            _loadingOlder.value = false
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
                val optId = enqueueOptimisticTurnIfSubmitted(text.trim().ifBlank { payload }, submit)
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
        val afterSeq = maxOf(lastPromptMaxSeq, _messages.value.maxOfOrNull { it.seq } ?: 0L)
        lastPromptMaxSeq = afterSeq
        lastCommittedTurnAssistantText = null
        val optId = UUID.randomUUID().toString()
        setOptimisticUserMessages(
            _optimisticUserMessages.value + OptimisticUserMessage(
                id = optId,
                text = text.trim(),
                afterSeq = afterSeq,
            ),
        )
        ChatTrace.i(
            "vm.optimistic",
            "enqueue id=$optId chars=${text.length} afterSeq=$afterSeq pending=${_optimisticUserMessages.value.size} " +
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
        setOptimisticUserMessages(remaining)
        if (remaining.isEmpty() && _streamingDraft.value.text.isBlank()) {
            _streamingDraft.value = StreamingMessageState()
        }
    }

    private fun reanchorOptimisticAfterReset() {
        lastPromptMaxSeq = 0L
        val cur = _optimisticUserMessages.value
        if (cur.isNotEmpty()) {
            setOptimisticUserMessages(cur.map { it.copy(afterSeq = 0L) })
        }
    }

    private fun isCompactingTail(msgs: List<MessageEntity> = _messages.value): Boolean {
        return pendingCompactTailSeq(msgs) != null
    }

    private fun pendingCompactTailSeq(msgs: List<MessageEntity> = _messages.value): Long? {
        val tail = msgs.lastOrNull() ?: return null
        val pending = repo.decodeParts(tail.partsJson)
            .any { it is UiPart.SystemEvent && it.kind == "compact_started" }
        return if (pending) tail.seq else null
    }

    private fun isJustCompactedTail(msgs: List<MessageEntity> = _messages.value): Boolean {
        val tail = msgs.lastOrNull() ?: return false
        return repo.decodeParts(tail.partsJson)
            .any { it is UiPart.SystemEvent && it.kind == "compact_completed" }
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
        compactCooldownJob?.cancel()
        compactCooldownJob = null
        viewModelScope.launch {
            val targetSid = awaitResumeReady()
            if (targetSid == null) {
                _compactingInFlight.value = false
                compactGuardUntilMs = 0L
                return@launch
            }
            val effectiveRpc = isRpc || repo.isRpcSession(bridgeId, targetSid)
            runCatching { repo.compactSession(bridgeId, targetSid, trimmed) }
                .onSuccess { resp ->
                    if (!effectiveRpc) {
                        if (resp.status.isNotBlank()) {
                            _toast.value = resp.status
                        }
                        // PTY sessions do not emit structured compact_completed events; hold a short
                        // anti-double-tap guard so repeated clicks cannot flood /compact.
                        compactCooldownJob = viewModelScope.launch {
                            delay(3_000L)
                            _compactingInFlight.value = false
                            compactGuardUntilMs = 0L
                        }
                    }
                }
                .onFailure { err ->
                    _compactingInFlight.value = false
                    compactGuardUntilMs = 0L
                    compactSawRunning = false
                    _toast.value = err.message ?: "上下文压缩失败"
                }
        }
    }

    private fun extractPlainText(partsJson: String): String =
        repo.decodeParts(partsJson)
            .filterIsInstance<UiPart.Text>()
            .joinToString("\n") { it.text }
            .trim()

    // 同一会话的连续缺帧合并处理。补拉过程中再次发现缺口时，再检查一次尾部。
    private fun resyncAfterGap(replaceTail: Boolean = false) {
        val cid = _activeConvId.value
        val bid = bridgeId
        val session = sid
        val backend = tool
        if (bid.isBlank() || cid.isBlank() || cid.startsWith("_pending_")) return
        if (!replaceTail && gapJob?.isActive == true) {
            gapPending = true
            return
        }
        gapJob?.cancel()
        gapJob = viewModelScope.launch {
            var reset = replaceTail
            do {
                gapPending = false
                for (attempt in 0..2) {
                    if (attempt > 0) delay(400L shl (attempt - 1))
                    if (bridgeId != bid || sid != session || _activeConvId.value != cid) return@launch
                    val result = runCatchingNonCancel {
                        repo.fetchMessages(bid, backend, cid, sid = session, forceTailRefresh = true, replaceTail = reset)
                    }
                    if (result.isSuccess) {
                        reset = false
                        break
                    }
                    ChatTrace.w("vm.event", "gap sync failed conv=$cid attempt=${attempt + 1}", result.exceptionOrNull()!!)
                }
            } while (gapPending)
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
            val latestTranscriptSeq = msgs.maxOfOrNull { it.seq } ?: 0L
            val result = matchOptimisticPrompts(
                optimistic = optimistic,
                committed = committed,
                maxAgeMs = OPTIMISTIC_MAX_AGE_MS,
                latestTranscriptSeq = latestTranscriptSeq,
            )
            if (result.matched.isNotEmpty() || result.remaining.size != optimistic.size) {
                ChatTrace.i(
                    "vm.optimistic",
                    "reconcile pending=${optimistic.size} matched=${result.matched.size} " +
                        "remaining=${result.remaining.size} " +
                        "pairs=${result.matched.map { (o, c) -> "${o.id}@${o.afterSeq}->seq${c.seq}" }}",
                )
            }
            if (result.unclaimed.isNotEmpty()) {
                ChatTrace.d(
                    "vm.optimistic",
                    "unclaimed committed user msgs seqs=${result.unclaimed.map { it.seq }} " +
                        "lengths=${result.unclaimed.map { it.text.length }}",
                )
            }
            // A send or rollback can occur while decoding the transcript.
            // Remove only acknowledged ids, never restore a stale snapshot.
            val pendingIds = result.remaining.mapTo(hashSetOf()) { it.id }
            val resolved = optimistic.filterNot { it.id in pendingIds }.mapTo(hashSetOf()) { it.id }
            if (resolved.isNotEmpty()) {
                setOptimisticUserMessages(_optimisticUserMessages.value.filterNot { it.id in resolved })
            }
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
            // A committed text segment can end before the agent finishes the turn.
            val cleared = StreamingMessageState(model = model.ifBlank { prev.model })
            val config = _sessionConfig.value
            _streamingDraft.value = if (_isRpcSession.value && config?.isRunning == true &&
                _pendingRuntimeRequests.value.isEmpty() && !_compactingInFlight.value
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
        lastDraftEmitMs = android.os.SystemClock.elapsedRealtime()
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
        val cur = _streamingDraft.value
        val waitMs = draftDelayMs(
            android.os.SystemClock.elapsedRealtime() - lastDraftEmitMs,
            (cur.text.isEmpty() && text.isNotEmpty()) || (cur.thinking.isEmpty() && thinking.isNotEmpty()),
        )
        val immediate = !active || !cur.active || status != cur.status || waitMs == 0L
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
                delay(waitMs)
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
            val nowMs = System.currentTimeMillis()
            _turnStartedMs.value = _sessionConfig.value
                ?.turnStartedUnixMs
                ?.takeIf { it in 1L..nowMs }
                ?: nowMs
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
                    .onFailure { if (bridgeId == currentBridgeId) checkMissingSession(currentSid, it) }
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
                _pendingRuntimeRequests.value = emptyList()
                clearAllAnsweredRuntimeRequests()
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
        if (_switchingMode.value != null || !_isRpcSession.value) return
        val session = sid
        val bid = bridgeId
        val cid = _activeConvId.value
        if (cid.isBlank() || cid.startsWith("_pending_")) {
            _toast.value = "会话尚未建立"
            return
        }
        if (_streamingDraft.value.active || _sessionConfig.value?.isRunning == true ||
            _pendingRuntimeRequests.value.isNotEmpty() || _optimisticUserMessages.value.isNotEmpty()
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
                lastEventSeq = 0L
                lastDraftRevision = 0L
                lastDraftTurnId = ""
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

    fun refreshAgentDefault(force: Boolean = false) {
        val key = "$bridgeId\u0000$tool"
        if (bridgeId.isBlank() || tool.isBlank() || tool.equals("shell", ignoreCase = true)) return
        if (!force && agentDefaultLoaded && agentDefaultKey == key && agentDefaultJob?.isActive != true) return
        agentDefaultKey = key
        val gen = ++agentDefaultGen
        agentDefaultJob?.cancel()
        _agentDefaultBusy.value = true
        agentDefaultJob = viewModelScope.launch {
            runCatchingNonCancel { repo.getAgentDefault(bridgeId, tool) }
                .onSuccess { d ->
                    if (gen == agentDefaultGen && key == "$bridgeId\u0000$tool") {
                        _agentDefault.value = AgentDefaultUi(
                            tool = d?.tool.orEmpty().ifBlank { tool },
                            model = d?.model.orEmpty(),
                            thinkingLevel = d?.thinking_level.orEmpty(),
                        )
                        agentDefaultLoaded = true
                    }
                }
                .onFailure {
                    if (gen == agentDefaultGen) _toast.value = "读取默认配置失败"
                }
            if (gen == agentDefaultGen) _agentDefaultBusy.value = false
        }
    }

    fun saveAgentDefault() {
        val cfg = _sessionConfig.value ?: return
        if (bridgeId.isBlank() || tool.isBlank() || cfg.model.isBlank() || _agentDefaultBusy.value) return
        val model = cfg.model
        val level = cfg.thinkingLevel
        val gen = ++agentDefaultGen
        agentDefaultJob?.cancel()
        _agentDefaultBusy.value = true
        agentDefaultJob = viewModelScope.launch {
            runCatchingNonCancel { repo.setAgentDefault(bridgeId, tool, model, level) }
                .onSuccess { d ->
                    if (gen == agentDefaultGen) {
                        _agentDefault.value = AgentDefaultUi(tool, d?.model.orEmpty(), d?.thinking_level.orEmpty())
                        agentDefaultLoaded = true
                        _toast.value = "已设为新会话默认"
                    }
                }
                .onFailure {
                    if (gen == agentDefaultGen) _toast.value = "保存默认配置失败"
                }
            if (gen == agentDefaultGen) _agentDefaultBusy.value = false
        }
    }

    fun clearAgentDefault() {
        if (bridgeId.isBlank() || tool.isBlank() || _agentDefaultBusy.value) return
        val gen = ++agentDefaultGen
        agentDefaultJob?.cancel()
        _agentDefaultBusy.value = true
        agentDefaultJob = viewModelScope.launch {
            runCatchingNonCancel { repo.clearAgentDefault(bridgeId, tool) }
                .onSuccess { d ->
                    if (gen == agentDefaultGen) {
                        _agentDefault.value = AgentDefaultUi(tool, d?.model.orEmpty(), d?.thinking_level.orEmpty())
                        agentDefaultLoaded = true
                        _toast.value = "已取消默认配置"
                    }
                }
                .onFailure {
                    if (gen == agentDefaultGen) _toast.value = "取消默认配置失败"
                }
            if (gen == agentDefaultGen) _agentDefaultBusy.value = false
        }
    }

    fun respondApproval(requestId: String, decision: String, feedback: String = "") {
        if (bridgeId.isBlank() || sid.isBlank() || requestId.isBlank()) return
        if (guardHandedOff()) return
        val current = _pendingRuntimeRequests.value
        val target = current.firstOrNull { it.requestId == requestId } ?: return
        if (target.kind != RuntimeRequestKindUi.APPROVAL || target.approvalOptions.none { it.id == decision }) return
        // Only the bridge knows which other pending requests the provider actually resolved.
        val matchesRemoved: (RuntimeRequestUi) -> Boolean = { it.requestId == requestId }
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
        if (removed.isEmpty()) return
        val started = android.os.SystemClock.elapsedRealtime()
        replyStartedMs = if (cancelled) null else started
        ChatTrace.i("question.reply", "sid=$sid answers=${answers.size} cancelled=$cancelled")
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
                if (replyStartedMs == started) replyStartedMs = null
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
            val sent = android.os.SystemClock.elapsedRealtime()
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
                val elapsed = android.os.SystemClock.elapsedRealtime() - sent
                ChatTrace.i("question.ack", "sid=$targetSid waitMs=${sent - started} roundTripMs=$elapsed")
            }.onFailure { err ->
                if (replyStartedMs == started) replyStartedMs = null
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

    /**
     * Re-asks the bridge for provider quota snapshots. Quota warmup there is asynchronous, so the
     * first answer after entering a session can still be empty; the caller retries a few times.
     */
    suspend fun refreshToolQuotas() {
        val bid = bridgeId
        if (bid.isBlank()) return
        runCatchingNonCancel { repo.refreshToolQuotas(bid) }
            .onFailure { ChatTrace.w("vm.quota", "refreshToolQuotas failed: ${it.message}") }
    }

    // A warm entry only requests rows after the cached cursor. The repository also repairs
    // gaps and unsettled tool rows. Never hold the live subscription behind a retry delay.
    private fun checkHistory(cid: String, showProgress: Boolean = true) {
        historyCheck?.cancel()
        val bid = bridgeId
        val backend = tool
        val route = routeSid
        historyCheck = viewModelScope.launch {
            val pending = cid.isBlank() || cid.startsWith("_pending_")
            fun current() = bridgeId == bid && routeSid == route && _activeConvId.value == cid
            if (!pending && showProgress) _syncingHistory.value = true
            try {
                val reset = syncHistoryOnEntry(
                    connectionState, ::current,
                    onFailure = { ChatTrace.w("vm.history", "sync failed conv=$cid", it) },
                ) {
                    if (pending) {
                        // observeSessions binds the real conversation and starts its first fetch.
                        repo.refreshSessions(bid)
                        false
                    } else repo.fetchMessages(bid, backend, cid, sid = if (previewingHistory) "" else sid)
                }
                if (reset == true) {
                    _historyExhausted.value = false
                    reanchorOptimisticAfterReset()
                }
            } finally {
                if (!pending && current()) {
                    _syncingHistory.value = false
                    maybeTriggerSmartTitle()
                }
            }
        }
    }

    fun recoverForeground() {
        if (!structured || bridgeId.isBlank() || activeJob?.isActive != true) return
        if (!previewingHistory) coordinator.reconcileNow()
        if (!_syncingHistory.value && historyCheck?.isActive != true && gapJob?.isActive != true) {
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

    fun cachedMediaPath(media: UiPart.Media): String? {
        val known = _fetchedMediaPaths.value[media.mediaId]
        if (!known.isNullOrBlank() && File(known).exists()) return known
        val disk = repo.getCachedMediaPath(bridgeId, media.mediaId, media.mimeType, media.name, media.sizeBytes)
        if (disk != null) {
            _fetchedMediaPaths.value = _fetchedMediaPaths.value + (media.mediaId to disk)
        }
        return disk
    }

    fun cancelMediaFetch(mediaId: String) {
        mediaOpenWhenReady.remove(mediaId)
        mediaFetchJobs.remove(mediaId)?.cancel()
        _loadingMediaIds.value = _loadingMediaIds.value - mediaId
        _mediaDownloadProgress.value = _mediaDownloadProgress.value - mediaId
        _mediaDownloadError.value = _mediaDownloadError.value - mediaId
        _mediaDownloadNames.value = _mediaDownloadNames.value - mediaId
        _mediaDownloadSpeed.value = _mediaDownloadSpeed.value - mediaId
        mediaSpeedSamples.remove(mediaId)
        lastMediaById.remove(mediaId)
        mediaNotifyPercents.remove(mediaId)
        mediaNotifyBytes.remove(mediaId)
        dev.ddgrcf.sidekick.ui.cancelTransferNotification(appContext, "media:$mediaId")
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
        if (onReady != null) mediaOpenWhenReady[media.mediaId] = onReady
        if (mediaFetchJobs[media.mediaId] != null) return
        _loadingMediaIds.update { it + media.mediaId }
        _mediaDownloadProgress.update { it + (media.mediaId to (0L to media.sizeBytes.coerceAtLeast(0L))) }
        _mediaDownloadError.update { it - media.mediaId }
        lastMediaById[media.mediaId] = media
        _mediaDownloadNames.update { it + (media.mediaId to media.name) }
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val owner = kotlin.coroutines.coroutineContext[Job] ?: return@launch
            var lastProgressMs = 0L
            var lastBytes = -1L
            try {
                val file = repo.fetchMedia(
                    bridgeId = bridgeId,
                    mediaId = media.mediaId,
                    mimeType = media.mimeType,
                    filename = media.name,
                    expectedSizeBytes = media.sizeBytes,
                ) { done, total ->
                    // 分片在多个 IO 协程并行返回，UI 与重试状态统一在主线程按任务身份更新。
                    launch(Dispatchers.Main.immediate) progress@{
                        if (mediaFetchJobs[media.mediaId] !== owner || done <= lastBytes) return@progress
                        val nowMs = android.os.SystemClock.elapsedRealtime()
                        if (lastBytes >= 0 && done < total && nowMs - lastProgressMs < 120L) return@progress
                        lastProgressMs = nowMs
                        lastBytes = done
                        val samples = mediaSpeedSamples.getOrPut(media.mediaId) { ArrayDeque() }
                        samples.addLast(nowMs to done)
                        while (samples.isNotEmpty() && samples.first().first < nowMs - 2_000L) {
                            samples.removeFirst()
                        }
                        val speedNow = dev.ddgrcf.sidekick.ui.transferRatePerSec(samples.toList(), nowMs)
                        _mediaDownloadProgress.update { it + (media.mediaId to (done to total)) }
                        _mediaDownloadSpeed.update { it + (media.mediaId to speedNow) }
                        val pct = if (total > 0L) ((done * 100) / total).toInt() else -1
                        val lastNotifiedBytes = mediaNotifyBytes[media.mediaId] ?: 0L
                        if (mediaOpenWhenReady.containsKey(media.mediaId) && (mediaNotifyPercents[media.mediaId] != pct || done - lastNotifiedBytes >= 1_048_576L)) {
                            mediaNotifyPercents[media.mediaId] = pct
                            mediaNotifyBytes[media.mediaId] = done
                            dev.ddgrcf.sidekick.ui.notifyTransferProgress(
                                appContext, "media:${media.mediaId}", media.name, done, total, speedNow, bridgeId, sid,
                            )
                        }
                    }
                }
                if (mediaFetchJobs[media.mediaId] !== owner) return@launch
                _fetchedMediaPaths.update { it + (media.mediaId to file.absolutePath) }
                mediaOpenWhenReady.remove(media.mediaId)?.invoke(file)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (mediaFetchJobs[media.mediaId] !== owner) return@launch
                // One surface per failure: the card/transfer-bar row carries the humanized
                // reason with retry and dismiss. A snackbar here duplicated the same event
                // with the raw bridge text (e.g. "path is outside workspace").
                _mediaDownloadError.update {
                    it + (media.mediaId to dev.ddgrcf.sidekick.ui.humanizeTransferError(
                        t.message?.takeIf { msg -> msg.isNotBlank() } ?: "加载文件失败",
                    ))
                }
            } finally {
                if (mediaFetchJobs[media.mediaId] === owner) {
                    mediaOpenWhenReady.remove(media.mediaId)
                    mediaFetchJobs.remove(media.mediaId)
                    _loadingMediaIds.update { it - media.mediaId }
                    _mediaDownloadProgress.update { it - media.mediaId }
                    if (!_mediaDownloadError.value.containsKey(media.mediaId)) {
                        // Success/cancel forget the media; failure keeps name/speed/samples so the
                        // transfer bar can show the failed row with retry until dismissed.
                        _mediaDownloadNames.update { it - media.mediaId }
                        _mediaDownloadSpeed.update { it - media.mediaId }
                        mediaSpeedSamples.remove(media.mediaId)
                        lastMediaById.remove(media.mediaId)
                    }
                    mediaNotifyPercents.remove(media.mediaId)
                    mediaNotifyBytes.remove(media.mediaId)
                    dev.ddgrcf.sidekick.ui.cancelTransferNotification(appContext, "media:${media.mediaId}")
                }
            }
        }
        mediaFetchJobs[media.mediaId] = job
        job.start()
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

    internal fun fileBrowseCwd(): String =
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

    fun openFile(relPath: String, openedFromLink: Boolean = false) {
        val bid = bridgeId
        val s = sid
        if (bid.isBlank() || relPath.isBlank()) return
        val cwd = fileBrowseCwd()
        val pullWholeFile = isImageRelPath(relPath) || dev.ddgrcf.sidekick.ui.documentType(relPath) != null
        fileViewerJob?.cancel()
        _fileViewer.value = WorkspaceFileViewerUi(
            visible = true,
            relPath = relPath,
            loading = true,
            openedFromLink = openedFromLink,
        )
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
                    openedFromLink = openedFromLink,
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

    fun downloadWorkspaceFile(relPath: String) {
        val name = relPath.substringAfterLast('/')
        if (name.isBlank() || name == "." || name == "..") return
        downloads.start(dev.ddgrcf.sidekick.ui.DownloadRequest(
            bridgeId, routeSid, name, path = relPath, cwd = fileBrowseCwd(), remoteSid = sid,
        ))
    }

    fun cancelFileDownload(relPath: String) {
        downloads.rows.value.firstOrNull {
            it.request.bridge == bridgeId && it.request.session == routeSid &&
                it.request.cwd == fileBrowseCwd() && it.request.path == relPath
        }?.let(downloads::remove)
    }

    fun dismissFileDownloadError(relPath: String) = cancelFileDownload(relPath)

    fun dismissMediaDownloadError(mediaId: String) {
        _mediaDownloadError.value = _mediaDownloadError.value - mediaId
        _mediaDownloadNames.value = _mediaDownloadNames.value - mediaId
        _mediaDownloadSpeed.value = _mediaDownloadSpeed.value - mediaId
        mediaSpeedSamples.remove(mediaId)
        lastMediaById.remove(mediaId)
    }

    fun retryMediaDownload(mediaId: String) {
        val media = lastMediaById[mediaId] ?: return
        startMediaFetch(media, onReady = null)
    }

    fun clearSnackbarAction() {
        _snackbarAction.value = null
    }

    fun performSnackbarAction() {
        val action = _snackbarAction.value ?: return
        _snackbarAction.value = null
        val uriString = action.contentUri
        if (uriString != null) {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(android.net.Uri.parse(uriString), action.mimeType.ifBlank { "*/*" })
                addFlags(
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK,
                )
            }
            runCatching { appContext.startActivity(intent) }
                .onFailure { _toast.value = "无法打开保存的文件" }
            return
        }
        val file = java.io.File(action.localPath)
        if (!file.exists()) return
        dev.ddgrcf.sidekick.ui.openOrInstallMediaFile(
            appContext, file, action.mimeType, action.fileName,
        )?.let { _toast.value = it }
    }

    fun onMediaSavedToPublic(message: String, contentUri: String, mimeType: String) {
        _snackbarAction.value = SnackbarActionUi(
            message = message,
            actionLabel = "查看",
            localPath = "",
            mimeType = mimeType,
            fileName = "",
            contentUri = contentUri,
        )
    }

    fun openDownloadedFile(localPath: String) {
        val file = java.io.File(localPath)
        if (!file.exists() || file.length() <= 0L) {
            _toast.value = "文件尚未就绪，请重新下载"
            return
        }
        dev.ddgrcf.sidekick.ui.openOrInstallMediaFile(
            appContext, file, dev.ddgrcf.sidekick.ui.inferMediaMime(file.name, ""), file.name,
        )?.let { _toast.value = it }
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
        if (previewingHistory) return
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
        historyCheck?.cancel()
        gapJob?.cancel()
        gapPending = false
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
        if (!previewingHistory && curSid.isNotBlank()) {
            dev.ddgrcf.sidekick.nav.ActiveSessionTracker.leave(expectedBridgeId, curSid)
            if (!_nvimHandover.value.active) {
                coordinator.clearContentDemand(expectedBridgeId, curSid)
            }
        }
    }

    override fun onCleared() {
        historyCheck?.cancel()
        gapJob?.cancel()
        gapPending = false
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
