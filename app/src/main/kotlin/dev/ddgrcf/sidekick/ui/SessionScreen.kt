package dev.ddgrcf.sidekick.ui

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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import dev.ddgrcf.sidekick.vm.NvimHandoverState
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
fun SessionScreen(
    bridgeId: String,
    sid: String,
    tool: String,
    title: String,
    convId: String,
    structuredHistory: Boolean,
    vm: SessionViewModel,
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
    onOpenSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = context as? Activity
    LaunchedEffect(bridgeId, sid, convId) {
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
    val answeredRuntimeRequestIds by vm.answeredRuntimeRequestIds.collectAsStateWithLifecycle()
    val isRpcSession by vm.isRpcSession.collectAsStateWithLifecycle()
    var showNvimChoice by remember(bridgeId, sid) { mutableStateOf(false) }
    if (showNvimChoice && isRpcSession) {
        AlertDialog(
            onDismissRequest = { showNvimChoice = false },
            title = { Text("在 Neovim 打开") },
            text = { Text("共享查看会保留手机上的任务，可在 Neovim 开启发送。移交到终端会停止手机进程，再从历史恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    showNvimChoice = false
                    vm.openInNvim(stopRemoteRpc = false, onOpenSession = onOpenSession)
                }) { Text("共享查看") }
            },
            dismissButton = {
                TextButton(
                    enabled = sessionConfig?.isRunning != true && pendingRuntimeRequests.isEmpty(),
                    onClick = {
                        showNvimChoice = false
                        vm.openInNvim(stopRemoteRpc = true, onOpenSession = onOpenSession)
                    },
                ) { Text("移交到终端") }
            },
        )
    }
    val historyRecord = if (historyOnly && convId.isNotBlank()) {
        remember(vm, bridgeId, tool, convId) { vm.historyEntry(bridgeId, tool, convId) }
            .collectAsStateWithLifecycle(initialValue = null).value
    } else null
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
        if (historyOnly || sessionClosed || sid.isBlank() || tool.lowercase() !in quotaTools ||
            connState != ConnectionState.CONNECTED || !isRpcSession) return@LaunchedEffect
        sessionOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Entry already requests config. Updated snapshots arrive via config_updated.
            delay(5_000L)
            while (true) {
                vm.refreshCurrentQuota()
                delay(65_000L)
            }
        }
    }
    val previewScope = rememberCoroutineScope()
    val notices = remember(bridgeId, sid) { SessionNotices(previewScope) }
    val markdownLinkHandler = remember(workspaceContext?.cwd, fileBrowser.rootCwd, resumeCwd, notices, sessionOwner, context, sid) {
        MarkdownLinkHandler(
            workspaceCwd = workspaceContext?.cwd.orEmpty().ifBlank { fileBrowser.rootCwd }.ifBlank { resumeCwd },
            onOpenWorkspaceFile = { path ->
                vm.workspaceDownload(path)?.let { req ->
                    previewScope.launch {
                        val local = vm.downloads.openWorkspaceLink(req) ?: return@launch
                        if (!sessionOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
                        val mime = inferMediaMime(req.name, req.mime)
                        val error = if (isApkMedia(mime, req.name)) {
                            openOrInstallMediaUri(context, local, mime, req.name)
                        } else {
                            openWithFallback(context, local, mime, chooseApp = true)
                        }
                        error?.let(notices.show)
                    }
                }
            },
            onNotice = notices.show,
        )
    }
    val turnStartedMs by vm.turnStartedMs.collectAsStateWithLifecycle()
    val lastResumeCommand by vm.lastResumeCommand.collectAsStateWithLifecycle()
    val nvimHandover by vm.nvimHandover.collectAsStateWithLifecycle()
    val smartTitle by vm.smartTitle.collectAsStateWithLifecycle()
    val sessionSummary by vm.sessionSummary.collectAsStateWithLifecycle()
    val summarySheet by vm.summarySheet.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()
    val snackbarAction by vm.snackbarAction.collectAsStateWithLifecycle()
    var pdfAttachment by remember(bridgeId, sid) { mutableStateOf<Pair<File, UiPart.Media>?>(null) }
    var previewHtmlAttachment by remember(bridgeId, sid) { mutableStateOf<Triple<UiPart.Media, String, String>?>(null) }
    var previewTextAttachment by remember(bridgeId, sid) { mutableStateOf<Pair<UiPart.Media, WorkspaceFileViewerUi>?>(null) }

    fun openDownloadedMedia(media: UiPart.Media, file: File) {
        previewScope.launch {
            val ext = media.name.substringAfterLast('.', "").lowercase()
            val mime = media.mimeType.lowercase()
            if (ext == "pdf" || mime.substringBefore(';') == "application/pdf") {
                pdfAttachment = file to media
                return@launch
            }
            val lang = documentType(media.name, media.mimeType)
            if (lang != null) {
                val content = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    if (file.length() in 1..2097152L) runCatching { file.readText() }.getOrNull() else null
                }
                if (!content.isNullOrBlank()) {
                    previewHtmlAttachment = Triple(media, lang, content)
                } else vm.showToast("预览仅支持 2 MiB 以内的非空文档，请下载后查看")
                return@launch
            }
            val isInlineCodeOrText = mime.startsWith("text/") ||
                mime in setOf("application/json", "application/xml") ||
                ext in setOf(
                    "md", "txt", "log", "json", "csv", "xml", "yaml", "yml", "toml", "ini", "conf",
                    "kt", "kts", "java", "go", "py", "ts", "tsx", "js", "jsx", "mjs", "cjs",
                    "lua", "rs", "sh", "zsh", "bash", "c", "h", "cpp", "hpp", "cc",
                    "css", "scss", "sql", "vue", "svelte", "proto", "gradle",
                )
            if (isInlineCodeOrText) {
                val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    if (file.length() in 1..2097152L) runCatching { file.readBytes() }.getOrNull() else null
                }
                if (bytes != null && bytes.isNotEmpty() && bytes.size <= 2 * 1024 * 1024) {
                    previewTextAttachment = media to WorkspaceFileViewerUi(
                        visible = true,
                        relPath = media.name.ifBlank { file.name },
                        loading = false,
                        data = bytes,
                        totalSize = bytes.size.toLong(),
                        eof = true,
                        isBinary = false,
                    )
                    return@launch
                }
            }
            openOrInstallMediaFile(context, file, media.mimeType, media.name)?.let(vm::showToast)
        }
    }

    CompositionLocalProvider(
        LocalDownloads provides sessionDownloads,
        LocalSessionNotices provides notices,
        LocalMarkdownLinkHandler provides markdownLinkHandler,
    ) {
        SessionContent(
            terminalFontId = terminalFontId,
            terminalFontSize = terminalFontSize,
            onTerminalFontSizeChange = vm::setTerminalFontSize,
            sessionId = sid,
            historyOnly = historyOnly,
            live = !historyOnly && !sessionClosed,
            onEnterActive = previewOwner?.takeIf { historyOnly }?.let { owner ->
                { onOpenSession(owner, tool, title, convId, structuredHistory) }
            },
            historyRelation = sourceKind,
            sourceTitle = source?.title ?: sourceId.take(12),
            onViewSource = source?.let { parent -> { onOpenOrigin(parent) } },
            onResumeConversation = if (canResume && (sessionClosed || historyOnly) && activeConvId.isNotBlank() && !activeConvId.startsWith("_pending_")) {
                { vm.resumeConversation { id, cid -> onOpenSession(id, tool, title, cid, structuredHistory) } }
            } else null,
            title = title,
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
            lastResumeCommand = lastResumeCommand,
            nvimHandover = nvimHandover,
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
            onFormatContextInjection = vm::formatContextInjection,
            onOpenInNvim = if (workspaceContext?.nvimConnected == true) {
                { if (isRpcSession) showNvimChoice = true else vm.openInNvim(stopRemoteRpc = false, onOpenSession = onOpenSession) }
            } else {
                null
            },
            fileBrowser = fileBrowser,
            fileViewer = fileViewer,
            onOpenFileBrowser = vm::openFileBrowser,
            onToggleDir = vm::toggleDir,
            onRetryDir = vm::retryDir,
            onReloadFileBrowser = vm::reloadFileBrowser,
            onCollapseLastDir = vm::collapseLastExpanded,
            onOpenWorkspaceFile = vm::openFile,
            onDownloadWorkspaceFile = vm::downloadWorkspaceFile,
            fileDownloads = fileDownloads,
            downloadNotices = sessionDownloads.events,
            onLoadMoreFile = vm::loadMoreFile,
            onCloseFileViewer = vm::closeFileViewer,
            onDismissResumeCommand = vm::clearResumeCommand,
            onTakeOverAsRpc = if (!historyOnly && (!isRpcSession || nvimHandover.active) &&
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
                vm.fetchMediaAndOpen(media) { downloaded -> openDownloadedMedia(media, downloaded) }
            },
            onCancelFileDownload = vm::cancelMediaFetch,
            onDismissMediaDownloadError = vm::dismissMediaDownloadError,
            onMediaSavedToPublic = vm::onMediaSavedToPublic,
            onCancelWorkspaceDownload = vm::cancelFileDownload,
            onDismissFileDownloadError = vm::dismissFileDownloadError,
            onOpenDownloadedFile = vm::openDownloadedFile,
            onHandoverSession = { targetTool, targetSid, note, includeCtx ->
                vm.handover(targetTool, targetSid, note, includeCtx, onOpenSession)
            },
            smartTitle = smartTitle,
            handoverSummary = sessionSummary.ifBlank { summarySheet.state.markdown },
            onOpenSummary = if (structuredHistory) {
                { vm.openCurrentSummary() }
            } else {
                null
            },
            onRegenerateSmartTitle = if (structuredHistory) vm::regenerateSmartTitle else null,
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
        LocalDownloads provides sessionDownloads,
        LocalSessionNotices provides notices,
        LocalMarkdownLinkHandler provides markdownLinkHandler,
    ) {
        ConversationSummarySheet(
            visible = summarySheet.visible,
            tool = tool,
            fallbackTitle = smartTitle.ifBlank { title },
            cwd = summarySheet.cwd,
            state = summarySheet.state,
            showOpenSessionButton = false,
            onDismiss = vm::dismissCurrentSummary,
            onIncrementalUpdate = vm::incrementalUpdateCurrentSummary,
            onRefreshSummary = vm::refreshCurrentSummary,
            onOpenSettings = onOpenSettings,
        )
        pdfAttachment?.let { (file, media) -> PdfPreview(file, media) { pdfAttachment = null } }
        previewHtmlAttachment?.let { (media, lang, code) ->
            val clipboard = LocalClipboardManager.current
            HtmlPreviewDialog(
                lang = lang,
                code = code,
                onCopy = {
                    clipboard.setText(AnnotatedString(code))
                    vm.showToast("已复制源码")
                },
                onDismiss = { previewHtmlAttachment = null },
                attachment = media,
            )
        }
        previewTextAttachment?.let { (media, viewerState) ->
            val req = remember(sessionDownloads, media) { sessionDownloads.request(media) }
            val row = downloadRows.value.find { it.key == req.key }
            WorkspaceFileViewerDialog(
                state = viewerState,
                onClose = { previewTextAttachment = null },
                onLoadMore = {},
                onRetry = {},
                onDownloadFull = { vm.downloads.start(req) },
                onCancelFileDownload = { if (row != null) vm.downloads.remove(row) },
                onOpenDownloaded = vm::openDownloadedFile,
                onMediaSaved = vm::onMediaSavedToPublic,
                onDismissDownloadError = { if (row != null) vm.downloads.remove(row) },
                downloadState = row?.progress ?: FileDownloadUi(),
            )
        }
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
    lastResumeCommand: String? = null,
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
    onFormatContextInjection: (String) -> String = { kind ->
        val wc = workspaceContext
        when (kind) {
            "file" -> if (wc != null && wc.nvimFile.isNotBlank()) {
                if (wc.nvimLine > 0) "@${wc.nvimFile}:${wc.nvimLine} " else "@${wc.nvimFile} "
            } else ""
            "diagnostics" -> if (wc != null && wc.diagnostics.isNotEmpty()) {
                wc.diagnostics.take(8).joinToString("\n") { "- ${it.file}:${it.line}: ${it.message}" } + "\n"
            } else ""
            "git_diff" -> if (wc != null && wc.changedFiles.isNotEmpty()) {
                wc.changedFiles.take(12).joinToString("\n") { "- [${it.status}] ${it.path}" } + "\n"
            } else ""
            else -> ""
        }
    },
    onOpenInNvim: (() -> Unit)? = null,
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
    onDismissResumeCommand: () -> Unit = {},
    nvimHandover: NvimHandoverState = NvimHandoverState(),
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
    smartTitle: String = "",
    handoverSummary: String = "",
    onOpenSummary: (() -> Unit)? = null,
    onRegenerateSmartTitle: (() -> Unit)? = null,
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
    var showOverflow by remember { mutableStateOf(false) }
    var showAttachmentsSheet by rememberSaveable { mutableStateOf(false) }
    var showHandoverSheet by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var maintenanceTarget by remember(sessionId) { mutableStateOf<String?>(null) }
    var settingsCommand by rememberSaveable(sessionId) { mutableStateOf("") }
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
    var jumpToPendingSignal by remember { mutableIntStateOf(0) }
    var jumpToLatest by remember(sessionId) { mutableIntStateOf(0) }
    val topPendingReqId = pendingRuntimeRequests.firstOrNull()?.requestId
    LaunchedEffect(topPendingReqId) {
        if (!topPendingReqId.isNullOrBlank()) {
            SidekickHaptics.click(view)
            jumpToPendingSignal++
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
            if (event == Lifecycle.Event.ON_RESUME) {
                headerExpanded = true
                peekTrigger++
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
    val useImmersiveTerminal = viewMode == SessionViewMode.TERMINAL && !isRpcSession
    Scaffold(
        containerColor = if (useImmersiveTerminal) TerminalCanvasBg else MaterialTheme.colorScheme.background,
        snackbarHost = {
            if (notices == null || notices.windows.isEmpty()) SnackbarHost(snackbarHostState)
        },
        topBar = {
            if (searching) {
                ConversationSearch(
                    turns = turns,
                    target = searchTarget,
                    onTarget = { searchTarget = it },
                    onClose = {
                        dismissChatIme()
                        searching = false
                        searchTarget = null
                    },
                )
            } else SessionAdaptiveHeader(
                tool = tool,
                sessionId = sessionId,
                structuredHistory = structuredHistory,
                expanded = showExpandedHeader,
                showOverflow = showOverflow,
                canHandover = live && (availableTools.isNotEmpty() || otherSessions.isNotEmpty()),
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
                onOpenWorkspaceSheet = if (live) ({
                    val wcNow = workspaceContext
                    val hasGitInfo = wcNow != null && (wcNow.gitBranch.isNotBlank() || wcNow.changedFiles.isNotEmpty() || wcNow.cwd.isNotBlank())
                    workspaceSheetInitialTab = if (!hasGitInfo && wcNow?.nvimConnected == true) "nvim" else "diff"
                    showWorkspaceSheet = true
                    onRefreshWorkspaceContext(true)
                }) else null,
                onOpenOverflow = { showOverflow = true },
                onRestartAgent = if (live && isRpcSession && !isShellOnly) ({ maintenanceTarget = "" }) else null,
                onDismissOverflow = { showOverflow = false },
                attachmentCount = sessionAttachments.size,
                onSearchConversation = if (viewMode == SessionViewMode.CHAT && turns.isNotEmpty()) {
                    { dismissChatIme(); onExpandTranscript(); searching = true }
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
                        { onSendInput("/model", true) }
                    }
                } else {
                    null
                },
                modelPickerLabel = "切换模型",
                onOpenHandover = { showHandoverSheet = true },
                onOpenInNvim = onOpenInNvim,
                onTakeOverAsRpc = if (viewMode == SessionViewMode.TERMINAL && !isShellOnly) {
                    onTakeOverAsRpc ?: { onSetViewMode(SessionViewMode.CHAT) }
                } else {
                    null
                },
                onCopySessionId = {
                    clipboard.setText(AnnotatedString(sessionId))
                    notify("已复制会话 ID")
                },
                onOpenBtw = if (live) ({ onOpenBtw(null, null) }) else null,
                smartTitle = smartTitle,
                onOpenSummary = onOpenSummary,
                viewMode = viewMode,
                isRpcSession = isRpcSession,
                switchingMode = switchingMode,
                darkTerminalStyle = useImmersiveTerminal,
                onToggleViewMode = if (viewMode != SessionViewMode.TERMINAL && live && !isDemo && !isShellOnly) {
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
                        child -> if (sourceTitle.isBlank()) "只读子任务" else "子任务 · $sourceTitle"
                        fork -> if (sourceTitle.isBlank()) "Fork" else "派生自 $sourceTitle"
                        onEnterActive != null -> "会话已恢复"
                        historyOnly && resume == null -> "只读历史"
                        historyOnly -> "历史记录"
                        else -> "会话已关闭"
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
                            switchingMode != null -> "正在恢复…"
                            onEnterActive != null -> "进入会话"
                            resume != null -> "恢复会话"
                            onViewSource != null -> if (fork) "查看来源" else "查看上级会话"
                            else -> "返回"
                        }
                        Text(label)
                    }
                }
            } else if (viewMode != SessionViewMode.TERMINAL) {
            SessionComposer(
                tool = tool,
                draftKey = if (!isDemo && sessionId.isNotBlank()) "$tool::$sessionId" else "",
                isRunning = isRunning,
                isCompacting = isCompacting,
                interruptingTurn = interruptingTurn,
                sessionConfig = sessionConfig,
                pendingRuntimeRequests = pendingRuntimeRequests,
                expandRequestSignal = jumpToPendingSignal,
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
                onOpenSettingsSheet = { command ->
                    settingsCommand = command
                    showSettingsSheet = true
                    onRefreshAgentDefault()
                    if (live) {
                        onRefreshSessionConfig(false)
                    }
                },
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
            if (nvimHandover.active) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nvim_handover_banner"),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (nvimHandover.switching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = nvimHandover.message.ifBlank { "会话已移交至本地 Neovim" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (!nvimHandover.switching) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (nvimHandover.canTakeOverBack && onTakeOverAsRpc != null) {
                                    TextButton(
                                        onClick = onTakeOverAsRpc,
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                    ) {
                                        Text("切换流式")
                                    }
                                }
                                TextButton(
                                    onClick = onBack,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("返回列表")
                                }
                            }
                        }
                        HairlineDivider()
                    }
                }
            }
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
                                text = "已排队：本轮回复结束后自动切入终端",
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
                                Text("取消")
                            }
                        }
                        HairlineDivider()
                    }
                }
            }
            val topPendingReq = pendingRuntimeRequests.firstOrNull()
            if (topPendingReq != null) {
                val pendingBannerText = if (topPendingReq.kind == RuntimeRequestKindUi.APPROVAL) {
                    "待确认审批 · ${topPendingReq.title.ifBlank { "需要你的确认" }}"
                } else {
                    "待回答提问 · ${topPendingReq.title.ifBlank { "等待你的选择" }}"
                }
                Surface(
                    onClick = {
                        jumpToPendingSignal++
                        jumpToLatest++
                    },
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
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
                            Text(
                                text = pendingBannerText,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "前往作答",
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
                    .fillMaxWidth(),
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
                        notify("已复制$label")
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
                    // A live runtime request is answered by the docked card above the composer;
                    // the transcript must not draw a second, unreachable copy of the same question.
                    // A request answered locally stays hidden too, until its tool result arrives or
                    // the optimistic window runs out: otherwise it reappears as unanswered and a
                    // second tap posts the option text as a normal message.
                    answeredByDock = pendingRuntimeRequests.any {
                        it.kind == RuntimeRequestKindUi.USER_INPUT
                    } || answeredRuntimeRequestIds.isNotEmpty(),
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
                    onOpenSummary = onOpenSummary,
                    onRegenerateSmartTitle = onRegenerateSmartTitle,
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
                        onOpenSummary = onOpenSummary,
                        onRegenerateSmartTitle = onRegenerateSmartTitle,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .zIndex(2f),
                    )
                }
            }
        }
    }

    if (!lastResumeCommand.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = onDismissResumeCommand,
            title = { Text("在本地终端接续会话") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "未直接拉起 Neovim 面板，可复制以下命令在本地终端继续当前对话：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        SelectionContainer {
                            Text(
                                text = lastResumeCommand,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(lastResumeCommand))
                        notify("已复制恢复命令")
                        onDismissResumeCommand()
                    },
                ) {
                    Text("复制命令")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissResumeCommand) { Text("关闭") }
            },
        )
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
            sourceTitle = smartTitle.ifBlank { title },
            sourceSummary = handoverSummary,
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

    val activeConfig = sessionConfig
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
            onTakeOverAsRpc = if (onTakeOverAsRpc != null && (!isRpcSession || nvimHandover.active) && !isShellOnly) {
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

    if (showWorkspaceSheet) {
        WorkspaceContextSheet(
            workspaceContext = workspaceContext ?: dev.ddgrcf.sidekick.vm.WorkspaceContextUi(cwd = workspaceCwd),
            loading = workspaceContextLoading,
            initialTab = workspaceSheetInitialTab,
            onRefresh = onRefreshWorkspaceContext,
            onAttachDiffSummary = {
                val snippet = onFormatContextInjection("git_diff")
                if (snippet.isNotBlank()) {
                    pendingInsertSnippet = ((pendingInsertSnippet?.first ?: 0) + 1) to snippet
                }
            },
            onInsertNvimSnippet = { kind ->
                val snippet = onFormatContextInjection(kind)
                if (snippet.isNotBlank()) {
                    pendingInsertSnippet = ((pendingInsertSnippet?.first ?: 0) + 1) to snippet
                }
            },
            onOpenInNvim = onOpenInNvim,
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
                notify("已复制$label")
            },
            onInsertToMainComposer = { answer ->
                SidekickHaptics.click(view)
                pendingInsertSnippet = ((pendingInsertSnippet?.first ?: 0) + 1) to answer
                onDismissBtw()
                notify("已填入主输入框")
            },
        )
    }
}
