// 2026-12-22 历史查找支持返回定位和已同步正文跳转。
package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import dev.ddgrcf.sidekick.vm.SnackbarActionUi

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.inputmethod.InputMethodManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.ddgrcf.sidekick.data.HandoverReceipt
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Shield
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.sidekick.core.ansi.AnsiLine
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.proto.v1.Key
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.vm.AgentDefaultUi
import dev.ddgrcf.sidekick.vm.BtwSheetState
import dev.ddgrcf.sidekick.vm.InteractiveDialogState
import dev.ddgrcf.sidekick.vm.NativeTerminalState
import dev.ddgrcf.sidekick.vm.OptimisticUserMessage
import dev.ddgrcf.sidekick.vm.PendingAttachment
import dev.ddgrcf.sidekick.vm.PtyOutputChunk
import dev.ddgrcf.sidekick.vm.QuotedMessage
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeModeUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestKindUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.SessionViewMode
import dev.ddgrcf.sidekick.vm.SessionViewModel
import dev.ddgrcf.sidekick.vm.SlashCommandSuggestion
import dev.ddgrcf.sidekick.vm.FileDownloadUi
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import dev.ddgrcf.sidekick.vm.TranscriptLoadState
import dev.ddgrcf.sidekick.vm.WorkspaceFileBrowserUi
import dev.ddgrcf.sidekick.vm.WorkspaceFileSuggestion
import dev.ddgrcf.sidekick.vm.WorkspaceFileViewerUi
import dev.ddgrcf.sidekick.vm.coreBuiltinSlashCommands
import dev.ddgrcf.sidekick.vm.rpcSlashCommands
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

internal const val SILENCE_WARN_MS = 75_000L

/** After this long with no token the wait label turns into a warning instead of a calm clock. */
internal const val STALL_NOTICE_MS = 75_000L

internal val COMPOSER_AT_MENTION_REGEX = Regex("(?:^|\\s)@([^\\s]*)$")

internal object SessionDraftCache {
    private const val MAX_ENTRIES = 40
    private val map = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > MAX_ENTRIES
    }

    @Synchronized
    fun get(key: String): String = if (key.isBlank()) "" else map[key].orEmpty()

    @Synchronized
    fun put(key: String, text: String) {
        if (key.isBlank()) return
        if (text.isEmpty()) map.remove(key) else map[key] = text
    }
}

@Composable
internal fun HandoverFeedback(host: SnackbarHostState, takeReceipt: () -> HandoverReceipt?) {
    var detail by remember(host) { mutableStateOf<String?>(null) }
    LaunchedEffect(host) {
        val receipt = takeReceipt() ?: return@LaunchedEffect
        val result = host.showSnackbar(
            message = receipt.message,
            actionLabel = if (receipt.prompt.isNotBlank()) tr(R.string.docklet_view) else null,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) detail = receipt.prompt
    }
    detail?.let { prompt ->
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(tr(R.string.docklet_actual_handoff_content)) },
            text = {
                SelectionContainer {
                    Text(prompt, Modifier.verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text(tr(R.string.docklet_close)) } },
        )
    }
}

@Composable
fun SessionScreen(
    bridgeId: String,
    sid: String,
    tool: String,
    title: String,
    convId: String,
    structuredHistory: Boolean,
    vm: SessionViewModel,
    historySeq: Long = 0L,
    historyMessageId: String = "",
    onBack: () -> Unit,
    onOpenSession: (sid: String, tool: String, title: String, convId: String, structured: Boolean) -> Unit = { _, _, _, _, _ -> },
    historyOnly: Boolean = false,
    historyResumable: Boolean = false,
    parentId: String = "",
    relation: String = "",
    onOpenOrigin: (HistoryEntity) -> Unit = {},
    pendingResume: Boolean = false,
    resumeCwd: String = "",
    initialTerminalMode: Boolean = false,
    onOpenSessionWithMode: ((sid: String, tool: String, title: String, convId: String, structured: Boolean, initialTerminalMode: Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    LaunchedEffect(bridgeId, sid, convId) {
        if (convId.isNotBlank() && !convId.startsWith("_pending_")) {
            rememberHistoryVisit(context, bridgeId, tool, convId)
        }
        vm.attach(
            bridgeId = bridgeId,
            sid = sid,
            tool = tool,
            convId = convId,
            structuredHistory = structuredHistory,
            historyOnly = historyOnly,
            pendingResume = pendingResume,
            resumeCwd = resumeCwd,
            initialTerminalMode = initialTerminalMode,
        )
        if (historySeq == 0L && historyOnly && historyResumable && relation != "subagent") {
            vm.resumeConversation(joinOnly = true) { id, cid -> onOpenSession(id, tool, title, cid, structuredHistory) }
        }
    }
    DisposableEffect(bridgeId, sid) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                vm.detach(bridgeId, sid)
            }
        }
    }
    val sessionOwner = LocalLifecycleOwner.current
    DisposableEffect(sessionOwner, vm, bridgeId, sid) {
        var wasStopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> wasStopped = true
                Lifecycle.Event.ON_START -> {
                    if (wasStopped) vm.recoverForeground()
                    wasStopped = false
                }
                else -> Unit
            }
        }
        sessionOwner.lifecycle.addObserver(observer)
        onDispose { sessionOwner.lifecycle.removeObserver(observer) }
    }
    val nativeTitle by vm.nativeTitle.collectAsStateWithLifecycle()
    val activeConvId by vm.activeConvId.collectAsStateWithLifecycle()
    val terminalFontId by vm.terminalFontId.collectAsStateWithLifecycle()
    val terminalFontSize by vm.terminalFontSize.collectAsStateWithLifecycle()
    val connState by vm.connectionState.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val precomputedTurns by vm.turns.collectAsStateWithLifecycle()
    val precomputedAttachments by vm.sessionAttachments.collectAsStateWithLifecycle()
    val isStreamingActive by vm.isStreamingActive.collectAsStateWithLifecycle()
    val screenLines by vm.screenLines.collectAsStateWithLifecycle()
    val pendingAttachments by vm.pendingAttachments.collectAsStateWithLifecycle()
    val sendingFiles by vm.sendingFiles.collectAsStateWithLifecycle()
    val sentAttachmentText by vm.sentAttachmentText.collectAsStateWithLifecycle()
    val fetchedMediaPaths by vm.fetchedMediaPaths.collectAsStateWithLifecycle()
    val loadingMediaIds by vm.loadingMediaIds.collectAsStateWithLifecycle()
    val mediaDownloadProgress by vm.mediaDownloadProgress.collectAsStateWithLifecycle()
    val mediaDownloadSpeed by vm.mediaDownloadSpeed.collectAsStateWithLifecycle()
    val mediaDownloadErrors by vm.mediaDownloadError.collectAsStateWithLifecycle()
    val fileSuggestions by vm.fileSuggestions.collectAsStateWithLifecycle()
    val slashCommands by vm.slashCommands.collectAsStateWithLifecycle()
    val availableTools by vm.availableTools.collectAsStateWithLifecycle()
    val otherSessions by vm.otherSessions.collectAsStateWithLifecycle()
    val handoverBusy by vm.handoverBusy.collectAsStateWithLifecycle()
    val btwState by vm.btwState.collectAsStateWithLifecycle()
    val syncingHistory by vm.syncingHistory.collectAsStateWithLifecycle()
    val transcriptLoadState by vm.transcriptLoadState.collectAsStateWithLifecycle()
    val loadingOlder by vm.loadingOlder.collectAsStateWithLifecycle()
    val interactiveDialog by vm.interactiveDialog.collectAsStateWithLifecycle()
    val serverConfig by vm.sessionConfig.collectAsStateWithLifecycle()
    val quota = visibleQuota(serverConfig?.quota)
    val sessionConfig = serverConfig?.let { if (it.quota === quota) it else it.copy(quota = quota) }
    val agentDefault by vm.agentDefault.collectAsStateWithLifecycle()
    val changingAccess by vm.changingAccess.collectAsStateWithLifecycle()
    val maintenance by vm.maintenance.collectAsStateWithLifecycle()
    val agentDefaultBusy by vm.agentDefaultBusy.collectAsStateWithLifecycle()
    val pendingRuntimeRequests by vm.pendingRuntimeRequests.collectAsStateWithLifecycle()
    val recoveredAnswer by vm.recoveredAnswer.collectAsStateWithLifecycle()
    val answeredRuntimeRequestIds by vm.answeredRuntimeRequestIds.collectAsStateWithLifecycle()
    val isRpcSession by vm.isRpcSession.collectAsStateWithLifecycle()
    val historyRecord = if (historyOnly && convId.isNotBlank()) {
        remember(vm, bridgeId, tool, convId) { vm.historyEntry(bridgeId, tool, convId) }
            .collectAsStateWithLifecycle(initialValue = null).value
    } else null
    val parentConversation = activeConvId.ifBlank { convId }
    val taskHistory by remember(vm, bridgeId) { vm.taskHistory(bridgeId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val currentRecord = if (historyOnly) historyRecord else remember(taskHistory, bridgeId, parentConversation, tool) {
        taskHistory.firstOrNull { it.bridgeId == bridgeId && it.tool == tool && it.convId == parentConversation }
    }
    val children = remember(taskHistory, parentConversation, tool) {
        taskHistory.filter { parentConversation.isNotBlank() && it.parentId == parentConversation &&
            it.tool == tool && it.relation == "subagent" }
    }
    val sourceId = historyRecord?.parentId ?: parentId
    val sourceKind = historyRecord?.relation ?: relation
    val canResume = !historyOnly || (sourceKind != "subagent" && (historyRecord?.resumable ?: historyResumable))
    val source = if (historyOnly && sourceId.isNotBlank() && sourceId != convId) {
        remember(vm, bridgeId, tool, sourceId) { vm.historyEntry(bridgeId, tool, sourceId) }
            .collectAsStateWithLifecycle(initialValue = null).value
    } else null
    val previewOwner by vm.previewOwner.collectAsStateWithLifecycle()
    val sessionClosed by vm.sessionClosed.collectAsStateWithLifecycle()
    val switchingMode by vm.switchingMode.collectAsStateWithLifecycle()
    val pendingTerminalSwitch by vm.pendingTerminalSwitch.collectAsStateWithLifecycle()
    val optimisticUserMessages by vm.optimisticUserMessages.collectAsStateWithLifecycle()
    val workspaceContext by vm.workspaceContext.collectAsStateWithLifecycle()
    val workspaceContextLoading by vm.workspaceContextLoading.collectAsStateWithLifecycle()
    val sessionConfigRefreshing by vm.sessionConfigRefreshing.collectAsStateWithLifecycle()
    val interruptingTurn by vm.interruptingTurn.collectAsStateWithLifecycle()
    val isCompacting by vm.isCompacting.collectAsStateWithLifecycle()
    val viewMode by vm.viewMode.collectAsStateWithLifecycle()
    val nativeTerminal = if (viewMode == SessionViewMode.TERMINAL) {
        vm.nativeTerminal.collectAsStateWithLifecycle().value
    } else NativeTerminalState()
    val fileBrowser by vm.fileBrowser.collectAsStateWithLifecycle()
    val fileViewer by vm.fileViewer.collectAsStateWithLifecycle()
    val downloadRows = vm.downloads.rows.collectAsStateWithLifecycle()
    val fileDownloads by remember(bridgeId, sid, vm, workspaceContext?.cwd) {
        androidx.compose.runtime.derivedStateOf { downloadRows.value.filter {
        it.request.path.isNotEmpty() && it.request.bridge == bridgeId && it.request.session == sid &&
            it.request.cwd == vm.fileBrowseCwd()
        }.asReversed().associate { it.request.path to it.progress } }
    }
    val sessionDownloads = remember(vm, bridgeId, sid) { SessionDownloads(vm.downloads, bridgeId, sid) }
    LaunchedEffect(sessionOwner, bridgeId, sid, connState, tool, sessionClosed, historyOnly, isRpcSession) {
        if (historyOnly || sessionClosed || sid.isBlank() || tool.lowercase() !in sessionQuotaTools ||
            connState != ConnectionState.CONNECTED || !isRpcSession) return@LaunchedEffect
        sessionOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Entry already requests config. Updated snapshots arrive via config_updated.
            delay(if (dev.ddgrcf.sidekick.vm.shouldBackfillUsage(serverConfig)) 15_000L else 65_000L)
            while (true) {
                vm.refreshCurrentQuota()
                delay(65_000L)
            }
        }
    }
    val previewScope = rememberCoroutineScope()
    val notices = remember(bridgeId, sid) { SessionNotices(previewScope) }
    if (!historyOnly && !pendingResume) {
        HandoverFeedback(notices.host) { vm.takeHandoverReceipt(bridgeId, sid) }
    }
    var attachment by remember(bridgeId, sid) { mutableStateOf<AttachmentSource?>(null) }
    var openGeneration by remember(bridgeId, sid) { mutableIntStateOf(0) }
    fun openLocal(file: File, name: String = file.name, mime: String = "") {
        attachment = localAttachment(context, file, name, mime)
        if (attachment == null) vm.showToast(tr(R.string.docklet_file_unavailable_download_it_again))
    }
    fun openWorkspaceAttachment(path: String) {
        val req = vm.workspaceDownload(path) ?: return
        val generation = ++openGeneration
        previewScope.launch {
            val local = vm.downloads.openWorkspaceLink(req) ?: return@launch
            if (generation == openGeneration && sessionOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                attachment = AttachmentSource(local, req.name, req.mime)
            }
        }
    }
    val markdownLinkHandler = remember(workspaceContext?.cwd, fileBrowser.rootCwd, resumeCwd, notices, sessionOwner, context, sid) {
        MarkdownLinkHandler(
            workspaceCwd = workspaceContext?.cwd.orEmpty().ifBlank { fileBrowser.rootCwd }.ifBlank { resumeCwd },
            onOpenWorkspaceFile = ::openWorkspaceAttachment,
            onNotice = notices.show,
        )
    }
    val turnStartedMs by vm.turnStartedMs.collectAsStateWithLifecycle()
    var preview by remember(bridgeId, sid) { mutableStateOf<DesktopLayout?>(null) }
    var installVideo by remember(bridgeId, sid) { mutableStateOf(false) }
    if (installVideo) VideoInstallDialog { installVideo = false }
    val toast by vm.toast.collectAsStateWithLifecycle()
    val snackbarAction by vm.snackbarAction.collectAsStateWithLifecycle()
    val agentIdentities = rememberAgentIdentities(bridgeId)
    val avatarController = remember(bridgeId, activeConvId, sid) {
        AgentAvatarHub.controller(bridgeId, activeConvId, sid)
    }
    val chat: @Composable (Modifier) -> Unit = { canvas ->
        SessionContent(
            terminalFontId = terminalFontId,
            terminalFontSize = terminalFontSize,
            onTerminalFontSizeChange = vm::setTerminalFontSize,
            sessionId = sid,
            historySeq = historySeq,
            historyMessageId = historyMessageId,
            historyOnly = historyOnly,
            live = !historyOnly && !sessionClosed,
            onEnterActive = previewOwner?.takeIf { historyOnly }?.let { owner ->
                { onOpenSession(owner, tool, title, convId, structuredHistory) }
            },
            historyRelation = sourceKind,
            childTasks = children,
            onOpenTask = onOpenOrigin,
            onRefreshTasks = vm::refreshTaskHistory,
            onFork = if (tool == "codex" && sourceKind != "subagent" && parentConversation.isNotBlank() &&
                !parentConversation.startsWith("_pending_") && (isRpcSession || historyOnly && canResume)) {
                { vm.forkConversation(parentConversation, historyRecord?.cwd.orEmpty(), onOpenSession) }
            } else null,
            sourceTitle = source?.title ?: sourceId.take(12),
            onViewSource = source?.let { parent -> { onOpenOrigin(parent) } },
            onResumeConversation = if (canResume && (sessionClosed || historyOnly) && activeConvId.isNotBlank() && !activeConvId.startsWith("_pending_")) {
                { vm.resumeConversation { id, cid -> onOpenSession(id, tool, title, cid, structuredHistory) } }
            } else null,
            title = if (currentRecord != null) conversationTitle(nativeTitle, currentRecord)
                else nativeTitle.ifBlank { title },
            tool = tool,
            convId = convId,
            structuredHistory = structuredHistory,
            isRpcSession = isRpcSession,
            switchingMode = switchingMode,
            pendingTerminalSwitch = pendingTerminalSwitch,
            onCancelPendingTerminalSwitch = vm::cancelPendingTerminalSwitch,
            connectionState = connState,
            messages = messages,
            precomputedTurns = precomputedTurns,
            precomputedAttachments = precomputedAttachments,
            syncingHistory = syncingHistory,
            transcriptLoadState = transcriptLoadState,
            loadingOlder = loadingOlder,
            onLoadOlder = vm::loadOlderMessages,
            onExpandTranscript = vm::expandTranscript,
            streamingDraft = if (isStreamingActive) StreamingMessageState(active = true) else StreamingMessageState(),
            streamingDraftFlow = vm.streamingDraft,
            lastEventMsFlow = vm.lastEventMs,
            interactiveDialog = interactiveDialog,
            sessionConfig = sessionConfig,
            agentDefault = agentDefault,
            agentDefaultBusy = agentDefaultBusy,
            maintenance = maintenance,
            onCheckVersion = vm::checkAgentVersion,
            onRestartAgent = vm::restartAgent,
            pendingRuntimeRequests = pendingRuntimeRequests,
            recoveredAnswer = recoveredAnswer,
            onConsumeRecoveredAnswer = vm::consumeRecoveredAnswer,
            answeredRuntimeRequestIds = answeredRuntimeRequestIds,
            optimisticUserMessages = optimisticUserMessages,
            workspaceContext = workspaceContext,
            workspaceContextLoading = workspaceContextLoading,
            sessionConfigRefreshing = sessionConfigRefreshing,
            interruptingTurn = interruptingTurn,
            isCompacting = isCompacting,
            viewMode = viewMode,
            nativeTerminal = nativeTerminal,
            ptyOutputEvents = vm.ptyOutputEvents,
            onSetViewMode = vm::setViewMode,
            onSendPtyBytes = vm::sendPtyBytes,
            onResizePty = vm::resizePty,
            onToggleTerminalForceFit = vm::toggleTerminalForceFit,
            onSwitchToNativeTerminal = { cols, rows ->
                vm.switchToNativeTerminal(cols, rows) { newSid, newTool, newTitle, newConv, newStructured, openTerm ->
                    if (onOpenSessionWithMode != null) {
                        onOpenSessionWithMode(newSid, newTool, newTitle, newConv, newStructured, openTerm)
                    } else {
                        onOpenSession(newSid, newTool, newTitle, newConv, newStructured)
                    }
                }
            },
            turnStartedMs = turnStartedMs,
            lastEventMs = 0L,
            decodeParts = vm::decodeParts,
            screenLines = screenLines,
            screenRevision = vm.screenRevision.value,
            pendingAttachments = pendingAttachments,
            fetchedMediaPaths = fetchedMediaPaths,
            loadingMediaIds = loadingMediaIds,
            mediaDownloadProgress = mediaDownloadProgress,
            mediaDownloadErrors = mediaDownloadErrors,
            mediaDownloadSpeed = mediaDownloadSpeed,
            workspaceCwd = workspaceContext?.cwd.orEmpty().ifBlank { fileBrowser.rootCwd }.ifBlank { resumeCwd },
            fileSuggestions = fileSuggestions,
            slashCommands = slashCommands,
            availableTools = availableTools,
            otherSessions = otherSessions,
            handoverBusy = handoverBusy,
            toast = toast,
            onClearToast = vm::clearToast,
            snackbarAction = snackbarAction,
            onSnackbarAction = vm::performSnackbarAction,
            onClearSnackbarAction = vm::clearSnackbarAction,
            onBack = onBack,
            onSendInput = vm::sendInput,
            onSendAttachments = vm::sendWithAttachments,
            onQueueInput = if (isRpcSession && vm.canQueueInput()) vm::queueInput else null,
            sendingFiles = sendingFiles,
            sentAttachmentText = sentAttachmentText,
            consumeAttachmentReceipt = vm::consumeAttachmentReceipt,
            onSendKey = vm::sendKey,
            onSendKeys = vm::sendKeys,
            onSelectDialogOption = vm::selectDialogOption,
            onDialogSearch = vm::updateDialogSearch,
            onDismissDialog = vm::dismissDialog,
            onSelectModel = vm::updateModel,
            onSelectThinkingLevel = vm::updateThinkingLevel,
            onSaveAgentDefault = vm::saveAgentDefault,
            onClearAgentDefault = vm::clearAgentDefault,
            onRefreshAgentDefault = { vm.refreshAgentDefault() },
            changingAccess = changingAccess,
            onSelectRuntimeMode = vm::updateRuntimeMode,
            onRefreshSessionConfig = vm::refreshSessionConfig,
            onRespondApproval = vm::respondApproval,
            onRespondUserInput = vm::respondUserInput,
            onInterruptTurn = vm::interruptTurn,
            onRefreshWorkspaceContext = vm::refreshWorkspaceContext,
            fileBrowser = fileBrowser,
            fileViewer = fileViewer,
            onOpenFileBrowser = vm::openFileBrowser,
            onToggleDir = vm::toggleDir,
            onRetryDir = vm::retryDir,
            onReloadFileBrowser = vm::reloadFileBrowser,
            onCollapseLastDir = vm::collapseLastExpanded,
            onOpenWorkspaceFile = { path ->
                when (previewKind(path, "")) {
                    PreviewKind.PDF, PreviewKind.VIDEO, PreviewKind.AUDIO -> openWorkspaceAttachment(path)
                    else -> vm.openFile(path)
                }
            },
            onDownloadWorkspaceFile = vm::downloadWorkspaceFile,
            fileDownloads = fileDownloads,
            downloadNotices = sessionDownloads.events,
            onLoadMoreFile = vm::loadMoreFile,
            onCloseFileViewer = vm::closeFileViewer,
            onTakeOverAsRpc = if (!historyOnly && !isRpcSession &&
                !tool.equals("shell", ignoreCase = true) && (tool == "pi" || activeConvId.isNotBlank() || convId.isNotBlank())
            ) {
                { vm.takeOverAsRpc(onOpenSession) }
            } else {
                null
            },
            onFocusChanged = vm::onFocusChanged,
            onSearchFiles = vm::searchWorkspaceFiles,
            onRequestCommands = vm::requestCommands,
            onAddAttachments = vm::addAttachments,
            onRemoveAttachment = vm::removeAttachment,
            onToggleLivePtyStream = vm::setLivePtyStreamEnabled,
            onRequestMedia = vm::fetchMediaIfNeeded,
            onOpenFile = { media ->
                val generation = ++openGeneration
                vm.fetchMediaAndOpen(media) { downloaded ->
                    if (generation == openGeneration && sessionOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        openLocal(downloaded, media.name, media.mimeType)
                    }
                }
            },
            onCancelFileDownload = vm::cancelMediaFetch,
            onDismissMediaDownloadError = vm::dismissMediaDownloadError,
            onMediaSavedToPublic = vm::onMediaSavedToPublic,
            onCancelWorkspaceDownload = vm::cancelFileDownload,
            onDismissFileDownloadError = vm::dismissFileDownloadError,
            onOpenDownloadedFile = { openGeneration++; openLocal(File(it)) },
            onHandoverSession = { targetTool, targetSid, note, includeCtx ->
                vm.handover(targetTool, targetSid, note, includeCtx, onOpenSession)
            },

            previewCanvas = canvas,
            onOpenPreview = {
                if (videoEngineAvailable(context)) {
                    if (preview == null) preview = DesktopLayout() else preview?.select(DesktopMode.Split)
                } else installVideo = true
            },
            btwState = btwState,
            onOpenBtw = vm::openBtwSheet,
            onDismissBtw = vm::dismissBtwSheet,
            onSendBtwQuestion = vm::sendBtwQuestion,
            onCancelBtwQuery = vm::cancelBtwQuery,
            onRetryBtwTurn = vm::retryBtwTurn,
            onClearBtwQuote = vm::clearBtwQuote,
            onClearBtwHistory = vm::clearBtwHistory,
            onCompactSession = vm::compactSession,
        )
    }

    // Everything that renders agent prose in this screen inherits a link handler that knows the
    // workspace root, so `file:///…` links open the bridge file viewer instead of throwing
    // FileUriExposedException out of a system Intent.
    CompositionLocalProvider(
        LocalAgentIdentities provides agentIdentities,
        LocalSessionAvatarKey provides activeConvId.ifBlank { sid },
        LocalSessionAvatarFallbackKey provides sid,
        LocalAgentAvatarController provides avatarController,
        LocalDownloads provides sessionDownloads,
        LocalSessionNotices provides notices,
        LocalMarkdownLinkHandler provides markdownLinkHandler,
    ) {
        DesktopHost(preview, preview = { layout ->
            DesktopPreview(bridgeId, layout, vm::desktopPreview) { preview = null }
        }, chat = chat)
        attachment?.let { source -> AttachmentPreview(source) { attachment = null } }
    }
}

@Composable
fun SessionContent(
    title: String,
    tool: String,
    structuredHistory: Boolean,
    // Pagination hooks default to "no more history" so previews and demo flows need no wiring.
    loadingOlder: Boolean = false,
    onLoadOlder: () -> Unit = {},
    onExpandTranscript: () -> Boolean = { false },
    historySeq: Long = 0L,
    historyMessageId: String = "",
    connectionState: ConnectionState,
    messages: List<MessageEntity>,
    decodeParts: (String) -> List<UiPart>,
    screenLines: List<AnsiLine>,
    screenRevision: Long,
    terminalFontId: String = "",
    terminalFontSize: Float = 11.5f,
    onTerminalFontSizeChange: (Float) -> Unit = {},
    toast: String?,
    onClearToast: () -> Unit,
    snackbarAction: SnackbarActionUi? = null,
    onSnackbarAction: () -> Unit = {},
    onClearSnackbarAction: () -> Unit = {},
    onBack: () -> Unit,
    onSendInput: (String, Boolean) -> Unit,
    onSendAttachments: ((String) -> Unit)? = null,
    onQueueInput: ((String, Boolean) -> Unit)? = null,
    sendingFiles: Boolean = false,
    sentAttachmentText: String? = null,
    consumeAttachmentReceipt: () -> Unit = {},
    onSendKey: (Key) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    sessionId: String = "",
    convId: String = "",
    historyOnly: Boolean = false,
    live: Boolean = !historyOnly,
    onResumeConversation: (() -> Unit)? = null,
    historyRelation: String = "",
    sourceTitle: String = "",
    childTasks: List<HistoryEntity> = emptyList(),
    onOpenTask: (HistoryEntity) -> Unit = {},
    onRefreshTasks: () -> Unit = {},
    onFork: (() -> Unit)? = null,
    onViewSource: (() -> Unit)? = null,
    onEnterActive: (() -> Unit)? = null,
    isRpcSession: Boolean = false,
    switchingMode: String? = null,
    pendingTerminalSwitch: Boolean = false,
    onCancelPendingTerminalSwitch: () -> Unit = {},
    isDemo: Boolean = false,
    syncingHistory: Boolean = false,
    transcriptLoadState: TranscriptLoadState = when {
        messages.isNotEmpty() -> TranscriptLoadState.READY
        connectionState != ConnectionState.CONNECTED -> TranscriptLoadState.CONNECTING
        syncingHistory -> TranscriptLoadState.SYNCING
        else -> TranscriptLoadState.READY
    },
    streamingDraft: StreamingMessageState = StreamingMessageState(),
    interactiveDialog: InteractiveDialogState? = null,
    sessionConfig: SessionConfigUi? = null,
    agentDefault: AgentDefaultUi? = null,
    agentDefaultBusy: Boolean = false,
    maintenance: dev.ddgrcf.sidekick.vm.AgentMaintenanceUi = dev.ddgrcf.sidekick.vm.AgentMaintenanceUi(),
    onCheckVersion: () -> Unit = {},
    onRestartAgent: (String) -> Unit = {},
    pendingRuntimeRequests: List<RuntimeRequestUi> = emptyList(),
    recoveredAnswer: String = "",
    onConsumeRecoveredAnswer: () -> Unit = {},
    answeredRuntimeRequestIds: Set<String> = emptySet(),
    optimisticUserMessages: List<OptimisticUserMessage> = emptyList(),
    workspaceContext: dev.ddgrcf.sidekick.vm.WorkspaceContextUi? = null,
    workspaceContextLoading: Boolean = false,
    sessionConfigRefreshing: Boolean = false,
    interruptingTurn: Boolean = false,
    isCompacting: Boolean = false,
    viewMode: SessionViewMode = if (tool.equals("shell", ignoreCase = true)) SessionViewMode.TERMINAL else SessionViewMode.CHAT,
    nativeTerminal: NativeTerminalState = NativeTerminalState(),
    ptyOutputEvents: SharedFlow<PtyOutputChunk>? = null,
    onSetViewMode: (SessionViewMode) -> Unit = {},
    onSendPtyBytes: (ByteArray) -> Unit = {},
    onResizePty: (cols: Int, rows: Int, force: Boolean) -> Unit = { _, _, _ -> },
    onToggleTerminalForceFit: (phoneCols: Int, phoneRows: Int) -> Unit = { _, _ -> },
    onSwitchToNativeTerminal: (cols: Int, rows: Int) -> Unit = { _, _ -> },
    turnStartedMs: Long? = null,
    lastEventMs: Long = 0L,
    pendingAttachments: List<PendingAttachment> = emptyList(),
    fetchedMediaPaths: Map<String, String> = emptyMap(),
    loadingMediaIds: Set<String> = emptySet(),
    mediaDownloadProgress: Map<String, Pair<Long, Long>> = emptyMap(),
    mediaDownloadErrors: Map<String, String> = emptyMap(),
    mediaDownloadSpeed: Map<String, Long> = emptyMap(),
    workspaceCwd: String = "",
    fileSuggestions: List<WorkspaceFileSuggestion> = emptyList(),
    slashCommands: List<SlashCommandSuggestion> = remember(tool) { coreBuiltinSlashCommands(tool) },
    availableTools: List<ToolInfo> = emptyList(),
    otherSessions: List<SessionEntity> = emptyList(),
    handoverBusy: Boolean = false,
    onSendKeys: (List<Key>) -> Unit = { keys -> keys.forEach(onSendKey) },
    onSelectDialogOption: (Int) -> Unit = { idx ->
        val cur = interactiveDialog?.selectedIndex ?: 0
        val delta = idx - cur
        val seq = buildList {
            when {
                delta > 0 -> repeat(delta) { add(Key.KEY_DOWN) }
                delta < 0 -> repeat(-delta) { add(Key.KEY_UP) }
            }
            add(Key.KEY_ENTER)
        }
        onSendKeys(seq)
    },
    onDialogSearch: (String) -> Unit = {},
    onDismissDialog: () -> Unit = { onSendKey(Key.KEY_ESCAPE) },
    onSelectModel: (String) -> Unit = {},
    onSelectThinkingLevel: (String) -> Unit = {},
    onSaveAgentDefault: () -> Unit = {},
    onClearAgentDefault: () -> Unit = {},
    onRefreshAgentDefault: () -> Unit = {},
    changingAccess: Boolean = false,
    onSelectRuntimeMode: (RuntimeModeUi) -> Unit = {},
    onRefreshSessionConfig: (userInitiated: Boolean) -> Unit = {},
    onRespondApproval: (requestId: String, decision: String, feedback: String) -> Unit = { _, _, _ -> },
    onRespondUserInput: (requestId: String, answers: List<RuntimeAnswerInput>, cancelled: Boolean) -> Unit = { _, _, _ -> },
    onInterruptTurn: () -> Unit = { onSendKey(Key.KEY_CTRL_C) },
    onRefreshWorkspaceContext: (Boolean) -> Unit = {},
    fileBrowser: WorkspaceFileBrowserUi = WorkspaceFileBrowserUi(),
    fileViewer: WorkspaceFileViewerUi = WorkspaceFileViewerUi(),
    onOpenFileBrowser: () -> Unit = {},
    onToggleDir: (String) -> Unit = {},
    onRetryDir: (String) -> Unit = {},
    onReloadFileBrowser: () -> Unit = {},
    onCollapseLastDir: () -> Boolean = { false },
    onOpenWorkspaceFile: (String) -> Unit = {},
    onDownloadWorkspaceFile: (String) -> Unit = {},
    fileDownloads: Map<String, FileDownloadUi> = emptyMap(),
    downloadNotices: kotlinx.coroutines.flow.Flow<DownloadNotice>? = null,
    onLoadMoreFile: () -> Unit = {},
    onCloseFileViewer: () -> Unit = {},
    onTakeOverAsRpc: (() -> Unit)? = null,
    onSearchFiles: (String) -> Unit = {},
    onRequestCommands: () -> Unit = {},
    onAddAttachments: (List<PendingAttachment>) -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onToggleLivePtyStream: (Boolean) -> Unit = {},
    onRequestMedia: (UiPart.Media) -> Unit = {},
    onOpenFile: (UiPart.Media) -> Unit = {},
    onCancelFileDownload: (String) -> Unit = {},
    onDismissMediaDownloadError: (String) -> Unit = {},
    onMediaSavedToPublic: (String, String, String) -> Unit = { _, _, _ -> },
    onCancelWorkspaceDownload: (String) -> Unit = {},
    onDismissFileDownloadError: (String) -> Unit = {},
    onOpenDownloadedFile: (String) -> Unit = {},
    onHandoverSession: (targetTool: String, targetSid: String?, note: String, includeContext: Boolean) -> Unit = { _, _, _, _ -> },
    precomputedTurns: List<ChatTurn>? = null,
    precomputedAttachments: List<SessionAttachmentEntry>? = null,
    streamingDraftFlow: StateFlow<StreamingMessageState>? = null,
    lastEventMsFlow: StateFlow<Long>? = null,
    onOpenPreview: (() -> Unit)? = null,
    previewCanvas: Modifier = Modifier,
    btwState: BtwSheetState = BtwSheetState(),
    onOpenBtw: (QuotedMessage?, String?) -> Unit = { _, _ -> },
    onDismissBtw: () -> Unit = {},
    onSendBtwQuestion: (String) -> Unit = {},
    onCancelBtwQuery: () -> Unit = {},
    onRetryBtwTurn: (String) -> Unit = {},
    onClearBtwQuote: () -> Unit = {},
    onClearBtwHistory: () -> Unit = {},
    onCompactSession: (String) -> Unit = { instructions ->
        val cmd = if (instructions.isBlank()) "/compact" else "/compact ${instructions.trim()}"
        onSendInput(cmd, true)
    },
) {
    val context = LocalContext.current
    val screenConfig = LocalConfiguration.current
    val isShellOnly = tool.equals("shell", ignoreCase = true)
    var headerExpanded by rememberSaveable(sessionId) { mutableStateOf(true) }
    var headerPinned by rememberSaveable(sessionId) { mutableStateOf(false) }
    var peekTrigger by rememberSaveable { mutableIntStateOf(0) }
    var confirmFork by remember(sessionId) { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showAttachmentsSheet by rememberSaveable { mutableStateOf(false) }
    var showHandoverSheet by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var maintenanceTarget by remember(sessionId) { mutableStateOf<String?>(null) }
    var settingsCommand by rememberSaveable(sessionId) { mutableStateOf("") }
    fun openSessionSettings(command: String) {
        settingsCommand = command
        showSettingsSheet = true
        onRefreshAgentDefault()
        if (live) onRefreshSessionConfig(false)
    }
    var showWorkspaceSheet by rememberSaveable { mutableStateOf(false) }
    var workspaceSheetInitialTab by rememberSaveable { mutableStateOf("diff") }
    var jumpToAttachmentRequest by remember(sessionId, viewMode) { mutableStateOf<Triple<Int, Int, String>?>(null) }
    val turns = precomputedTurns ?: remember(messages, decodeParts) {
        groupMessagesIntoChatTurns(messages, decodeParts)
    }
    val sessionAttachments = precomputedAttachments ?: remember(turns, tool) {
        collectSessionAttachments(turns, ToolVisuals.label(tool))
    }
    var pendingInsertSnippet by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val stateJson = remember { Json { ignoreUnknownKeys = true } }
    var lightboxMedia by rememberSaveable(
        stateSaver = Saver<UiPart.Media?, String>(
            save = { m -> m?.let { stateJson.encodeToString(it) } ?: "" },
            restore = { raw -> if (raw.isBlank()) null else runCatching { stateJson.decodeFromString<UiPart.Media>(raw) }.getOrNull() },
        ),
    ) { mutableStateOf<UiPart.Media?>(null) }
    var videoPlayerMedia by rememberSaveable(
        stateSaver = Saver<UiPart.Media?, String>(
            save = { m -> m?.let { stateJson.encodeToString(it) } ?: "" },
            restore = { raw -> if (raw.isBlank()) null else runCatching { stateJson.decodeFromString<UiPart.Media>(raw) }.getOrNull() },
        ),
    ) { mutableStateOf<UiPart.Media?>(null) }
    var quotedMessage by rememberSaveable(
        sessionId,
        stateSaver = Saver<QuotedMessage?, String>(
            save = { q -> q?.let { stateJson.encodeToString(it) } ?: "" },
            restore = { raw -> if (raw.isBlank()) null else runCatching { stateJson.decodeFromString<QuotedMessage>(raw) }.getOrNull() },
        ),
    ) { mutableStateOf<QuotedMessage?>(null) }

    val notices = LocalSessionNotices.current
    val snackbarHostState = notices?.host ?: remember { SnackbarHostState() }
    if (downloadNotices != null) {
        DownloadNotifications(downloadNotices, snackbarHostState) { request ->
            pendingInsertSnippet = ((pendingInsertSnippet?.first ?: 0) + 1) to request
        }
    }
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    fun notify(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    LaunchedEffect(toast) {
        if (!toast.isNullOrBlank()) {
            snackbarHostState.showSnackbar(toast)
            onClearToast()
        }
    }

    LaunchedEffect(snackbarAction) {
        val action = snackbarAction ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = action.message,
            actionLabel = action.actionLabel,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) {
            onSnackbarAction()
        }
        onClearSnackbarAction()
    }

    val isRunning = streamingDraft.active || (sessionConfig?.isRunning == true)
    val liveAvatarController = LocalAgentAvatarController.current
    var prevStreamLen by remember(sessionId) { mutableIntStateOf(0) }
    LaunchedEffect(streamingDraft.text, streamingDraft.thinking, streamingDraft.active) {
        if (!streamingDraft.active) {
            prevStreamLen = 0
            return@LaunchedEffect
        }
        val len = streamingDraft.text.length + streamingDraft.thinking.length
        val delta = len - prevStreamLen
        if (delta > 0) liveAvatarController?.onStreamChunk(delta)
        prevStreamLen = len
    }
    // 监听真实代码进展：事件游标持久化在共享控制器上，避免重新进入会话时重复触发
    var avatarWentBg by remember(sessionId) { mutableStateOf(false) }

    val avatarStore = LocalAgentIdentities.current
    val growthKey = LocalSessionAvatarKey.current
    val growthAlias = LocalSessionAvatarFallbackKey.current
    val hasAvatar = avatarStore?.getOrNull(growthKey, tool, growthAlias) != null
    LaunchedEffect(isRunning, messages.lastOrNull()?.seq, messages.lastOrNull()?.partsJson, liveAvatarController, hasAvatar) {
        val ctrl = liveAvatarController ?: return@LaunchedEffect
        val now = android.os.SystemClock.uptimeMillis()
        if (isRunning && !ctrl.prevRunningState) {
            ctrl.work.begin()
            ctrl.turnStartMs = now
        }
        ctrl.director.mind.work(hasAvatar && isRunning, now)
        if (hasAvatar) {
            messages.lastOrNull()?.let { last ->
                val parts = runCatching { decodeParts(last.partsJson) }.getOrNull()
                if (parts != null) ctrl.work.accept(last.seq, parts, ctrl.director)
            }
            if (!isRunning && ctrl.prevRunningState && ctrl.turnStartMs > 0L) {
                if (connectionState == ConnectionState.CONNECTED) {
                    ctrl.director.onTurnFinished(now - ctrl.turnStartMs, now)
                    ctrl.work.habit?.let { avatarStore.learn(growthKey, growthAlias, tool, it) }
                } else ctrl.director.onInterrupted(now)
                ctrl.turnStartMs = 0L
            }
            ctrl.touchWake()
        }
        ctrl.prevRunningState = isRunning
    }

    LaunchedEffect(connectionState, liveAvatarController) {
        val ctrl = liveAvatarController ?: return@LaunchedEffect
        val prev = ctrl.prevConnState
        if (prev != null && connectionState == ConnectionState.CONNECTED && prev != ConnectionState.CONNECTED) {
            ctrl.director.onReconnected()
            ctrl.touchWake()
        }
        ctrl.prevConnState = connectionState
    }
    val connected = live && connectionState == ConnectionState.CONNECTED
    val tasks = remember(turns, childTasks, isRunning, connected) {
        taskOverview(turns, childTasks, isRunning && connected, connected)
    }
    var showTasks by remember(sessionId) { mutableStateOf(false) }
    var reviewed by remember(sessionId) { mutableStateOf<List<Pair<String, BackgroundTaskStatus>>>(emptyList()) }
    val taskStates = tasks.current.map { it.id to it.status }
    val chat = viewMode == SessionViewMode.CHAT
    val taskPill = tasks.takeIf { chat && it.current.isNotEmpty() && (it.active > 0 || reviewed != taskStates) }
    val imeVisible = WindowInsets.isImeVisible
    val connectionAttention = connectionState != ConnectionState.CONNECTED
    val showExpandedHeader = if (viewMode == SessionViewMode.TERMINAL) {
        headerPinned
    } else {
        headerExpanded || headerPinned || connectionAttention
    }

    val view = LocalView.current
    DisposableEffect(view, isRunning) {
        val prev = view.keepScreenOn
        if (isRunning) {
            view.keepScreenOn = true
        }
        onDispose {
            view.keepScreenOn = prev
        }
    }

    var wasRunningForHaptic by remember(sessionId) { mutableStateOf(false) }
    LaunchedEffect(isRunning) {
        if (wasRunningForHaptic && !isRunning) {
            SidekickHaptics.tick(view)
        }
        wasRunningForHaptic = isRunning
    }
    var jumpToPendingSignal by remember(sessionId) { mutableIntStateOf(0) }
    var jumpToLatest by remember(sessionId) { mutableIntStateOf(0) }
    val topPendingReq = pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.APPROVAL }
        ?: pendingRuntimeRequests.firstOrNull()
    val topPendingReqId = topPendingReq?.requestId
    val inlineQuestion = topPendingReq?.takeIf {
        live && isRpcSession && !isShellOnly && viewMode != SessionViewMode.TERMINAL &&
            it.kind == RuntimeRequestKindUi.USER_INPUT && (it.isAgentSurface || it.questions.isNotEmpty())
    }
    LaunchedEffect(topPendingReqId) {
        if (!topPendingReqId.isNullOrBlank()) {
            SidekickHaptics.click(view)
            if (inlineQuestion == null) jumpToPendingSignal++
        }
    }

    LaunchedEffect(peekTrigger, headerExpanded, headerPinned, connectionAttention) {
        if (headerExpanded && !headerPinned && !connectionAttention) {
            delay(2400L)
            headerExpanded = false
        }
    }

    LaunchedEffect(imeVisible) {
        if (imeVisible && !headerPinned && !connectionAttention) {
            headerExpanded = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                avatarWentBg = true
            } else if (event == Lifecycle.Event.ON_RESUME) {
                headerExpanded = true
                peekTrigger++
                if (avatarWentBg) {
                    avatarWentBg = false
                    liveAvatarController?.director?.onForegroundReturn()
                    liveAvatarController?.touchWake()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    // The composer owns the IME while chat is showing. Hide the IME via WindowInsetsController
    // and InputMethodManager *before* clearing Compose focus, so the window manager reliably
    // zeroes WindowInsets.ime even though SessionComposer is unmounted on the very next frame.
    fun dismissChatIme() {
        keyboardController?.hide()
        (context as? Activity)?.window?.let { win ->
            WindowCompat.getInsetsController(win, view).hide(WindowInsetsCompat.Type.ime())
        }
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
        focusManager.clearFocus(force = true)
    }
    var dismissSignal by rememberSaveable { mutableIntStateOf(0) }
    var composerFocused by remember { mutableStateOf(false) }
    var hasComposerPopup by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val showThresholdPx = with(density) { 18.dp.toPx() }
    val hideThresholdPx = with(density) { 14.dp.toPx() }
    val headerNestedScroll = remember(showThresholdPx, hideThresholdPx, connectionAttention) {
        var upAccum = 0f
        var downAccum = 0f
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    val dy = available.y
                    if (abs(dy) > 4f && (imeVisible || composerFocused)) {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        dismissSignal++
                    }
                    if (dy > 0f) {
                        upAccum += dy
                        downAccum = 0f
                        if (upAccum > showThresholdPx) {
                            upAccum = 0f
                            headerExpanded = true
                            peekTrigger++
                        }
                    } else if (dy < 0f) {
                        downAccum += -dy
                        upAccum = 0f
                        if (downAccum > hideThresholdPx && !headerPinned && !connectionAttention) {
                            downAccum = 0f
                            headerExpanded = false
                        }
                    }
                }
                return Offset.Zero
            }
        }
    }

    BackHandler(
        enabled = hasComposerPopup || (!isRpcSession && interactiveDialog?.open == true),
    ) {
        when {
            hasComposerPopup -> dismissSignal++
            !isRpcSession && interactiveDialog?.open == true -> onDismissDialog()
        }
    }

    fun dismissConversationChrome() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        dismissSignal++
        if (headerPinned || headerExpanded) {
            headerPinned = false
            if (!connectionAttention) {
                headerExpanded = false
            }
        }
    }

    var searching by remember(sessionId, viewMode) { mutableStateOf(false) }
    var searchTarget by remember(sessionId, viewMode) { mutableStateOf<String?>(null) }
    var located by rememberSaveable(sessionId, historySeq) { mutableStateOf(false) }
    // 仅在目标确实超出当前窗口时展开缓存，复用原有消息定位与高亮。
    LaunchedEffect(historySeq, messages, turns) {
        if (historySeq <= 0 || located || messages.isEmpty()) return@LaunchedEffect
        val target = messages.firstOrNull {
            if (historyMessageId.isBlank()) it.seq == historySeq else it.messageId == historyMessageId
        }
        if (target == null) {
            if (historySeq !in messages.first().seq..messages.last().seq && onExpandTranscript()) return@LaunchedEffect
            if (messages.last().seq >= historySeq) {
                located = true
                android.widget.Toast.makeText(context, tr(R.string.docklet_history_has_changed_the_original_message), android.widget.Toast.LENGTH_SHORT).show()
            }
            return@LaunchedEffect
        }
        val turn = turns.firstOrNull { target.seq in it.seq..it.lastSeq } ?: return@LaunchedEffect
        located = true
        searchTarget = turn.key
    }
    LaunchedEffect(searchTarget, searching) {
        if (!searching && searchTarget != null) {
            delay(1800)
            searchTarget = null
        }
    }
    val useImmersiveTerminal = viewMode == SessionViewMode.TERMINAL && !isRpcSession
    Scaffold(
        containerColor = if (useImmersiveTerminal) TerminalCanvasBg else MaterialTheme.colorScheme.background,
        snackbarHost = {
            if (notices == null || notices.windows.isEmpty()) SnackbarHost(snackbarHostState)
        },
        topBar = {
            SearchBarTransition(searching) { isSearching ->
                if (isSearching) {
                    ConversationSearch(
                        active = searching,
                        turns = turns,
                        target = searchTarget,
                        onTarget = { searchTarget = it },
                        onClose = {
                            dismissChatIme()
                            searching = false
                            searchTarget = null
                        },
                    )
                } else {
                    val hasApproval = pendingRuntimeRequests.any { it.kind == RuntimeRequestKindUi.APPROVAL }
                    val hasQuestion = pendingRuntimeRequests.any { it.kind == RuntimeRequestKindUi.USER_INPUT }
                    val headerAvatarPhase = when {
                        connectionState == ConnectionState.OFFLINE -> "stopped"
                        connectionState == ConnectionState.CONNECTING -> "dispatch"
                        hasApproval -> "approval"
                        hasQuestion -> "question"
                        isCompacting -> "summarizing"
                        streamingDraft.active && streamingDraft.thinking.isNotBlank() && streamingDraft.text.isBlank() -> "thinking"
                        isRunning -> "working"
                        else -> "idle"
                    }
                    SessionAdaptiveHeader(
                tool = tool,
                sessionId = sessionId,
                structuredHistory = structuredHistory,
                expanded = showExpandedHeader,
                showOverflow = showOverflow,
                canHandover = live && (availableTools.isNotEmpty() || otherSessions.isNotEmpty()),
                avatarPhase = headerAvatarPhase,
                onToggleExpanded = {
                    if (showExpandedHeader) {
                        headerPinned = false
                        headerExpanded = false
                    } else {
                        headerPinned = true
                        headerExpanded = true
                    }
                },
                onBack = onBack,
                workspaceContext = workspaceContext,
                workspaceContextLoading = workspaceContextLoading,
                turnStartedMs = turnStartedMs,
                taskPill = taskPill,
                onOpenTasks = if (chat && (tasks.current.isNotEmpty() || tasks.history.isNotEmpty())) ({
                    showTasks = true
                    onRefreshTasks()
                }) else null,
                onOpenWorkspaceSheet = if (live) ({
                    workspaceSheetInitialTab = "files"
                    showWorkspaceSheet = true
                    onRefreshWorkspaceContext(true)
                }) else null,
                onOpenOverflow = { showOverflow = true },
                onFork = onFork?.let { { confirmFork = true } },
                onRestartAgent = if (live && isRpcSession && !isShellOnly) ({ maintenanceTarget = "" }) else null,
                onDismissOverflow = { showOverflow = false },
                attachmentCount = sessionAttachments.size,
                onSearchConversation = if (viewMode == SessionViewMode.CHAT && turns.isNotEmpty()) {
                    { searching = true; onExpandTranscript() }
                } else null,
                onOpenAttachments = if (structuredHistory) {
                    { onExpandTranscript(); showAttachmentsSheet = true }
                } else {
                    null
                },
                onOpenModelPicker = if (live && structuredHistory && !isShellOnly && (sessionConfig == null || sessionConfig.availableModels.isEmpty())) {
                    if (!isRpcSession) {
                        {
                            headerPinned = false
                            headerExpanded = false
                            dismissChatIme()
                            onSetViewMode(SessionViewMode.TERMINAL)
                            onSendInput("/model", true)
                        }
                    } else {
                        { openSessionSettings("model") }
                    }
                } else {
                    null
                },
                modelPickerLabel = tr(R.string.docklet_change_model),
                onOpenHandover = { showHandoverSheet = true },
                onTakeOverAsRpc = if (viewMode == SessionViewMode.TERMINAL && !isShellOnly) {
                    onTakeOverAsRpc ?: { onSetViewMode(SessionViewMode.CHAT) }
                } else {
                    null
                },
                onCopySessionId = {
                    clipboard.setText(AnnotatedString(sessionId))
                    notify(tr(R.string.docklet_session_id_copied))
                },
                onOpenBtw = if (live) ({ onOpenBtw(null, null) }) else null,
                sessionTitle = title,
                viewMode = viewMode,
                isRpcSession = isRpcSession,
                switchingMode = switchingMode,
                darkTerminalStyle = useImmersiveTerminal,
                onToggleViewMode = if (viewMode != SessionViewMode.TERMINAL && live && !isDemo && !isShellOnly && tool != "docklet-ui") {
                    {
                        dismissChatIme()
                        if (isRpcSession) {
                            val estCols = ((screenConfig.screenWidthDp - 16) / 7.2f).toInt().coerceIn(40, 120)
                            val estRows = ((screenConfig.screenHeightDp * 0.58f) / 15.5f).toInt().coerceIn(20, 60)
                            onSwitchToNativeTerminal(estCols, estRows)
                        } else {
                            headerPinned = false
                            headerExpanded = false
                            onSetViewMode(SessionViewMode.TERMINAL)
                        }
                    }
                } else {
                    null
                },
            )
                }
            }
        },
        bottomBar = {
            if (!live && !isDemo) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val child = historyRelation == "subagent"
                    val fork = historyRelation == "fork"
                    val resume = onResumeConversation.takeUnless { child }
                    val primary = onEnterActive ?: resume
                    val status = when {
                        child -> if (sourceTitle.isBlank()) tr(R.string.docklet_read_only_subtask) else tr(R.string.docklet_subtask, sourceTitle)
                        fork -> if (sourceTitle.isBlank()) "Fork" else tr(R.string.docklet_derived_from, sourceTitle)
                        onEnterActive != null -> tr(R.string.docklet_session_restored)
                        historyOnly && resume == null -> tr(R.string.docklet_read_only_history)
                        historyOnly -> tr(R.string.docklet_history)
                        else -> tr(R.string.docklet_session_closed)
                    }
                    if (primary != null && onViewSource != null) {
                        TextButton(onClick = onViewSource, modifier = Modifier.weight(1f, fill = false)) {
                            Text(status, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Text(status, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = primary ?: onViewSource ?: onBack, enabled = switchingMode == null) {
                        val label = when {
                            switchingMode != null -> tr(R.string.docklet_restoring)
                            onEnterActive != null -> tr(R.string.docklet_open_session)
                            resume != null -> tr(R.string.docklet_restore_session)
                            onViewSource != null -> if (fork) tr(R.string.docklet_view_source) else tr(R.string.docklet_view_parent_session)
                            else -> tr(R.string.docklet_back)
                        }
                        Text(label)
                    }
                }
            } else if (viewMode != SessionViewMode.TERMINAL && tool != "docklet-ui") {
            SessionComposer(
                tool = tool,
                draftKey = if (!isDemo && sessionId.isNotBlank()) "$tool::$sessionId" else "",
                isRunning = isRunning,
                isCompacting = isCompacting,
                interruptingTurn = interruptingTurn,
                sessionConfig = sessionConfig,
                pendingRuntimeRequests = pendingRuntimeRequests,
                recoveredAnswer = recoveredAnswer,
                onConsumeRecoveredAnswer = onConsumeRecoveredAnswer,
                expandRequestSignal = jumpToPendingSignal,
                questionInTimeline = inlineQuestion != null,
                workspaceContext = workspaceContext,
                turnStartedMs = turnStartedMs,
                pendingInsertSnippet = pendingInsertSnippet,
                dismissSignal = dismissSignal,
                pendingAttachments = pendingAttachments,
                quotedMessage = quotedMessage,
                fileSuggestions = fileSuggestions,
                isRpcSession = isRpcSession,
                slashCommands = remember(isRpcSession, slashCommands) {
                    if (isRpcSession) rpcSlashCommands(slashCommands) else slashCommands
                },
                onRequestCommands = onRequestCommands,
                onOpenDiff = {
                    workspaceSheetInitialTab = "diff"
                    showWorkspaceSheet = true
                    onRefreshWorkspaceContext(true)
                },
                screenLines = screenLines,
                onPopupVisibleChanged = { hasComposerPopup = it },
                onSearchFiles = onSearchFiles,
                onClearQuote = { quotedMessage = null },
                onAddAttachments = onAddAttachments,
                onRemoveAttachment = onRemoveAttachment,
                onSendInput = { input, submit ->
                    onSendInput(input, submit)
                    if (submit) jumpToLatest++
                },
                onQueueInput = onQueueInput?.let { queue ->
                    { input, attachments ->
                        queue(input, attachments)
                        jumpToLatest++
                    }
                },
                onSendAttachments = onSendAttachments?.let { send ->
                    { text ->
                        send(text)
                        jumpToLatest++
                    }
                },
                sendingFiles = sendingFiles,
                sentAttachmentText = sentAttachmentText,
                consumeAttachmentReceipt = consumeAttachmentReceipt,
                onSendKey = onSendKey,
                onInterruptTurn = onInterruptTurn,
                onToggleLivePtyStream = onToggleLivePtyStream,
                onOpenSettingsSheet = ::openSessionSettings,
                onOpenBtw = onOpenBtw,
                onCompactSession = onCompactSession,
                onRespondApproval = onRespondApproval,
                onRespondUserInput = onRespondUserInput,
                onFocusChanged = { focused ->
                    composerFocused = focused
                    onFocusChanged(focused)
                },
            )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (viewMode == SessionViewMode.TERMINAL) {
                        Modifier.padding(top = padding.calculateTopPadding())
                    } else {
                        Modifier.padding(padding)
                    },
                ),
        ) {
            if (pendingTerminalSwitch && viewMode != SessionViewMode.TERMINAL) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pending_terminal_switch_banner"),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = tr(R.string.docklet_queued_switch_to_terminal_automatically_after),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onCancelPendingTerminalSwitch()
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                            ) {
                                Text(tr(R.string.docklet_cancel))
                            }
                        }
                        HairlineDivider()
                    }
                }
            }
            if (topPendingReq != null && !topPendingReq.isAgentSurface) {
                val approval = topPendingReq.kind == RuntimeRequestKindUi.APPROVAL
                val status = when {
                    approval -> tr(R.string.docklet_needs_approval)
                    topPendingReq.blocking -> tr(R.string.docklet_needs_an_answer)
                    else -> tr(R.string.docklet_answer_later)
                }
                val pendingBannerText = if (pendingRuntimeRequests.size > 1) {
                    tr(R.string.docklet_total, status, pendingRuntimeRequests.size)
                } else status
                val accent = if (approval) SidekickThemeExtras.colors.warning else MaterialTheme.colorScheme.secondary
                Surface(
                    onClick = {
                        jumpToPendingSignal++
                        jumpToLatest++
                    },
                    color = accent.copy(alpha = 0.07f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pending_request_jump_banner"),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                if (approval) Icons.Rounded.Shield else Icons.Rounded.QuestionAnswer,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = pendingBannerText,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            RequestCountdown(topPendingReq.deadlineMs)
                            Text(
                                text = if (topPendingReq.kind == RuntimeRequestKindUi.APPROVAL) tr(R.string.docklet_review_request) else tr(R.string.docklet_answer_3),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        HairlineDivider()
                    }
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(previewCanvas),
            ) {
                if (!isShellOnly && viewMode != SessionViewMode.TERMINAL) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("session_canvas")
                            .nestedScroll(headerNestedScroll)
                            .pointerInput(viewMode) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    val slop = viewConfiguration.touchSlop
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Final)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            val dist = (change.position - down.position).getDistance()
                                            val elapsed = change.uptimeMillis - down.uptimeMillis
                                            if (!change.isConsumed &&
                                                dist <= slop &&
                                                elapsed < viewConfiguration.longPressTimeoutMillis
                                            ) {
                                                dismissConversationChrome()
                                            }
                                            break
                                        }
                                        if ((change.position - down.position).getDistance() > slop) {
                                            break
                                        }
                                    }
                                }
                            },
                    ) {
                        ChatView(
                    tool = tool,
                    isRpcSession = isRpcSession,
                    messages = messages,
                    syncingHistory = syncingHistory,
                    transcriptLoadState = transcriptLoadState,
                    optimisticUserMessages = optimisticUserMessages,
                    streamingDraft = streamingDraft,
                    streamingDraftFlow = streamingDraftFlow,
                    showCompactionProgress = live && isCompacting,
                    lastEventMs = lastEventMs,
                    lastEventMsFlow = lastEventMsFlow,
                    turnStartedMs = turnStartedMs,
                    decodeParts = decodeParts,
                    fetchedMediaPaths = fetchedMediaPaths,
                    mediaDownloadProgress = mediaDownloadProgress,
                    mediaDownloadErrors = mediaDownloadErrors,
                    mediaDownloadSpeed = mediaDownloadSpeed,
                    workspaceCwd = workspaceCwd,
                    fileDownloads = fileDownloads,
                    onCopyText = { txt, label ->
                        SidekickHaptics.tick(view)
                        clipboard.setText(AnnotatedString(txt))
                        notify(tr(R.string.docklet_copied_2, label))
                    },
                    canReply = live,
                    onQuoteMessage = { author, excerpt, thumb ->
                        SidekickHaptics.tick(view)
                        quotedMessage = QuotedMessage(author, excerpt, thumb)
                    },
                    onBtwQuoteMessage = { author, excerpt, thumb ->
                        SidekickHaptics.tick(view)
                        onOpenBtw(QuotedMessage(author, excerpt, thumb), null)
                    },
                    onReeditMessage = { txt ->
                        SidekickHaptics.tick(view)
                        pendingInsertSnippet = ((pendingInsertSnippet?.first ?: 0) + 1) to txt
                    },
                    onAutoFetchMedia = onRequestMedia,
                    onOpenImage = { media ->
                        onRequestMedia(media)
                        lightboxMedia = media
                    },
                    onOpenVideo = { media ->
                        onRequestMedia(media)
                        videoPlayerMedia = media
                    },
                    onOpenFile = onOpenFile,
                    onCancelFileDownload = onCancelFileDownload,
                    onDismissMediaDownloadError = onDismissMediaDownloadError,
                    onMediaSavedToPublic = onMediaSavedToPublic,
                    onCancelWorkspaceDownload = onCancelWorkspaceDownload,
                    scrollToBottomSignal = jumpToLatest,
                    precomputedTurns = turns,
                    searchTarget = searchTarget,
                    jumpToAttachmentRequest = jumpToAttachmentRequest,
                    loadingOlder = loadingOlder,
                    onLoadOlder = onLoadOlder,
                    onExpandTranscript = onExpandTranscript,
                    pendingForm = if (inlineQuestion == null) null else {
                        { bounds ->
                            val request = inlineQuestion
                            androidx.compose.runtime.key(sessionId, request.requestId) {
                                val submit: (List<RuntimeAnswerInput>, Boolean) -> Unit = { answers, cancelled ->
                                    onRespondUserInput(request.requestId, answers, cancelled)
                                    dismissChatIme()
                                }
                                if (request.isAgentSurface) {
                                    AgentSurfaceCard(request, bounds, submit)
                                } else {
                                    DockedUserInputCard(
                                        request = request,
                                        inTimeline = true,
                                        modifier = bounds,
                                        expandSignal = jumpToPendingSignal,
                                        onSubmit = submit,
                                        onOpenBtw = {
                                            val excerpt = request.questions.joinToString("\n") { it.question }.take(240)
                                            onOpenBtw(QuotedMessage(tr(R.string.docklet_agent_question), excerpt), null)
                                        },
                                    )
                                }
                            }
                        }
                    },
                    // A live runtime request has one active form or fallback card;
                    // the transcript must not draw a second, unreachable copy of the same question.
                    // A request answered locally stays hidden too, until its tool result arrives or
                    // the optimistic window runs out: otherwise it reappears as unanswered and a
                    // second tap posts the option text as a normal message.
                    answeredByDock = pendingRuntimeRequests.any {
                        it.kind == RuntimeRequestKindUi.USER_INPUT && !it.isAgentSurface
                    } || answeredRuntimeRequestIds.any { !it.startsWith("docklet-ui-") },
                    // RPC 只允许待答卡片按 requestId 提交，历史问题不可重发为用户消息。
                    onSelectQuestionOption = if (live && !isRpcSession && !tool.equals("codex", true)) {
                        { optionIndex, optionLabel, isSingleSelect ->
                            if (optionIndex >= 0 && isSingleSelect) {
                                val seq = List(optionIndex) { Key.KEY_DOWN } + Key.KEY_ENTER
                                onSendKeys(seq)
                            } else {
                                onSendInput(optionLabel, true)
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                SessionTitleDetailsOverlay(
                    visible = showExpandedHeader,
                    sessionId = sessionId,
                    connectionState = connectionState,
                    isDemo = isDemo,
                    sessionConfig = sessionConfig,
                    onOpenUsage = { openSessionSettings("quota") },
                    onOpenPreview = onOpenPreview?.let { open -> { dismissConversationChrome(); open() } },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                val activeDialog = interactiveDialog
                if (!isRpcSession && activeDialog != null && activeDialog.open && viewMode != SessionViewMode.TERMINAL) {
                    InteractiveDialogOverlay(
                        dialog = activeDialog,
                        onSelectOption = onSelectDialogOption,
                        onSearchChanged = onDialogSearch,
                        onConfirmEnter = { onSendKey(Key.KEY_ENTER) },
                        onDismiss = onDismissDialog,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                    }
                }
                if (viewMode == SessionViewMode.TERMINAL) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(1f)
                            .testTag("session_terminal_host"),
                    ) {
                        NativeTerminalPane(
                            sessionId = sessionId,
                            tool = tool,
                            isRpcSession = isRpcSession,
                            terminalState = nativeTerminal,
                            ptyOutputEvents = ptyOutputEvents,
                            onSendPtyBytes = onSendPtyBytes,
                            onResizePty = onResizePty,
                            onToggleForceFit = onToggleTerminalForceFit,
                            onSwitchToTerminal = onSwitchToNativeTerminal,
                            onReturnToChat = if (structuredHistory && !isShellOnly) {
                                { onSetViewMode(SessionViewMode.CHAT) }
                            } else {
                                null
                            },
                            onCopyToast = { notify(it) },
                            modifier = Modifier.fillMaxSize(),
                            fontId = terminalFontId,
                            initialFontSize = terminalFontSize,
                            onFontSizeChange = onTerminalFontSizeChange,
                        )
                    }
                }
                if (viewMode == SessionViewMode.TERMINAL) {
                    SessionTitleDetailsOverlay(
                        visible = showExpandedHeader,
                        sessionId = sessionId,
                        connectionState = connectionState,
                        isDemo = isDemo,
                        sessionConfig = sessionConfig,
                        onOpenUsage = { openSessionSettings("quota") },
                        onOpenPreview = onOpenPreview?.let { open -> { dismissConversationChrome(); open() } },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .zIndex(2f),
                    )
                }
            }
        }
    }

    lightboxMedia?.let { media ->
        val gallery = remember(sessionAttachments) {
            sessionAttachments.map { it.media }.filter { it.kind.equals("image", true) }.distinctBy { it.mediaId }
        }
        androidx.compose.runtime.key(media.mediaId) {
        MediaLightboxDialog(
            onNavigate = { delta ->
                val index = gallery.indexOfFirst { it.mediaId == media.mediaId }
                if (index >= 0) gallery.getOrNull(index + delta)?.let {
                    lightboxMedia = it
                    onRequestMedia(it)
                }
            },
            media = media,
            resolvedPath = fetchedMediaPaths[media.mediaId],
            isLoading = loadingMediaIds.contains(media.mediaId),
            onDismiss = { lightboxMedia = null },
        )
        }
    }

    videoPlayerMedia?.let { media ->
        VideoPlayerDialog(
            media = media,
            resolvedPath = fetchedMediaPaths[media.mediaId],
            isLoading = loadingMediaIds.contains(media.mediaId),
            isDemo = isDemo,
            progress = mediaDownloadProgress[media.mediaId],
            downloadError = mediaDownloadErrors[media.mediaId],
            onRetryDownload = { onRequestMedia(media) },
            onDismiss = { videoPlayerMedia = null },
        )
    }

    if (showHandoverSheet) {
        HandoverBottomSheet(
            sourceTool = tool,
            sourceSessionId = sessionId,
            sourceTitle = title,
            sourceCwd = workspaceContext?.cwd.orEmpty(),
            availableTools = availableTools,
            otherSessions = otherSessions,
            busy = handoverBusy,
            onDismiss = { showHandoverSheet = false },
            onSubmit = { targetTool, targetSid, note, includeCtx ->
                showHandoverSheet = false
                onHandoverSession(targetTool, targetSid, note, includeCtx)
            },
        )
    }

    maintenanceTarget?.let { version ->
        AgentRestartDialog(
            tool = ToolVisuals.label(tool), version = version,
            running = isRunning,
            onDismiss = { maintenanceTarget = null },
            onConfirm = { maintenanceTarget = null; onRestartAgent(version) },
        )
    }
    if (maintenance.phase.isNotEmpty()) AgentProgressDialog(maintenance.phase)

    if (confirmFork && onFork != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmFork = false },
            title = { Text(tr(R.string.docklet_create_conversation_branch)) },
            text = { Text(if (isRunning) tr(R.string.docklet_wait_for_this_turn_to_finish) else tr(R.string.docklet_the_new_branch_inherits_the_current)) },
            confirmButton = {
                TextButton(enabled = !isRunning, onClick = { confirmFork = false; onFork() }) { Text(tr(R.string.docklet_create_and_open)) }
            },
            dismissButton = { TextButton(onClick = { confirmFork = false }) { Text(tr(R.string.docklet_cancel)) } },
        )
    }
    // RPC 模型目录异步到达。首次加载也打开设置，不向 Agent 发送 /model。
    val activeConfig = sessionConfig ?: if (showSettingsSheet && live && isRpcSession) {
        SessionConfigUi(sessionId = sessionId, isRunning = isRunning)
    } else null
    if (showSettingsSheet && activeConfig != null) {
        SessionSettingsBottomSheet(
            config = activeConfig,
            terminalMode = useImmersiveTerminal,
            maintenance = maintenance.takeIf { live && isRpcSession && !isShellOnly },
            onCheckVersion = onCheckVersion,
            onInstallVersion = { version ->
                showSettingsSheet = false
                maintenanceTarget = version
            },
            requestedUsage = settingsCommand,
            defaultPick = agentDefault,
            defaultBusy = agentDefaultBusy,
            onSaveAgentDefault = onSaveAgentDefault,
            onClearAgentDefault = onClearAgentDefault,
            onSelectModel = onSelectModel,
            onSelectThinking = onSelectThinkingLevel,
            accessTool = tool,
            changingAccess = changingAccess,
            accessBlocked = !live || !isRpcSession || isRunning || pendingRuntimeRequests.isNotEmpty() ||
                optimisticUserMessages.isNotEmpty(),
            onSelectRuntimeMode = onSelectRuntimeMode,
            onCompactContext = if (live) {
                {
                    showSettingsSheet = false
                    onCompactSession("")
                }
            } else {
                null
            },
            isCompacting = isCompacting,
            onRefreshUsage = if (live) {
                { onRefreshSessionConfig(true) }
            } else {
                null
            },
            refreshingUsage = sessionConfigRefreshing,
            onTakeOverAsRpc = if (onTakeOverAsRpc != null && !isRpcSession && !isShellOnly) {
                {
                    showSettingsSheet = false
                    onTakeOverAsRpc()
                }
            } else {
                null
            },
            onOpenTerminalModelPicker = if (!isRpcSession && live && !isShellOnly) {
                {
                    showSettingsSheet = false
                    headerPinned = false
                    headerExpanded = false
                    dismissChatIme()
                    onSetViewMode(SessionViewMode.TERMINAL)
                    onSendInput("/model", true)
                }
            } else {
                null
            },
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showTasks) {
        TaskSheet(tasks, sessionTitle = title, dismiss = {
            if (tasks.active == 0) reviewed = taskStates
            showTasks = false
        }, open = onOpenTask)
    }
    if (showWorkspaceSheet) {
        WorkspaceContextSheet(
            workspaceContext = workspaceContext ?: dev.ddgrcf.sidekick.vm.WorkspaceContextUi(cwd = workspaceCwd),
            loading = workspaceContextLoading,
            initialTab = workspaceSheetInitialTab,
            onRefresh = onRefreshWorkspaceContext,
            onAttachDiffSummary = {
                val snippet = workspaceContext?.diffSummary().orEmpty()
                if (snippet.isNotBlank()) {
                    pendingInsertSnippet = ((pendingInsertSnippet?.first ?: 0) + 1) to snippet
                }
            },
            fileBrowser = fileBrowser,
            fileViewer = fileViewer,
            onOpenFileBrowser = onOpenFileBrowser,
            onToggleDir = onToggleDir,
            onRetryDir = onRetryDir,
            onReloadFileBrowser = onReloadFileBrowser,
            onCollapseLastDir = onCollapseLastDir,
            onOpenFile = onOpenWorkspaceFile,
            onDownloadFile = onDownloadWorkspaceFile,
            fileDownloads = fileDownloads,
            onCancelFileDownload = onCancelWorkspaceDownload,
            onOpenDownloadedFile = onOpenDownloadedFile,
            onMediaSavedToPublic = onMediaSavedToPublic,
            onDismissFileDownloadError = onDismissFileDownloadError,
            onLoadMoreFile = onLoadMoreFile,
            onCloseFileViewer = onCloseFileViewer,
            onDismiss = { showWorkspaceSheet = false },
        )
    } else if (fileViewer.visible) {
        // Also host the file viewer when opened directly from a `file://` link in chat prose,
        // without requiring the user to open the workspace sheet first.
        WorkspaceFileViewerDialog(
            state = fileViewer,
            onClose = onCloseFileViewer,
            onLoadMore = onLoadMoreFile,
            onRetry = { onOpenWorkspaceFile(fileViewer.relPath) },
            onDownloadFull = onDownloadWorkspaceFile,
            downloadState = fileDownloads[fileViewer.relPath] ?: FileDownloadUi(),
            onCancelFileDownload = { onCancelWorkspaceDownload(fileViewer.relPath) },
            onOpenDownloaded = onOpenDownloadedFile,
            onMediaSaved = onMediaSavedToPublic,
            onDismissDownloadError = { onDismissFileDownloadError(fileViewer.relPath) },
        )
    }

    if (showAttachmentsSheet) {
        SessionAttachmentsSheet(
            attachments = sessionAttachments,
            fetchedMediaPaths = fetchedMediaPaths,
            onLocate = { entry ->
                showAttachmentsSheet = false
                val seq = (jumpToAttachmentRequest?.first ?: 0) + 1
                jumpToAttachmentRequest = Triple(seq, entry.turnIndex, entry.media.mediaId)
            },
            onOpenMedia = { media ->
                showAttachmentsSheet = false
                if (documentType(media.name, media.mimeType) != null) onOpenFile(media) else when (media.kind.lowercase()) {
                    "image" -> {
                        onRequestMedia(media)
                        lightboxMedia = media
                    }
                    "video" -> {
                        onRequestMedia(media)
                        videoPlayerMedia = media
                    }
                    "audio" -> {
                        onRequestMedia(media)
                        val seq = (jumpToAttachmentRequest?.first ?: 0) + 1
                        val idx = sessionAttachments.firstOrNull { it.media.mediaId == media.mediaId }?.turnIndex ?: 0
                        jumpToAttachmentRequest = Triple(seq, idx, media.mediaId)
                    }
                    else -> onOpenFile(media)
                }
            },
            onDismiss = { showAttachmentsSheet = false },
        )
    }

    if (btwState.visible) {
        BtwBottomSheet(
            tool = tool,
            state = btwState,
            onDismiss = onDismissBtw,
            onSendQuestion = onSendBtwQuestion,
            onCancelQuery = onCancelBtwQuery,
            onRetryTurn = onRetryBtwTurn,
            onClearQuote = onClearBtwQuote,
            onClearHistory = onClearBtwHistory,
            onCopyText = { txt, label ->
                SidekickHaptics.tick(view)
                clipboard.setText(AnnotatedString(txt))
                notify(tr(R.string.docklet_copied_2, label))
            },
            onInsertToMainComposer = { answer ->
                SidekickHaptics.click(view)
                pendingInsertSnippet = ((pendingInsertSnippet?.first ?: 0) + 1) to answer
                onDismissBtw()
                notify(tr(R.string.docklet_inserted_into_main_input))
            },
        )
    }
}
