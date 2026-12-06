package dev.ddgrcf.sidekick.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.HapticFeedbackConstants
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.sidekick.core.ansi.AnsiLine
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.proto.v1.Key
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.BtwSheetState
import dev.ddgrcf.sidekick.vm.MediaKind
import dev.ddgrcf.sidekick.vm.InteractiveDialogState
import dev.ddgrcf.sidekick.vm.NvimHandoverState
import dev.ddgrcf.sidekick.vm.OptimisticUserMessage
import dev.ddgrcf.sidekick.vm.ModelOptionUi
import dev.ddgrcf.sidekick.vm.PendingAttachment
import dev.ddgrcf.sidekick.vm.QuotedMessage
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeModeUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestKindUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.SessionViewModel
import dev.ddgrcf.sidekick.vm.SlashCommandSuggestion
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import dev.ddgrcf.sidekick.vm.TranscriptLoadState
import dev.ddgrcf.sidekick.vm.WorkspaceFileBrowserUi
import dev.ddgrcf.sidekick.vm.WorkspaceFileSuggestion
import dev.ddgrcf.sidekick.vm.WorkspaceFileViewerUi
import dev.ddgrcf.sidekick.vm.coreBuiltinSlashCommands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Base64
import java.util.Locale
import java.util.UUID

// Execution-pulse silence threshold: past this much time without any session
// event, the work-log summary promotes a "no new events" warning.
private const val SILENCE_WARN_MS = 75_000L

/** After this long with no token the wait label turns into a warning instead of a calm clock. */
private const val STALL_NOTICE_MS = 75_000L

private val COMPOSER_AT_MENTION_REGEX = Regex("(?:^|\\s)@([^\\s]*)$")

private data class ChatListScrollSnap(
    val idx: Int,
    val off: Int,
    val scrolling: Boolean,
    val lastIdx: Int,
    val lastSize: Int,
    val itemCount: Int,
    val gap: Int,
    val atBottom: Boolean,
)

private object SessionDraftCache {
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
    pendingResume: Boolean = false,
    resumeCwd: String = "",
    onOpenSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = context as? Activity
    LaunchedEffect(bridgeId, sid) {
        vm.attach(bridgeId, sid, tool, convId, structuredHistory, pendingResume = pendingResume, resumeCwd = resumeCwd)
    }
    DisposableEffect(bridgeId, sid) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                vm.detach(bridgeId, sid)
            }
        }
    }
    val activeConvId by vm.activeConvId.collectAsStateWithLifecycle()
    val connState by vm.connectionState.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val precomputedTurns by vm.turns.collectAsStateWithLifecycle()
    val precomputedAttachments by vm.sessionAttachments.collectAsStateWithLifecycle()
    val isStreamingActive by vm.isStreamingActive.collectAsStateWithLifecycle()
    val screenLines by vm.screenLines.collectAsStateWithLifecycle()
    val screenRev by vm.screenRevision.collectAsStateWithLifecycle()
    val pendingAttachments by vm.pendingAttachments.collectAsStateWithLifecycle()
    val fetchedMediaPaths by vm.fetchedMediaPaths.collectAsStateWithLifecycle()
    val loadingMediaIds by vm.loadingMediaIds.collectAsStateWithLifecycle()
    val mediaDownloadProgress by vm.mediaDownloadProgress.collectAsStateWithLifecycle()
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
    val sessionConfig by vm.sessionConfig.collectAsStateWithLifecycle()
    val pendingRuntimeRequests by vm.pendingRuntimeRequests.collectAsStateWithLifecycle()
    val answeredRuntimeRequestIds by vm.answeredRuntimeRequestIds.collectAsStateWithLifecycle()
    val isRpcSession by vm.isRpcSession.collectAsStateWithLifecycle()
    val optimisticUserMessages by vm.optimisticUserMessages.collectAsStateWithLifecycle()
    val workspaceContext by vm.workspaceContext.collectAsStateWithLifecycle()
    val workspaceContextLoading by vm.workspaceContextLoading.collectAsStateWithLifecycle()
    val sessionConfigRefreshing by vm.sessionConfigRefreshing.collectAsStateWithLifecycle()
    val interruptingTurn by vm.interruptingTurn.collectAsStateWithLifecycle()
    val fileBrowser by vm.fileBrowser.collectAsStateWithLifecycle()
    val fileViewer by vm.fileViewer.collectAsStateWithLifecycle()
    val markdownLinkHandler = remember(workspaceContext?.cwd, fileBrowser.rootCwd) {
        MarkdownLinkHandler(
            workspaceCwd = workspaceContext?.cwd.orEmpty().ifBlank { fileBrowser.rootCwd },
            onOpenWorkspaceFile = vm::openFile,
        )
    }
    val turnStartedMs by vm.turnStartedMs.collectAsStateWithLifecycle()
    val lastResumeCommand by vm.lastResumeCommand.collectAsStateWithLifecycle()
    val nvimHandover by vm.nvimHandover.collectAsStateWithLifecycle()
    val smartTitle by vm.smartTitle.collectAsStateWithLifecycle()
    val sessionSummary by vm.sessionSummary.collectAsStateWithLifecycle()
    val summarySheet by vm.summarySheet.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()

    CompositionLocalProvider(LocalMarkdownLinkHandler provides markdownLinkHandler) {
        SessionContent(
            sessionId = sid,
            title = title,
            tool = tool,
            convId = convId,
            structuredHistory = structuredHistory,
            isRpcSession = isRpcSession,
            connectionState = connState,
            messages = messages,
            precomputedTurns = precomputedTurns,
            precomputedAttachments = precomputedAttachments,
            syncingHistory = syncingHistory,
            transcriptLoadState = transcriptLoadState,
            loadingOlder = loadingOlder,
            onLoadOlder = vm::loadOlderMessages,
            streamingDraft = if (isStreamingActive) StreamingMessageState(active = true) else StreamingMessageState(),
            streamingDraftFlow = vm.streamingDraft,
            lastEventMsFlow = vm.lastEventMs,
            interactiveDialog = interactiveDialog,
            sessionConfig = sessionConfig,
            pendingRuntimeRequests = pendingRuntimeRequests,
            answeredRuntimeRequestIds = answeredRuntimeRequestIds,
            optimisticUserMessages = optimisticUserMessages,
            workspaceContext = workspaceContext,
            workspaceContextLoading = workspaceContextLoading,
            sessionConfigRefreshing = sessionConfigRefreshing,
            interruptingTurn = interruptingTurn,
            turnStartedMs = turnStartedMs,
            lastEventMs = 0L,
            lastResumeCommand = lastResumeCommand,
            nvimHandover = nvimHandover,
            decodeParts = vm::decodeParts,
            screenLines = screenLines,
            screenRevision = screenRev,
            pendingAttachments = pendingAttachments,
            fetchedMediaPaths = fetchedMediaPaths,
            loadingMediaIds = loadingMediaIds,
            mediaDownloadProgress = mediaDownloadProgress,
            fileSuggestions = fileSuggestions,
            slashCommands = slashCommands,
            availableTools = availableTools,
            otherSessions = otherSessions,
            handoverBusy = handoverBusy,
            toast = toast,
            onClearToast = vm::clearToast,
            onBack = onBack,
            onSendInput = vm::sendWithAttachments,
            onSendKey = vm::sendKey,
            onSendKeys = vm::sendKeys,
            onSelectDialogOption = vm::selectDialogOption,
            onDialogSearch = vm::updateDialogSearch,
            onDismissDialog = vm::dismissDialog,
            onSelectModel = vm::updateModel,
            onSelectThinkingLevel = vm::updateThinkingLevel,
            onSelectRuntimeMode = vm::updateRuntimeMode,
            onRefreshSessionConfig = vm::refreshSessionConfig,
            onRespondApproval = vm::respondApproval,
            onRespondUserInput = vm::respondUserInput,
            onInterruptTurn = vm::interruptTurn,
            onRefreshWorkspaceContext = vm::refreshWorkspaceContext,
            onFormatContextInjection = vm::formatContextInjection,
            onOpenInNvim = { vm.openInNvim(stopRemoteRpc = true, onOpenSession = onOpenSession) },
            fileBrowser = fileBrowser,
            fileViewer = fileViewer,
            onOpenFileBrowser = vm::openFileBrowser,
            onToggleDir = vm::toggleDir,
            onRetryDir = vm::retryDir,
            onReloadFileBrowser = vm::reloadFileBrowser,
            onCollapseLastDir = vm::collapseLastExpanded,
            onOpenWorkspaceFile = vm::openFile,
            onLoadMoreFile = vm::loadMoreFile,
            onCloseFileViewer = vm::closeFileViewer,
            onDismissResumeCommand = vm::clearResumeCommand,
            onTakeOverAsRpc = if ((!isRpcSession || nvimHandover.active) && (activeConvId.isNotBlank() || convId.isNotBlank())) {
                { vm.takeOverAsRpc(onOpenSession) }
            } else {
                null
            },
            onFocusChanged = vm::onFocusChanged,
            onSearchFiles = vm::searchWorkspaceFiles,
            onAddAttachment = vm::addAttachment,
            onRemoveAttachment = vm::removeAttachment,
            onRefreshMessages = vm::refreshMessages,
            onToggleLivePtyStream = vm::setLivePtyStreamEnabled,
            onStopSession = { vm.stopSession(onBack) },
            onRequestMedia = vm::fetchMediaIfNeeded,
            onOpenFile = { media ->
                val cached = fetchedMediaPaths[media.mediaId] ?: vm.cachedMediaPath(media)
                if (cached != null) {
                    openOrInstallMediaFile(context, File(cached), media.mimeType, media.name)?.let(vm::showToast)
                } else {
                    vm.fetchMediaAndOpen(media) { downloaded ->
                        openOrInstallMediaFile(context, downloaded, media.mimeType, media.name)?.let(vm::showToast)
                    }
                }
            },
            onCancelFileDownload = vm::cancelMediaFetch,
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
    CompositionLocalProvider(LocalMarkdownLinkHandler provides markdownLinkHandler) {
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
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SessionContent(
    title: String,
    tool: String,
    structuredHistory: Boolean,
    // Pagination hooks default to "no more history" so previews and demo flows need no wiring.
    loadingOlder: Boolean = false,
    onLoadOlder: () -> Unit = {},
    connectionState: ConnectionState,
    messages: List<MessageEntity>,
    decodeParts: (String) -> List<UiPart>,
    screenLines: List<AnsiLine>,
    screenRevision: Long,
    toast: String?,
    onClearToast: () -> Unit,
    onBack: () -> Unit,
    onSendInput: (String, Boolean) -> Unit,
    onSendKey: (Key) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    sessionId: String = "",
    convId: String = "",
    live: Boolean = true,
    isRpcSession: Boolean = false,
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
    pendingRuntimeRequests: List<RuntimeRequestUi> = emptyList(),
    answeredRuntimeRequestIds: Set<String> = emptySet(),
    optimisticUserMessages: List<OptimisticUserMessage> = emptyList(),
    workspaceContext: dev.ddgrcf.sidekick.vm.WorkspaceContextUi? = null,
    workspaceContextLoading: Boolean = false,
    sessionConfigRefreshing: Boolean = false,
    interruptingTurn: Boolean = false,
    turnStartedMs: Long? = null,
    lastEventMs: Long = 0L,
    lastResumeCommand: String? = null,
    pendingAttachments: List<PendingAttachment> = emptyList(),
    fetchedMediaPaths: Map<String, String> = emptyMap(),
    loadingMediaIds: Set<String> = emptySet(),
    mediaDownloadProgress: Map<String, Pair<Long, Long>> = emptyMap(),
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
    onLoadMoreFile: () -> Unit = {},
    onCloseFileViewer: () -> Unit = {},
    onDismissResumeCommand: () -> Unit = {},
    nvimHandover: NvimHandoverState = NvimHandoverState(),
    onTakeOverAsRpc: (() -> Unit)? = null,
    onSearchFiles: (String) -> Unit = {},
    onAddAttachment: (PendingAttachment) -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onRefreshMessages: () -> Unit = {},
    onToggleLivePtyStream: (Boolean) -> Unit = {},
    onStopSession: () -> Unit = {},
    onRequestMedia: (UiPart.Media) -> Unit = {},
    onOpenFile: (UiPart.Media) -> Unit = {},
    onCancelFileDownload: (String) -> Unit = {},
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
    var headerExpanded by rememberSaveable(sessionId) { mutableStateOf(true) }
    var headerPinned by rememberSaveable(sessionId) { mutableStateOf(false) }
    var peekTrigger by rememberSaveable { mutableIntStateOf(0) }
    var showOverflow by remember { mutableStateOf(false) }
    var showAttachmentsSheet by rememberSaveable { mutableStateOf(false) }
    var confirmStop by rememberSaveable { mutableStateOf(false) }
    var showHandoverSheet by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showWorkspaceSheet by rememberSaveable { mutableStateOf(false) }
    var workspaceSheetInitialTab by rememberSaveable { mutableStateOf("diff") }
    var jumpToAttachmentRequest by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }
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
        stateSaver = Saver<QuotedMessage?, String>(
            save = { q -> q?.let { stateJson.encodeToString(it) } ?: "" },
            restore = { raw -> if (raw.isBlank()) null else runCatching { stateJson.decodeFromString<QuotedMessage>(raw) }.getOrNull() },
        ),
    ) { mutableStateOf<QuotedMessage?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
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

    val isRunning = streamingDraft.active || (sessionConfig?.isRunning == true)
    val imeVisible = WindowInsets.isImeVisible
    val connectionAttention = connectionState != ConnectionState.CONNECTED
    val showExpandedHeader = headerExpanded || headerPinned || connectionAttention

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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SessionAdaptiveHeader(
                tool = tool,
                sessionId = sessionId,
                structuredHistory = structuredHistory,
                expanded = showExpandedHeader,
                showOverflow = showOverflow,
                canHandover = availableTools.isNotEmpty() || otherSessions.isNotEmpty(),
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
                onOpenWorkspaceSheet = {
                    val wcNow = workspaceContext
                    val hasGitInfo = wcNow != null && (wcNow.gitBranch.isNotBlank() || wcNow.changedFiles.isNotEmpty() || wcNow.cwd.isNotBlank())
                    workspaceSheetInitialTab = if (!hasGitInfo && wcNow?.nvimConnected == true) "nvim" else "diff"
                    showWorkspaceSheet = true
                    onRefreshWorkspaceContext(true)
                },
                onOpenOverflow = { showOverflow = true },
                onDismissOverflow = { showOverflow = false },
                attachmentCount = sessionAttachments.size,
                onOpenAttachments = if (structuredHistory) {
                    { showAttachmentsSheet = true }
                } else {
                    null
                },
                onRefreshMessages = onRefreshMessages,
                onOpenModelPicker = if (sessionConfig == null && live && structuredHistory) {
                    if (!isRpcSession && onTakeOverAsRpc != null) {
                        onTakeOverAsRpc
                    } else {
                        { onSendInput("/model", true) }
                    }
                } else {
                    null
                },
                modelPickerLabel = if (sessionConfig == null && !isRpcSession && onTakeOverAsRpc != null) {
                    "切换模型（先原生接管）"
                } else {
                    "切换模型 (/model)"
                },
                onOpenHandover = { showHandoverSheet = true },
                onOpenInNvim = onOpenInNvim,
                onTakeOverAsRpc = onTakeOverAsRpc,
                onCopySessionId = {
                    clipboard.setText(AnnotatedString(sessionId))
                    notify("已复制会话 ID")
                },
                onRequestStopSession = { confirmStop = true },
                onOpenBtw = { onOpenBtw(null, null) },
                smartTitle = smartTitle,
                onOpenSummary = onOpenSummary,
            )
        },
        bottomBar = {
            SessionComposer(
                tool = tool,
                draftKey = if (!isDemo && sessionId.isNotBlank()) "$tool::$sessionId" else "",
                isRunning = isRunning,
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
                slashCommands = slashCommands,
                screenLines = screenLines,
                onPopupVisibleChanged = { hasComposerPopup = it },
                onSearchFiles = onSearchFiles,
                onClearQuote = { quotedMessage = null },
                onAddAttachment = onAddAttachment,
                onRemoveAttachment = onRemoveAttachment,
                onSendInput = onSendInput,
                onSendKey = onSendKey,
                onInterruptTurn = onInterruptTurn,
                onToggleLivePtyStream = onToggleLivePtyStream,
                onOpenSettingsSheet = {
                    showSettingsSheet = true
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
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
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
                                        Text("切回手机接管")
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
            val topPendingReq = pendingRuntimeRequests.firstOrNull()
            if (topPendingReq != null) {
                val pendingBannerText = if (topPendingReq.kind == RuntimeRequestKindUi.APPROVAL) {
                    "待确认审批 · ${topPendingReq.title.ifBlank { "需要你的确认" }}"
                } else {
                    "待回答提问 · ${topPendingReq.title.ifBlank { "等待你的选择" }}"
                }
                Surface(
                    onClick = { jumpToPendingSignal++ },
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
                    .fillMaxWidth()
                    .testTag("session_canvas")
                    .nestedScroll(headerNestedScroll)
                    .pointerInput(Unit) {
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
                    onCopyText = { txt, label ->
                        SidekickHaptics.tick(view)
                        clipboard.setText(AnnotatedString(txt))
                        notify("已复制$label")
                    },
                    onQuoteMessage = { author, excerpt ->
                        SidekickHaptics.tick(view)
                        quotedMessage = QuotedMessage(author, excerpt)
                    },
                    onBtwQuoteMessage = { author, excerpt ->
                        SidekickHaptics.tick(view)
                        onOpenBtw(QuotedMessage(author, excerpt), null)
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
                    scrollToBottomSignal = jumpToPendingSignal,
                    precomputedTurns = turns,
                    jumpToAttachmentRequest = jumpToAttachmentRequest,
                    loadingOlder = loadingOlder,
                    onLoadOlder = onLoadOlder,
                    // A live runtime request is answered by the docked card above the composer;
                    // the transcript must not draw a second, unreachable copy of the same question.
                    // A request answered locally stays hidden too, until its tool result arrives or
                    // the optimistic window runs out: otherwise it reappears as unanswered and a
                    // second tap posts the option text as a normal message.
                    answeredByDock = pendingRuntimeRequests.any {
                        it.kind == RuntimeRequestKindUi.USER_INPUT
                    } || answeredRuntimeRequestIds.isNotEmpty(),
                    onSelectQuestionOption = if (live) {
                        { optionIndex, optionLabel, isSingleSelect ->
                            // A negative index means the reader typed their own answer: send it as
                            // free-form text instead of pretending it matched one of the listed
                            // options, which the agent would otherwise treat as a valid choice.
                            val isCustom = optionIndex < 0
                            if (isRpcSession) {
                                val activeReq = pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.USER_INPUT }
                                if (activeReq != null) {
                                    val q = activeReq.questions.firstOrNull()
                                    val opt = if (isCustom) {
                                        null
                                    } else {
                                        q?.options?.getOrNull(optionIndex)
                                            ?: q?.options?.firstOrNull { it.label == optionLabel }
                                    }
                                    val selectedVal = opt?.id?.ifBlank { opt.label } ?: optionLabel
                                    onRespondUserInput(
                                        activeReq.requestId,
                                        listOf(
                                            RuntimeAnswerInput(
                                                questionId = q?.id ?: activeReq.requestId,
                                                selectedValues = if (isCustom) emptyList() else listOf(selectedVal),
                                                customText = if (isCustom) optionLabel else "",
                                            ),
                                        ),
                                        false,
                                    )
                                } else {
                                    onSendInput(optionLabel, true)
                                }
                            } else if (isCustom) {
                                onSendInput(optionLabel, true)
                            } else if (isSingleSelect) {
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
                    title = title,
                    smartTitle = smartTitle,
                    tool = tool,
                    sessionId = sessionId,
                    connectionState = connectionState,
                    isDemo = isDemo,
                    sessionConfig = sessionConfig,
                    onOpenSummary = onOpenSummary,
                    onRegenerateSmartTitle = onRegenerateSmartTitle,
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                val activeDialog = interactiveDialog
                if (!isRpcSession && activeDialog != null && activeDialog.open) {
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
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("停止当前会话？") },
            text = { Text("停止后远程与本地 mux 会话将被终止。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmStop = false
                        onStopSession()
                    },
                ) {
                    Text("停止会话", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false }) { Text("取消") }
            },
        )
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
        MediaLightboxDialog(
            media = media,
            resolvedPath = fetchedMediaPaths[media.mediaId],
            isLoading = loadingMediaIds.contains(media.mediaId),
            onDismiss = { lightboxMedia = null },
        )
    }

    videoPlayerMedia?.let { media ->
        VideoPlayerDialog(
            media = media,
            resolvedPath = fetchedMediaPaths[media.mediaId],
            isLoading = loadingMediaIds.contains(media.mediaId),
            isDemo = isDemo,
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

    val activeConfig = sessionConfig
    if (showSettingsSheet && activeConfig != null) {
        SessionSettingsBottomSheet(
            config = activeConfig,
            onSelectModel = onSelectModel,
            onSelectThinking = onSelectThinkingLevel,
            onSelectRuntimeMode = onSelectRuntimeMode,
            onCompactContext = if (live) {
                {
                    showSettingsSheet = false
                    onCompactSession("")
                }
            } else {
                null
            },
            onRefreshUsage = if (live) {
                { onRefreshSessionConfig(true) }
            } else {
                null
            },
            refreshingUsage = sessionConfigRefreshing,
            onDismiss = { showSettingsSheet = false },
        )
    }

    val wc = workspaceContext
    if (showWorkspaceSheet && wc != null) {
        WorkspaceContextSheet(
            workspaceContext = wc,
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
            onLoadMoreFile = onLoadMoreFile,
            onCloseFileViewer = onCloseFileViewer,
            onDismiss = { showWorkspaceSheet = false },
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
                when (media.kind.lowercase()) {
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
        )
    }
}

@Composable
private fun SessionAdaptiveHeader(
    tool: String,
    sessionId: String,
    structuredHistory: Boolean,
    expanded: Boolean,
    showOverflow: Boolean,
    canHandover: Boolean = false,
    onToggleExpanded: () -> Unit,
    onBack: () -> Unit,
    workspaceContext: dev.ddgrcf.sidekick.vm.WorkspaceContextUi? = null,
    workspaceContextLoading: Boolean = false,
    turnStartedMs: Long? = null,
    onOpenWorkspaceSheet: (() -> Unit)? = null,
    onOpenOverflow: () -> Unit,
    onDismissOverflow: () -> Unit,
    attachmentCount: Int = 0,
    onOpenAttachments: (() -> Unit)? = null,
    onRefreshMessages: () -> Unit,
    onOpenModelPicker: (() -> Unit)? = null,
    modelPickerLabel: String = "切换模型 (/model)",
    onOpenHandover: () -> Unit = {},
    onOpenInNvim: (() -> Unit)? = null,
    onTakeOverAsRpc: (() -> Unit)? = null,
    onCopySessionId: () -> Unit,
    onRequestStopSession: () -> Unit,
    onOpenBtw: (() -> Unit)? = null,
    smartTitle: String = "",
    onOpenSummary: (() -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            onClickLabel = if (expanded) "收起标题详情" else "展开完整标题",
                            onClick = onToggleExpanded,
                        )
                        .semantics(mergeDescendants = true) {
                            stateDescription = if (expanded) "已展开会话标题" else "已收起会话标题"
                        }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = smartTitle.ifBlank { ToolVisuals.label(tool) },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (onOpenWorkspaceSheet != null) {
                    HeaderWorkspacePill(
                        workspaceContext = workspaceContext,
                        turnStartedMs = turnStartedMs,
                        loading = workspaceContextLoading,
                        onClick = onOpenWorkspaceSheet,
                    )
                }

                Box {
                    IconButton(onClick = onOpenOverflow) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作")
                    }
                    DropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = onDismissOverflow,
                    ) {
                        if (onOpenInNvim != null) {
                            DropdownMenuItem(
                                text = { Text("在 Neovim 打开") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                                onClick = {
                                    onDismissOverflow()
                                    onOpenInNvim()
                                },
                            )
                        }
                        if (onTakeOverAsRpc != null) {
                            DropdownMenuItem(
                                text = { Text("切换原生流式接管") },
                                leadingIcon = { Icon(Icons.Rounded.Sync, contentDescription = null) },
                                onClick = {
                                    onDismissOverflow()
                                    onTakeOverAsRpc()
                                },
                            )
                        }
                        if (canHandover) {
                            DropdownMenuItem(
                                text = { Text("移交给其他 Agent") },
                                leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                                onClick = {
                                    onDismissOverflow()
                                    onOpenHandover()
                                },
                            )
                        }
                        if ((onOpenInNvim != null || onTakeOverAsRpc != null || canHandover) &&
                            (onOpenModelPicker != null || structuredHistory || sessionId.isNotBlank())
                        ) {
                            HairlineDivider()
                        }
                        if (onOpenModelPicker != null) {
                            DropdownMenuItem(
                                text = { Text(modelPickerLabel) },
                                leadingIcon = { Icon(Icons.Rounded.Psychology, contentDescription = null) },
                                onClick = {
                                    onDismissOverflow()
                                    onOpenModelPicker()
                                },
                            )
                        }
                        if (structuredHistory) {
                            if (onOpenBtw != null) {
                                DropdownMenuItem(
                                    text = { Text("旁白追问 (/btw)") },
                                    leadingIcon = { Icon(Icons.Rounded.QuestionAnswer, contentDescription = null) },
                                    onClick = {
                                        onDismissOverflow()
                                        onOpenBtw()
                                    },
                                )
                            }
                            if (onOpenSummary != null) {
                                DropdownMenuItem(
                                    text = { Text("查看对话概要") },
                                    leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                                    onClick = {
                                        onDismissOverflow()
                                        onOpenSummary()
                                    },
                                )
                            }
                            if (onOpenAttachments != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (attachmentCount > 0) "查看会话附件 ($attachmentCount)" else "查看会话附件",
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                                    onClick = {
                                        onDismissOverflow()
                                        onOpenAttachments()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("同步消息历史") },
                                leadingIcon = { Icon(Icons.Rounded.Sync, contentDescription = null) },
                                onClick = {
                                    onDismissOverflow()
                                    onRefreshMessages()
                                },
                            )
                        }
                        if (sessionId.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("复制会话 ID") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                onClick = {
                                    onDismissOverflow()
                                    onCopySessionId()
                                },
                            )
                        }
                        if (structuredHistory || sessionId.isNotBlank()) {
                            HairlineDivider()
                        }
                        DropdownMenuItem(
                            text = { Text("停止会话", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.StopCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                onDismissOverflow()
                                onRequestStopSession()
                            },
                        )
                    }
                }
            }

            HairlineDivider()
        }
    }
}

internal fun compactSessionIdBadge(sessionId: String): String {
    val trimmed = sessionId.trim()
    if (trimmed.isEmpty()) return ""
    val parts = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
    val tail = if (parts.size > 1) parts.last() else trimmed
    return "#${tail.take(6)}"
}

@Composable
private fun SessionTitleDetailsOverlay(
    visible: Boolean,
    title: String,
    smartTitle: String = "",
    tool: String,
    sessionId: String,
    connectionState: ConnectionState,
    isDemo: Boolean,
    sessionConfig: SessionConfigUi? = null,
    onOpenSummary: (() -> Unit)? = null,
    onRegenerateSmartTitle: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val primaryHeading = smartTitle.ifBlank { title }.ifBlank { ToolVisuals.label(tool) }
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(200)) + fadeIn(tween(160)),
        exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
        modifier = modifier,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = primaryHeading,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 4.dp),
                        )
                        if (onOpenSummary != null) {
                            IconButton(
                                onClick = onOpenSummary,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = "查看对话概要",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (onRegenerateSmartTitle != null) {
                            IconButton(
                                onClick = onRegenerateSmartTitle,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "重新提炼标题",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("session_details_meta_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ConnectionStatusPill(
                            state = connectionState,
                            compact = connectionState == ConnectionState.CONNECTED,
                        )
                        val ctxUsage = sessionConfig?.contextUsage
                        if (ctxUsage != null && ctxUsage.percent in 0..100) {
                            val ctxColor = usageSeverityColor(ctxUsage.percent)
                            Text(
                                text = "Ctx ${ctxUsage.percent}%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = if (ctxUsage.percent >= 60) ctxColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        val primaryQuota = sessionConfig?.quota?.windows?.firstOrNull()
                        if (primaryQuota != null) {
                            val qColor = usageSeverityColor(primaryQuota.usedPercent)
                            Text(
                                text = "${primaryQuota.label.ifBlank { "额度" }} 剩${primaryQuota.remainingPercent}%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = if (primaryQuota.usedPercent >= 60) qColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .basicMarquee(iterations = 2, initialDelayMillis = 900),
                            )
                        }
                        val shortSid = remember(sessionId) { compactSessionIdBadge(sessionId) }
                        if (shortSid.isNotEmpty()) {
                            Text(
                                text = shortSid,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        if (isDemo) {
                            DemoTag()
                        }
                    }
                }
                HairlineDivider()
            }
        }
    }
}

@Composable
private fun ScrollToBottomButton(
    onClick: () -> Unit,
    hasLiveActivity: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "scroll_to_bottom_scale",
    )
    val arrowOffsetY by animateDpAsState(
        targetValue = if (pressed) 2.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "scroll_to_bottom_arrow_offset",
    )
    val elevation by animateDpAsState(
        targetValue = if (pressed) 0.dp else 2.dp,
        animationSpec = tween(durationMillis = 90),
        label = "scroll_to_bottom_elevation",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            pressed && hasLiveActivity -> MaterialTheme.colorScheme.primary
            pressed || hasLiveActivity -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 90),
        label = "scroll_to_bottom_container_color",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            pressed && hasLiveActivity -> MaterialTheme.colorScheme.onPrimary
            pressed || hasLiveActivity -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 90),
        label = "scroll_to_bottom_content_color",
    )
    val borderColor by animateColorAsState(
        targetValue = if (pressed || hasLiveActivity) MaterialTheme.colorScheme.primary else extras.hairline,
        animationSpec = tween(durationMillis = 90),
        label = "scroll_to_bottom_border_color",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .testTag("scroll_to_bottom_button")
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = "回到底部",
                onClick = {
                    if (!hapticFiredOnPress) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    hapticFiredOnPress = false
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            shadowElevation = elevation,
            border = BorderStroke(
                width = if (pressed) 1.25.dp else if (hasLiveActivity) 0.75.dp else 0.5.dp,
                color = borderColor,
            ),
            modifier = Modifier
                .size(42.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clip(CircleShape)
                .indication(interactionSource, ripple(bounded = true)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = "回到底部",
                    modifier = Modifier
                        .size(20.dp)
                        .offset(y = arrowOffsetY),
                )
            }
        }
    }
}

/** One row of the chat list: a committed turn or a prompt that is still only local. */
internal sealed interface ChatItem {
    val key: String
    val contentType: String

    data class Turn(val turn: ChatTurn) : ChatItem {
        override val key: String get() = turn.key
        override val contentType: String get() = when (turn) {
            is ChatTurn.User -> "user_turn"
            is ChatTurn.Assistant -> "assistant_turn"
            is ChatTurn.SystemEvent -> "system_event_turn"
        }
    }

    data class Optimistic(val message: OptimisticUserMessage) : ChatItem {
        override val key: String get() = "opt-${message.id}"
        override val contentType: String get() = "opt_user_turn"
    }
}

/**
 * Merges committed turns with prompts that have not reached the bridge yet.
 *
 * An optimistic prompt is anchored on the seq it was queued after, so it stays below every turn that
 * already existed at send time while anything the bridge emits afterwards — including the tail of
 * the turn the user just interjected into — lands underneath it instead of above it.
 */
internal fun buildChatItems(turns: List<ChatTurn>, optimistic: List<OptimisticUserMessage>): List<ChatItem> {
    val out = ArrayList<ChatItem>(turns.size + optimistic.size)
    var oi = 0
    for (turn in turns) {
        // afterSeq == 0 means "nothing cached yet when this was queued" — the anchor is unknown, so
        // it stays at the tail instead of jumping above a transcript that loaded afterwards.
        // The anchor is compared against the turn's *last* seq: an assistant turn keeps its first
        // seq while the agent streams into it, and the prompt that triggered that work belongs
        // above it, not below it.
        while (oi < optimistic.size && optimistic[oi].afterSeq in 1 until turn.lastSeq) {
            out += ChatItem.Optimistic(optimistic[oi])
            oi++
        }
        out += ChatItem.Turn(turn)
    }
    while (oi < optimistic.size) {
        out += ChatItem.Optimistic(optimistic[oi])
        oi++
    }
    return out
}

private suspend fun scrollToListEnd(listState: LazyListState, lastIndex: Int) {
    if (lastIndex < 0) return
    val alreadyVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == lastIndex }
    if (!alreadyVisible) {
        listState.scrollToItem(lastIndex)
    }
    repeat(3) {
        if (!listState.canScrollForward) return
        val updated = listState.layoutInfo
        val lastInfo = updated.visibleItemsInfo.lastOrNull() ?: return
        if (lastInfo.index != lastIndex) {
            listState.scrollToItem(lastIndex)
            return@repeat
        }
        val gap = (lastInfo.offset + lastInfo.size + updated.afterContentPadding) - updated.viewportEndOffset
        if (gap <= 1) return
        listState.scrollBy(gap.toFloat())
    }
}

private suspend fun smoothScrollToListEnd(listState: LazyListState, lastIndex: Int) {
    if (lastIndex < 0) return
    val visibleNow = listState.layoutInfo.visibleItemsInfo.any { it.index == lastIndex }
    if (!visibleNow) {
        val firstVisible = listState.firstVisibleItemIndex
        if (lastIndex - firstVisible > 4) {
            listState.scrollToItem((lastIndex - 3).coerceAtLeast(0))
        }
        listState.animateScrollToItem(lastIndex)
    }
    repeat(3) { pass ->
        if (!listState.canScrollForward) return
        val updated = listState.layoutInfo
        val lastInfo = updated.visibleItemsInfo.lastOrNull() ?: return
        if (lastInfo.index != lastIndex) {
            listState.animateScrollToItem(lastIndex)
            return@repeat
        }
        val gap = (lastInfo.offset + lastInfo.size + updated.afterContentPadding) - updated.viewportEndOffset
        if (gap <= 1) return
        val duration = if (pass == 0) 220 else 140
        listState.animateScrollBy(
            gap.toFloat(),
            animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing),
        )
    }
}

@Composable
private fun ConversationLoadingSkeleton(
    tool: String,
    modifier: Modifier = Modifier,
) {
    val barColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val subtleColor = MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // User prompt placeholder aligned to end
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.62f)
                    .height(38.dp)
                    .background(barColor, RoundedCornerShape(14.dp)),
            )
        }
        // Assistant turn placeholder
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ToolIcon(tool = tool, size = 18.dp, contentDescription = null)
                Box(
                    modifier = Modifier
                        .width(88.dp)
                        .height(12.dp)
                        .background(barColor, RoundedCornerShape(6.dp)),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .height(14.dp)
                    .background(barColor, RoundedCornerShape(6.dp)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(14.dp)
                    .background(subtleColor, RoundedCornerShape(6.dp)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.48f)
                    .height(28.dp)
                    .background(subtleColor, RoundedCornerShape(8.dp)),
            )
        }
        // Second user/assistant pair
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(32.dp)
                    .background(subtleColor, RoundedCornerShape(14.dp)),
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .height(14.dp)
                    .background(barColor, RoundedCornerShape(6.dp)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.58f)
                    .height(14.dp)
                    .background(subtleColor, RoundedCornerShape(6.dp)),
            )
        }
    }
}

@Composable
private fun ChatView(
    tool: String,
    isRpcSession: Boolean = false,
    messages: List<MessageEntity>,
    syncingHistory: Boolean,
    transcriptLoadState: TranscriptLoadState = if (syncingHistory) TranscriptLoadState.SYNCING else TranscriptLoadState.READY,
    optimisticUserMessages: List<OptimisticUserMessage>,
    streamingDraft: StreamingMessageState,
    lastEventMs: Long = 0L,
    decodeParts: (String) -> List<UiPart>,
    fetchedMediaPaths: Map<String, String>,
    mediaDownloadProgress: Map<String, Pair<Long, Long>> = emptyMap(),
    onCopyText: (String, String) -> Unit,
    onQuoteMessage: (String, String) -> Unit,
    onBtwQuoteMessage: (String, String) -> Unit = { author, excerpt -> onQuoteMessage(author, excerpt) },
    onReeditMessage: (String) -> Unit = {},
    onAutoFetchMedia: (UiPart.Media) -> Unit,
    onOpenImage: (UiPart.Media) -> Unit,
    onOpenVideo: (UiPart.Media) -> Unit,
    onOpenFile: (UiPart.Media) -> Unit = {},
    onCancelFileDownload: (String) -> Unit = {},
    onSelectQuestionOption: ((optionIndex: Int, optionLabel: String, isSingleSelect: Boolean) -> Unit)? = null,
    answeredByDock: Boolean = false,
    loadingOlder: Boolean = false,
    onLoadOlder: () -> Unit = {},
    modifier: Modifier = Modifier,
    scrollToBottomSignal: Int = 0,
    precomputedTurns: List<ChatTurn>? = null,
    jumpToAttachmentRequest: Triple<Int, Int, String>? = null,
    streamingDraftFlow: StateFlow<StreamingMessageState>? = null,
    lastEventMsFlow: StateFlow<Long>? = null,
    turnStartedMs: Long? = null,
) {
    val turns = precomputedTurns ?: remember(messages, decodeParts) {
        groupMessagesIntoChatTurns(messages, decodeParts)
    }

    // The live draft is the only source of truth for "is anything streaming". The caller may pass a
    // stub (active only), so every decision below reads this resolved value instead — otherwise the
    // layout decides on empty data while the child renders real data.
    val resolvedDraft = streamingDraftFlow?.collectAsStateWithLifecycle()?.value ?: streamingDraft
    val draftHasContent = resolvedDraft.text.isNotBlank() || resolvedDraft.thinking.isNotBlank()
    // A turn that has emitted nothing but a status must not paint a model header over an empty body:
    // that read as a frozen bubble. A status on its own still counts as the agent telling us what it
    // is doing though, so it renders as the timeline's live status row instead of a header.
    val hasAgentStatus = resolvedDraft.status.isNotBlank()
    val liveStreaming = resolvedDraft.active && (draftHasContent || hasAgentStatus)

    if (turns.isEmpty() && optimisticUserMessages.isEmpty() && !resolvedDraft.active) {
        Box(modifier = modifier.fillMaxSize()) {
            when (transcriptLoadState) {
                TranscriptLoadState.LOADING_CACHE -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.TopCenter),
                    )
                }
                TranscriptLoadState.CONNECTING -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.TopCenter),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ToolIcon(tool = tool, size = 36.dp, contentDescription = null)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "正在连接 ${ToolVisuals.label(tool)} 会话…",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "建立加密通道后将自动同步对话内容",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TranscriptLoadState.SYNCING -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.TopCenter),
                    )
                    ConversationLoadingSkeleton(
                        tool = tool,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    Text(
                        text = "正在同步对话内容…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 24.dp),
                    )
                }
                TranscriptLoadState.READY -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ToolIcon(tool = tool, size = 36.dp, contentDescription = null)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "已连接到 ${ToolVisuals.label(tool)} 会话",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isRpcSession) {
                                "直接发送指令即可开始原生流式对话"
                            } else {
                                "直接发送指令即可开始流式对话，运行中支持随时插队引导"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        return
    }

    val mergeStreamingIntoLastTurn = liveStreaming &&
        optimisticUserMessages.isEmpty() &&
        turns.lastOrNull() is ChatTurn.Assistant
    // Rendering a standalone turn needs real content. A status-only draft belongs to the merged
    // timeline row; painting it as its own header is exactly the empty bubble this avoids.
    val showStandaloneStreaming = resolvedDraft.active && draftHasContent && !mergeStreamingIntoLastTurn
    // Nothing but a status is available and no existing turn can host it, so the wait would render
    // as literally nothing. This line is the only thing on screen until the first token arrives.
    val isWaitingForFirstToken = resolvedDraft.active && !draftHasContent && !mergeStreamingIntoLastTurn
    val showAwaitingLine = isWaitingForFirstToken && !showStandaloneStreaming
    // One ordered list for turns and optimistic prompts. They used to be two separate `items()`
    // blocks, so anything the bridge committed while the prompt was still bouncing through the
    // relay landed above the bubble the user just sent. Optimistic prompts anchor on the seq they
    // were queued after instead, which keeps them at the bottom of the transcript.
    val chatItems = remember(turns, optimisticUserMessages) { buildChatItems(turns, optimisticUserMessages) }
    val totalItems = chatItems.size + (if (showStandaloneStreaming) 1 else 0) + (if (showAwaitingLine) 1 else 0)

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (totalItems - 1).coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = if (totalItems > 0) 1_000_000 else 0,
    )
    val scope = rememberCoroutineScope()
    var followBottom by remember { mutableStateOf(true) }
    var initialBottomAnchored by remember { mutableStateOf(false) }
    val showJumpToBottom by remember {
        derivedStateOf { !followBottom && listState.canScrollForward }
    }
    var programmaticScrolling by remember { mutableStateOf(false) }
    var programmaticScrollJob by remember { mutableStateOf<Job?>(null) }

    fun bottomGapPx(): Int {
        val info = listState.layoutInfo
        if (info.totalItemsCount <= 0) return 0
        val last = info.visibleItemsInfo.lastOrNull() ?: return 0
        if (last.index < info.totalItemsCount - 1) return Int.MAX_VALUE
        return ((last.offset + last.size + info.afterContentPadding) - info.viewportEndOffset).coerceAtLeast(0)
    }

    fun isAtBottomPx(): Boolean = bottomGapPx() <= 48

    val lastTurnGrowthKey = remember(turns) {
        when (val last = turns.lastOrNull()) {
            is ChatTurn.Assistant -> {
                val timelineChars = last.timeline.sumOf { step ->
                    when (step) {
                        is TurnWorkStep.Prose -> step.text.length
                        is TurnWorkStep.Thinking -> step.text.length
                        is TurnWorkStep.Note -> step.text.length
                        is TurnWorkStep.Activity -> step.activity.detailOutput.length +
                            step.activity.detailDiff.length +
                            step.activity.statusLabel.length +
                            if (step.activity.isRunning) 1 else 0
                        is TurnWorkStep.Question -> step.prompt.question.length +
                            if (step.prompt.answered) 1 else 0
                        is TurnWorkStep.Media -> 1
                    }
                }
                Triple(
                    last.key,
                    last.timeline.size * 31 + last.activities.size * 7 + last.mediaParts.size + last.questions.size,
                    timelineChars + last.textBlocks.sumOf { it.length } + last.thinkingBlocks.sumOf { it.length },
                )
            }
            is ChatTurn.User -> Triple(
                last.key,
                last.mediaParts.size,
                last.textParts.sumOf { it.text.length },
            )
            is ChatTurn.SystemEvent -> Triple(
                last.key,
                last.kind,
                last.detail,
            )
            null -> null
        }
    }
    val isStreamingActive by rememberUpdatedState(liveStreaming)

    LaunchedEffect(listState) {
        val initialInfo = listState.layoutInfo
        val initialFirst = initialInfo.visibleItemsInfo.firstOrNull()
        val initialLast = initialInfo.visibleItemsInfo.lastOrNull()
        var prevIndex = initialFirst?.index ?: listState.firstVisibleItemIndex
        var prevOffset = initialFirst?.let { -it.offset } ?: listState.firstVisibleItemScrollOffset
        var prevLastIdx = initialLast?.index ?: -1
        var prevLastSize = initialLast?.size ?: 0
        snapshotFlow {
            val info = listState.layoutInfo
            val firstVisible = info.visibleItemsInfo.firstOrNull()
            val idx = firstVisible?.index ?: listState.firstVisibleItemIndex
            val off = firstVisible?.let { -it.offset } ?: listState.firstVisibleItemScrollOffset
            val scrolling = listState.isScrollInProgress
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            val lastIdx = lastVisible?.index ?: -1
            val lastSize = lastVisible?.size ?: 0
            val itemCount = info.totalItemsCount
            val gap = bottomGapPx()
            val atBottom = gap <= 48
            ChatListScrollSnap(idx, off, scrolling, lastIdx, lastSize, itemCount, gap, atBottom)
        }.collect { snap ->
            val idx = snap.idx
            val off = snap.off
            val scrolling = snap.scrolling
            val lastIdx = snap.lastIdx
            val lastSize = snap.lastSize
            val itemCount = snap.itemCount
            val gap = snap.gap
            val atBottom = snap.atBottom
            val scrolledUp = idx < prevIndex || (idx == prevIndex && off < prevOffset - 4)
            val lastItemGrew = itemCount > 0 && lastIdx == itemCount - 1 && prevLastIdx == itemCount - 1 && lastSize > prevLastSize
            prevIndex = idx
            prevOffset = off
            prevLastIdx = lastIdx
            prevLastSize = lastSize
            if (programmaticScrolling) return@collect

            if ((scrolling || scrolledUp) && !atBottom) {
                initialBottomAnchored = true
                followBottom = false
                return@collect
            }
            if (!scrolling && atBottom) {
                followBottom = true
            }
            if (isStreamingActive && followBottom && !scrolling && !scrolledUp && lastItemGrew && gap > 2) {
                programmaticScrolling = true
                try {
                    scrollToListEnd(listState, itemCount - 1)
                    withFrameNanos {}
                    val latestInfo = listState.layoutInfo
                    val latestFirst = latestInfo.visibleItemsInfo.firstOrNull()
                    val latestLast = latestInfo.visibleItemsInfo.lastOrNull()
                    prevIndex = latestFirst?.index ?: listState.firstVisibleItemIndex
                    prevOffset = latestFirst?.let { -it.offset } ?: listState.firstVisibleItemScrollOffset
                    prevLastIdx = latestLast?.index ?: -1
                    prevLastSize = latestLast?.size ?: 0
                } finally {
                    programmaticScrolling = false
                }
            }
        }
    }

    // Auto-follow newly added items or in-turn content growth while anchored at bottom,
    // and force-jump when the user submits a new prompt even if they had scrolled up earlier.
    val currentTailKey = chatItems.lastOrNull()?.key
    var lastTailKey by remember { mutableStateOf(currentTailKey) }
    LaunchedEffect(
        totalItems,
        lastTurnGrowthKey,
        resolvedDraft.active,
        resolvedDraft.status,
        resolvedDraft.text.length / 40 + resolvedDraft.thinking.length / 80,
    ) {
        if (totalItems <= 0) return@LaunchedEffect
        val tailChanged = currentTailKey != null && currentTailKey != lastTailKey
        lastTailKey = currentTailKey
        val appendedUserTurn = tailChanged && when (val tail = chatItems.lastOrNull()) {
            is ChatItem.Optimistic -> true
            is ChatItem.Turn -> tail.turn is ChatTurn.User
            null -> false
        }
        if (appendedUserTurn) {
            programmaticScrollJob?.cancel()
            followBottom = true
        }
        if (appendedUserTurn || (followBottom && !listState.isScrollInProgress)) {
            programmaticScrolling = true
            try {
                scrollToListEnd(listState, totalItems - 1)
                withFrameNanos {}
                if (followBottom && !listState.isScrollInProgress && bottomGapPx() > 2) {
                    scrollToListEnd(listState, totalItems - 1)
                    withFrameNanos {}
                }
            } finally {
                initialBottomAnchored = true
                programmaticScrolling = false
            }
        } else {
            initialBottomAnchored = true
        }
    }

    // Backfill: reaching the top of the cached window asks for the previous page. Without this the
    // screen could only ever show the newest page fetched on attach. Gate behind initial bottom
    // anchoring so large transcripts never trigger an extra prepend while settling to the tail.
    val currentLoadingOlder by rememberUpdatedState(loadingOlder)
    val currentOnLoadOlder by rememberUpdatedState(onLoadOlder)
    LaunchedEffect(listState) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                initialBottomAnchored && !programmaticScrolling && !followBottom,
                currentLoadingOlder,
            )
        }.collect { (first, canTriggerBackfill, isLoading) ->
            if (canTriggerBackfill && first <= 1 && !isLoading) {
                currentOnLoadOlder()
            }
        }
    }

    LaunchedEffect(scrollToBottomSignal) {
        if (scrollToBottomSignal > 0 && totalItems > 0) {
            programmaticScrollJob?.cancel()
            followBottom = true
            programmaticScrolling = true
            try {
                scrollToListEnd(listState, totalItems - 1)
                withFrameNanos {}
            } finally {
                programmaticScrolling = false
            }
        }
    }

    var highlightedMediaId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(jumpToAttachmentRequest) {
        val req = jumpToAttachmentRequest ?: return@LaunchedEffect
        val (_, turnIndex, mediaId) = req
        if (turns.isEmpty()) return@LaunchedEffect
        followBottom = false
        val turn = turns.getOrNull(turnIndex.coerceIn(0, turns.lastIndex)) ?: return@LaunchedEffect
        val targetIndex = chatItems.indexOfFirst { it.key == turn.key }.takeIf { it >= 0 }
            ?: turnIndex.coerceIn(0, chatItems.lastIndex)
        listState.animateScrollToItem(targetIndex)
        if (mediaId.isNotBlank()) {
            highlightedMediaId = mediaId
            delay(2_000L)
            if (highlightedMediaId == mediaId) {
                highlightedMediaId = null
            }
        }
    }

    var bubbleMenuText by remember { mutableStateOf<String?>(null) }
    val workLogCommands = remember { mutableStateMapOf<String, Pair<Int, Boolean>>() }
    var workLogCommandSeq by remember { mutableIntStateOf(0) }
    val chainCollapsedByTurn = remember { mutableStateMapOf<String, Boolean>() }
    var collapseAllSignal by remember { mutableIntStateOf(0) }
    var assistantMenuTarget by remember { mutableStateOf<AssistantTurnMenuTarget?>(null) }
    val anyAssistantHasWorkLog = remember(turns, mergeStreamingIntoLastTurn, resolvedDraft.thinking) {
        turns.any { t ->
            t is ChatTurn.Assistant && (
                t.timeline.isNotEmpty() ||
                    t.thinkingBlocks.isNotEmpty() ||
                    t.activities.isNotEmpty()
                )
        } || (mergeStreamingIntoLastTurn && resolvedDraft.thinking.isNotBlank())
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (syncingHistory) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("chat_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                itemsIndexed(
                    chatItems,
                    key = { _, item -> item.key },
                    contentType = { _, item -> item.contentType },
                ) { _, item ->
                    when (item) {
                        is ChatItem.Turn -> {
                            val turn = item.turn
                            val isLastTurn = turn === turns.lastOrNull()
                            when (turn) {
                                is ChatTurn.User -> UserPromptTurn(
                                    parts = turn.textParts + turn.mediaParts,
                                    fetchedMediaPaths = fetchedMediaPaths,
                                    mediaDownloadProgress = mediaDownloadProgress,
                                    highlightedMediaId = highlightedMediaId,
                                    onLongPressText = { text -> bubbleMenuText = text },
                                    onAutoFetchMedia = onAutoFetchMedia,
                                    onOpenImage = onOpenImage,
                                    onOpenVideo = onOpenVideo,
                                    onOpenFile = onOpenFile,
                                    onCancelFileDownload = onCancelFileDownload,
                                )
                                is ChatTurn.Assistant -> {
                                    val attachLiveFlows = mergeStreamingIntoLastTurn && isLastTurn
                                    ModernAssistantTurn(
                                        tool = tool,
                                        turn = turn,
                                        liveDraft = if (attachLiveFlows && streamingDraftFlow == null) streamingDraft else null,
                                        lastEventMs = if (attachLiveFlows && lastEventMsFlow == null) lastEventMs else 0L,
                                        liveDraftFlow = if (attachLiveFlows) streamingDraftFlow else null,
                                        lastEventMsFlow = if (attachLiveFlows) lastEventMsFlow else null,
                                        turnWorkLogCommand = workLogCommands[turn.key],
                                        chainCollapsedOverride = chainCollapsedByTurn[turn.key] == true,
                                        collapseAllSignal = collapseAllSignal,
                                        onChainCollapsedChange = { collapsed ->
                                            chainCollapsedByTurn[turn.key] = collapsed
                                            if (!collapsed && workLogCommands[turn.key]?.second == false) {
                                                workLogCommands.remove(turn.key)
                                            }
                                        },
                                        onLongPressTurn = { target -> assistantMenuTarget = target },
                                        fetchedMediaPaths = fetchedMediaPaths,
                                        mediaDownloadProgress = mediaDownloadProgress,
                                        highlightedMediaId = highlightedMediaId,
                                        onCopyText = onCopyText,
                                        onQuote = { author, excerpt -> onQuoteMessage(author, excerpt) },
                                        onAutoFetchMedia = onAutoFetchMedia,
                                        onOpenImage = onOpenImage,
                                        onOpenVideo = onOpenVideo,
                                        onOpenFile = onOpenFile,
                                        onCancelFileDownload = onCancelFileDownload,
                                        onSelectQuestionOption = onSelectQuestionOption,
                                        answeredByDock = answeredByDock,
                                        turnStartedMs = turnStartedMs,
                                    )
                                }
                                is ChatTurn.SystemEvent -> SystemEventDividerRow(turn = turn)
                            }
                        }
                        is ChatItem.Optimistic -> {
                            UserPromptTurn(
                                parts = listOf(UiPart.Text(item.message.text)),
                                fetchedMediaPaths = fetchedMediaPaths,
                                mediaDownloadProgress = mediaDownloadProgress,
                                onLongPressText = { text -> bubbleMenuText = text },
                                onAutoFetchMedia = onAutoFetchMedia,
                                onOpenImage = onOpenImage,
                                onOpenVideo = onOpenVideo,
                                onOpenFile = onOpenFile,
                                onCancelFileDownload = onCancelFileDownload,
                            )
                        }
                    }
                }
                if (showStandaloneStreaming) {
                    item(key = "streaming-assistant-draft", contentType = "streaming_turn") {
                        StreamingAssistantTurn(
                            tool = tool,
                            draft = streamingDraft,
                            draftFlow = streamingDraftFlow,
                            startedMs = turnStartedMs ?: 0L,
                            onCopyText = onCopyText,
                        )
                    }
                }
                // Placeholder so the wait never looks dead. It carries no model name and no spinner:
                // the previous empty header was read as a frozen bubble, which is what this replaces.
                if (showAwaitingLine) {
                    item(key = "awaiting-model", contentType = "awaiting_turn") {
                        AwaitingModelLine(
                            startedMs = turnStartedMs ?: 0L,
                            status = resolvedDraft.status,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showJumpToBottom && totalItems > 0,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.85f, animationSpec = tween(180)),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.85f, animationSpec = tween(160)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
        ) {
            ScrollToBottomButton(
                hasLiveActivity = liveStreaming,
                onClick = {
                    programmaticScrollJob?.cancel()
                    followBottom = true
                    programmaticScrollJob = scope.launch {
                        programmaticScrolling = true
                        try {
                            smoothScrollToListEnd(listState, totalItems - 1)
                            withFrameNanos {}
                        } finally {
                            programmaticScrolling = false
                        }
                    }
                },
            )
        }
    }

    bubbleMenuText?.let { targetText ->
        val actions = listOf(
            Triple(Icons.Rounded.ContentCopy, "复制消息") {
                bubbleMenuText = null
                onCopyText(targetText, "消息")
            },
            Triple(Icons.Rounded.FormatQuote, "引用回复") {
                bubbleMenuText = null
                onQuoteMessage("你", summarizeExcerpt(targetText))
            },
            Triple(Icons.Rounded.Edit, "填入输入框重编") {
                bubbleMenuText = null
                onReeditMessage(targetText)
            },
            Triple(Icons.Rounded.QuestionAnswer, "旁白追问 (/btw)") {
                bubbleMenuText = null
                onBtwQuoteMessage("你", summarizeExcerpt(targetText))
            },
        )
        ChatTurnActionSheet(
            headerText = summarizeExcerpt(targetText),
            actions = actions,
            onDismiss = { bubbleMenuText = null },
        )
    }

    assistantMenuTarget?.let { target ->
        val actions = buildList<Triple<ImageVector, String, () -> Unit>> {
            if (target.hasWorkLog) {
                if (!target.workLogExpanded || target.chainCollapsed) {
                    add(
                        Triple(Icons.Rounded.UnfoldMore, "展开当前调用链路") {
                            assistantMenuTarget = null
                            workLogCommandSeq++
                            workLogCommands[target.turnKey] = workLogCommandSeq to true
                            chainCollapsedByTurn[target.turnKey] = false
                        },
                    )
                }
                if (target.workLogExpanded || !target.chainCollapsed) {
                    add(
                        Triple(Icons.Rounded.UnfoldLess, "收拢当前调用链路") {
                            assistantMenuTarget = null
                            workLogCommandSeq++
                            workLogCommands[target.turnKey] = workLogCommandSeq to false
                            chainCollapsedByTurn[target.turnKey] = true
                        },
                    )
                }
            }
            if (anyAssistantHasWorkLog) {
                add(
                    Triple(Icons.Rounded.ExpandLess, "收拢全部调用链路") {
                        assistantMenuTarget = null
                        workLogCommandSeq++
                        turns.filterIsInstance<ChatTurn.Assistant>().forEach { t ->
                            workLogCommands[t.key] = workLogCommandSeq to false
                            chainCollapsedByTurn[t.key] = true
                        }
                        collapseAllSignal++
                    },
                )
            }
            if (target.plainText.isNotBlank()) {
                add(
                    Triple(Icons.Rounded.ContentCopy, "复制回复") {
                        assistantMenuTarget = null
                        onCopyText(target.plainText, "回复")
                    },
                )
                add(
                    Triple(Icons.Rounded.FormatQuote, "引用回复") {
                        assistantMenuTarget = null
                        onQuoteMessage(target.authorLabel, summarizeExcerpt(target.plainText))
                    },
                )
                add(
                    Triple(Icons.Rounded.QuestionAnswer, "旁白追问 (/btw)") {
                        assistantMenuTarget = null
                        onBtwQuoteMessage(target.authorLabel, summarizeExcerpt(target.plainText))
                    },
                )
            }
        }
        if (actions.isNotEmpty()) {
            val previewHeader = if (target.plainText.isNotBlank()) {
                "${target.authorLabel} · ${summarizeExcerpt(target.plainText)}"
            } else {
                target.authorLabel
            }
            ChatTurnActionSheet(
                headerText = previewHeader,
                actions = actions,
                onDismiss = { assistantMenuTarget = null },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTurnActionSheet(
    headerText: String,
    actions: List<Triple<ImageVector, String, () -> Unit>>,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Text(
                text = headerText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            actions.forEach { (icon, label, action) ->
                HairlineDivider()
                Surface(
                    onClick = action,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

private data class AssistantTurnMenuTarget(
    val turnKey: String,
    val authorLabel: String,
    val plainText: String,
    val hasWorkLog: Boolean,
    val workLogExpanded: Boolean,
    val chainCollapsed: Boolean = false,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ModernAssistantTurn(
    tool: String,
    turn: ChatTurn.Assistant,
    liveDraft: StreamingMessageState? = null,
    lastEventMs: Long = 0L,
    liveDraftFlow: StateFlow<StreamingMessageState>? = null,
    lastEventMsFlow: StateFlow<Long>? = null,
    turnWorkLogCommand: Pair<Int, Boolean>? = null,
    chainCollapsedOverride: Boolean = false,
    collapseAllSignal: Int = 0,
    onChainCollapsedChange: (Boolean) -> Unit = {},
    onLongPressTurn: (AssistantTurnMenuTarget) -> Unit = {},
    fetchedMediaPaths: Map<String, String>,
    mediaDownloadProgress: Map<String, Pair<Long, Long>> = emptyMap(),
    highlightedMediaId: String? = null,
    onCopyText: (String, String) -> Unit,
    onQuote: (String, String) -> Unit,
    onAutoFetchMedia: (UiPart.Media) -> Unit,
    onOpenImage: (UiPart.Media) -> Unit,
    onOpenVideo: (UiPart.Media) -> Unit,
    onOpenFile: (UiPart.Media) -> Unit = {},
    onCancelFileDownload: (String) -> Unit = {},
    onSelectQuestionOption: ((optionIndex: Int, optionLabel: String, isSingleSelect: Boolean) -> Unit)? = null,
    answeredByDock: Boolean = false,
    turnStartedMs: Long? = null,
) {
    val flowDraft = liveDraftFlow?.collectAsStateWithLifecycle()?.value
    val activeDraft = flowDraft ?: liveDraft
    val effectiveLastEventMs = lastEventMsFlow?.collectAsStateWithLifecycle()?.value ?: lastEventMs
    val haptic = LocalHapticFeedback.current
    val plainText = remember(turn.textBlocks) { turn.textBlocks.joinToString("\n\n") }
    val authorLabel = turn.model?.takeIf { it.isNotBlank() }
        ?: activeDraft?.model?.takeIf { it.isNotBlank() }
        ?: ToolVisuals.label(tool)
    val liveText = remember(activeDraft?.text) {
        sanitizeStreamingDraftText(activeDraft?.text.orEmpty())
    }
    // Only agent-reported statuses (e.g. context compaction) are shown next to
    // the model's loading spinner — synthetic "thinking/generating" labels are
    // pure noise the spinner already covers.
    val liveStatus = activeDraft?.status.orEmpty()
    // Prose now lives inside `timeline` (TurnWorkStep.Prose), so the work-log card no longer
    // needs to be told about it separately — see ChatTurnTranslator.flushAssistant.
    val hasVisibleQuestions = turn.questions.any { it.answered || !answeredByDock }
    val hasTimelineMedia = turn.timeline.any { it is TurnWorkStep.Media }
    val hasWorkLog = turn.timeline.any { it !is TurnWorkStep.Prose && it !is TurnWorkStep.Question } ||
        hasVisibleQuestions ||
        turn.thinkingBlocks.isNotEmpty() ||
        turn.activities.isNotEmpty() ||
        !activeDraft?.thinking.isNullOrBlank()
    // The work log starts collapsed: a finished turn should read as prose, not as a wall of tool
    // rows. A running turn keeps its activity visible so the live step is never hidden behind a
    // disclosure the reader has to hunt for.
    val isWorkLogRunning = (activeDraft?.active == true) || remember(turn.activities) {
        turn.activities.any { it.isRunning }
    }
    val workLogExpanded = !chainCollapsedOverride && isWorkLogRunning
    val triggerLongPress: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onLongPressTurn(
            AssistantTurnMenuTarget(
                turnKey = turn.key,
                authorLabel = authorLabel,
                plainText = plainText,
                hasWorkLog = hasWorkLog,
                workLogExpanded = workLogExpanded,
                chainCollapsed = chainCollapsedOverride,
            ),
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(
                    onClick = {},
                    onLongClick = triggerLongPress,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolIcon(tool = tool, size = 22.dp, contentDescription = null)
            Text(
                text = authorLabel,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (activeDraft != null && activeDraft.active) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.8.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                val waitingForFirstToken = liveText.isBlank() && activeDraft.thinking.isBlank()
                var waitNowMs by remember(activeDraft.active) { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(activeDraft.active, waitingForFirstToken) {
                    if (waitingForFirstToken) {
                        while (true) {
                            waitNowMs = System.currentTimeMillis()
                            delay(500L)
                        }
                    }
                }
                val elapsed = if (turnStartedMs != null && turnStartedMs > 0L) {
                    (waitNowMs - turnStartedMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                val label = buildString {
                    if (liveStatus.isNotBlank()) append(liveStatus)
                    else if (waitingForFirstToken) append("等待模型响应")
                    if (elapsed >= 1000L) {
                        append(" · ")
                        append(formatPulseDuration(elapsed))
                    }
                }
                if (label.isNotBlank()) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (elapsed > STALL_NOTICE_MS) {
                            SidekickThemeExtras.colors.warning
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (hasWorkLog) {
            AssistantTimeline(
                steps = turn.timeline,
                liveDraft = activeDraft,
                lastEventMs = effectiveLastEventMs,
                collapseAllSignal = collapseAllSignal,
                turnWorkLogCommand = turnWorkLogCommand,
                onChainCollapsedChange = onChainCollapsedChange,
                onCopyText = onCopyText,
                onLongPress = { expanded, collapsed ->
                    // Report live expansion and collapse state so the menu offers matching actions.
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPressTurn(
                        AssistantTurnMenuTarget(
                            turnKey = turn.key,
                            authorLabel = authorLabel,
                            plainText = plainText,
                            hasWorkLog = hasWorkLog,
                            workLogExpanded = expanded,
                            chainCollapsed = collapsed,
                        ),
                    )
                },
                answeredByDock = answeredByDock,
                renderUnansweredQuestion = { prompt ->
                    InteractiveQuestionCard(
                        prompt = prompt,
                        canSelect = !prompt.answered && onSelectQuestionOption != null,
                        onSelectOption = { idx, opt ->
                            onSelectQuestionOption?.invoke(idx, opt.label, turn.questions.size == 1 && !prompt.multiSelect)
                        },
                    )
                },
                renderMedia = { media ->
                    val isHighlighted = highlightedMediaId != null && highlightedMediaId == media.mediaId
                    Box(
                        modifier = if (isHighlighted) {
                            Modifier
                                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                                .padding(2.dp)
                        } else {
                            Modifier
                        },
                    ) {
                        MediaPartCard(
                            media = media,
                            resolvedPath = fetchedMediaPaths[media.mediaId],
                            downloadProgress = mediaDownloadProgress[media.mediaId],
                            onAutoFetch = { onAutoFetchMedia(media) },
                            onOpenImage = { onOpenImage(media) },
                            onOpenVideo = { onOpenVideo(media) },
                            onOpenFile = { onOpenFile(media) },
                            onCancelFileDownload = { onCancelFileDownload(media.mediaId) },
                        )
                    }
                },
            )
        }

        if (!hasWorkLog && turn.textBlocks.isNotEmpty()) {
            // A plain answer with no tool activity: one Markdown pass over the whole reply so a
            // code fence split across text parts cannot break in half.
            val mergedMd = remember(turn.textBlocks) { turn.textBlocks.joinToString("\n\n") }
            val btwAside = remember(mergedMd) { parseBtwAsideMessage(mergedMd) }
            if (btwAside != null) {
                BtwAsideCard(
                    question = btwAside.first,
                    answer = btwAside.second,
                    onCopyCode = { code -> onCopyText(code, "代码") },
                )
            } else {
                MarkdownContent(
                    md = mergedMd,
                    textColor = MaterialTheme.colorScheme.onBackground,
                    onCopyCode = { code -> onCopyText(code, "代码") },
                )
            }
        }

        if (activeDraft != null && activeDraft.active && liveText.isNotBlank() && liveText != plainText) {
            val renderedMd = remember(liveText) { "${liveText.trimEnd('\n')} ▍" }
            MarkdownContent(
                md = renderedMd,
                textColor = MaterialTheme.colorScheme.onBackground,
                onCopyCode = { code -> onCopyText(code, "代码") },
            )
        }

        // Fallback for synthetic ChatTurn.Assistant instances whose timeline omitted Question steps.
        if (turn.questions.isNotEmpty() && turn.timeline.none { it is TurnWorkStep.Question }) {
            turn.questions
                .filter { !answeredByDock }
                .forEach { prompt ->
                    InteractiveQuestionCard(
                        prompt = prompt,
                        canSelect = !prompt.answered && onSelectQuestionOption != null,
                        onSelectOption = { idx, opt ->
                            onSelectQuestionOption?.invoke(idx, opt.label, turn.questions.size == 1 && !prompt.multiSelect)
                        },
                    )
                }
        }

        if (!hasTimelineMedia) {
            turn.mediaParts.forEach { media ->
                val isHighlighted = highlightedMediaId != null && highlightedMediaId == media.mediaId
                Box(
                    modifier = if (isHighlighted) {
                        Modifier
                            .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                            .padding(2.dp)
                    } else {
                        Modifier
                    },
                ) {
                    MediaPartCard(
                        media = media,
                        resolvedPath = fetchedMediaPaths[media.mediaId],
                        downloadProgress = mediaDownloadProgress[media.mediaId],
                        onAutoFetch = { onAutoFetchMedia(media) },
                        onOpenImage = { onOpenImage(media) },
                        onOpenVideo = { onOpenVideo(media) },
                        onOpenFile = { onOpenFile(media) },
                        onCancelFileDownload = { onCancelFileDownload(media.mediaId) },
                    )
                }
            }
        }

        if (liveDraft == null && plainText.isNotBlank()) {
            MessageActionRow(
                copyContentDescription = "复制回复",
                quoteContentDescription = "引用回复",
                onCopy = { onCopyText(plainText, "回复") },
                onQuote = { onQuote(authorLabel, summarizeExcerpt(plainText)) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InteractiveQuestionCard(
    prompt: ChatQuestionPrompt,
    canSelect: Boolean,
    onSelectOption: (Int, ChatQuestionOption) -> Unit,
) {
    // Selection and submission are separate steps (B): tapping an option only marks it, the answer
    // goes out when the reader confirms. The custom row is a first-class choice, not a fallback, so
    // "其他…" is picked exactly like a listed option and carries free-form text.
    val answered = prompt.answered
    var selectedIdx by remember(prompt.callId, prompt.question) { mutableIntStateOf(-1) }
    var pickedCustom by remember(prompt.callId, prompt.question) { mutableStateOf(false) }
    var customText by remember(prompt.callId, prompt.question) { mutableStateOf("") }
    var submitted by remember(prompt.callId, prompt.question) { mutableStateOf(false) }
    var hoverPreview by remember { mutableStateOf<QuestionHoverPreview?>(null) }
    val locked = answered || submitted
    val customTrimmed = customText.trim()
    val canConfirm = !locked && when {
        pickedCustom -> customTrimmed.isNotEmpty()
        selectedIdx >= 0 -> true
        else -> false
    }
    val extras = SidekickThemeExtras.colors
    val haptic = LocalHapticFeedback.current
    val hasLongContent = remember(prompt) {
        prompt.question.length > 60 || prompt.options.any { o ->
            o.label.length > 48 || o.description.isNotBlank()
        }
    }
    // Read through the state holders inside the callback instead of closing over the values
    // composed into `submit()`: a local function captures the frame it was created in, so a
    // lambda built on the first composition kept seeing `canConfirm == false` and silently
    // dropped every confirm tap.
    val submitNow = {
        if (!locked && (pickedCustom || selectedIdx >= 0)) {
            submitted = true
            if (pickedCustom) {
                onSelectOption(-1, ChatQuestionOption(customText.trim()))
            } else {
                onSelectOption(selectedIdx, prompt.options[selectedIdx])
            }
        }
    }
    hoverPreview?.let { preview ->
        QuestionDetailHoverDialog(
            preview = preview,
            onDismiss = { hoverPreview = null },
        )
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("interactive_question_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(14.dp)
                        .background(
                            if (locked) extras.success else MaterialTheme.colorScheme.primary,
                            RoundedCornerShape(2.dp),
                        ),
                )
                if (prompt.header.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    ) {
                        Text(
                            text = prompt.header,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    text = when {
                        locked -> "已回答"
                        canConfirm -> "待确认"
                        else -> "等待你的选择"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (locked) extras.success else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .combinedClickable(
                        onClick = {},
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            hoverPreview = QuestionHoverPreview(
                                header = prompt.header,
                                question = prompt.question,
                            )
                        },
                    ),
            ) {
                MarkdownContent(
                    md = prompt.question,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    onCopyCode = {},
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                prompt.options.forEachIndexed { idx, opt ->
                    val isPicked = !pickedCustom && selectedIdx == idx
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("interactive_question_option_$idx")
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                enabled = canSelect || hasLongContent,
                                onClick = {
                                    if (canSelect && !locked) {
                                        selectedIdx = idx
                                        pickedCustom = false
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    hoverPreview = QuestionHoverPreview(
                                        header = prompt.header,
                                        question = prompt.question,
                                        optionIndex = idx,
                                        optionLabel = opt.label,
                                        optionDescription = opt.description,
                                        canSelect = canSelect && !locked,
                                        isSelected = isPicked,
                                        onSelect = {
                                            selectedIdx = idx
                                            pickedCustom = false
                                        },
                                    )
                                },
                            ),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isPicked) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = if (isPicked) 1.dp else 0.5.dp,
                            color = if (isPicked) MaterialTheme.colorScheme.primary else extras.hairline,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (isPicked) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isPicked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                },
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = opt.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isPicked) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (opt.description.isNotBlank()) {
                                    Text(
                                        text = opt.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (hasLongContent) {
                Text(
                    text = "长按选项或提问可查看完整内容",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                )
            }
            // Free-form answer, reachable even when the agent listed options: some questions have
            // no correct choice in the list, and forcing one of them would be a wrong answer.
            if (canSelect && !locked) {
                val customActive = pickedCustom
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("interactive_question_option_custom")
                        .clickable {
                            pickedCustom = true
                            selectedIdx = -1
                        },
                    shape = RoundedCornerShape(10.dp),
                    color = if (customActive) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = if (customActive) 1.dp else 0.5.dp,
                        color = if (customActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "+",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "其他（自行输入）",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                AnimatedVisibility(visible = customActive) {
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it },
                        placeholder = {
                            Text(
                                text = "输入你的回答…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        shape = RoundedCornerShape(10.dp),
                        minLines = 1,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("interactive_question_custom_field"),
                    )
                }
            }
            if (canSelect && !locked) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (canConfirm) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("interactive_question_confirm")
                        .clickable(enabled = canConfirm) { submitNow() },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "确认提交",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canConfirm) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
            if (locked && prompt.answerSummary.isNotBlank()) {
                Text(
                    text = prompt.answerSummary.take(180),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (locked && pickedCustom) {
                Text(
                    text = customTrimmed.take(180),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}


/**
 * One quiet line for the gap between "send accepted" and "the model produced something".
 *
 * Deliberately not a bubble and not a header: it has no model name and no spinner, because the
 * empty header it replaces was indistinguishable from a hung turn. Past [STALL_NOTICE_MS] it turns
 * into a warning so a genuinely stuck backend is visible.
 */
@Composable
private fun AwaitingModelLine(startedMs: Long, status: String = "") {
    val anchorMs = remember { if (startedMs > 0L) startedMs else System.currentTimeMillis() }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(500L)
        }
    }
    val elapsed = (nowMs - anchorMs).coerceAtLeast(0L)
    val stalled = elapsed > STALL_NOTICE_MS
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("awaiting_model_line"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = when {
                stalled -> "模型响应较慢，仍在等待"
                status.isNotBlank() -> status
                else -> "正在连接模型"
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (stalled) SidekickThemeExtras.colors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (elapsed >= 1000L) {
            Text(
                text = "· ${formatPulseDuration(elapsed)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StreamingAssistantTurn(
    tool: String,
    draft: StreamingMessageState,
    draftFlow: StateFlow<StreamingMessageState>? = null,
    startedMs: Long = 0L,
    onCopyText: (String, String) -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val activeDraft = draftFlow?.collectAsStateWithLifecycle()?.value ?: draft
    val authorLabel = activeDraft.model?.takeIf { it.isNotBlank() } ?: ToolVisuals.label(tool)
    // Render live tokens directly and immediately with ZERO artificial typewriter delay.
    val visibleText = remember(activeDraft.text) { sanitizeStreamingDraftText(activeDraft.text) }
    val liveThinking = remember(activeDraft.thinking) { activeDraft.thinking.trim() }
    val statusLabel = activeDraft.status
    // The wait clock anchors on the moment this bubble first became active, not on recomposition.
    val waitAnchorMs = remember(activeDraft.active) {
        if (startedMs > 0L) startedMs else System.currentTimeMillis()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("streaming_assistant_turn"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolIcon(tool = tool, size = 22.dp, contentDescription = null)
            Text(
                text = authorLabel,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.8.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            // A turn that has not produced any token yet shows only a spinner and a frozen status,
            // so the reader cannot tell a slow prefill from a stalled backend. Tick a clock beside
            // the status for that wait only; once thinking or text arrives the real content speaks.
            val waitingForFirstToken = liveThinking.isBlank() && visibleText.isBlank()
            if (statusLabel.isNotBlank() || waitingForFirstToken) {
                var waitNowMs by remember(activeDraft.active) { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(activeDraft.active, waitingForFirstToken) {
                    if (activeDraft.active && waitingForFirstToken) {
                        while (true) {
                            waitNowMs = System.currentTimeMillis()
                            delay(500L)
                        }
                    }
                }
                val elapsed = (waitNowMs - waitAnchorMs).coerceAtLeast(0L)
                val stalled = elapsed > STALL_NOTICE_MS
                val label = buildString {
                    if (statusLabel.isNotBlank()) append(statusLabel) else append("等待模型响应")
                    if (activeDraft.active && elapsed >= 1000L) {
                        append(" · ")
                        append(formatPulseDuration(elapsed))
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (stalled) extras.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (liveThinking.isNotBlank()) {
            LiveThinkingBlock(
                text = liveThinking,
                isStreaming = visibleText.isBlank(),
                modifier = Modifier.testTag("streaming_thinking_box"),
            )
        }
        if (visibleText.isNotBlank()) {
            val renderedMd = remember(visibleText, activeDraft.active) {
                val clean = visibleText.trimEnd('\n')
                if (activeDraft.active && clean.isNotEmpty()) "$clean ▍" else clean
            }
            MarkdownContent(
                md = renderedMd,
                textColor = MaterialTheme.colorScheme.onBackground,
                onCopyCode = { code -> onCopyText(code, "代码") },
            )
        }
    }
}

@Composable
private fun InteractiveDialogOverlay(
    dialog: InteractiveDialogState,
    onSelectOption: (Int) -> Unit,
    onSearchChanged: (String) -> Unit,
    onConfirmEnter: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = SidekickThemeExtras.colors
    var localQuery by remember(dialog.kind, dialog.title) { mutableStateOf(dialog.query) }
    LaunchedEffect(dialog.query) {
        if (dialog.query != localQuery && dialog.query.isNotEmpty()) {
            localQuery = dialog.query
        }
    }

    val headerIcon = when (dialog.kind) {
        "model" -> Icons.Rounded.SwapHoriz
        "thinking" -> Icons.Rounded.Psychology
        "permission", "confirm" -> Icons.Rounded.ErrorOutline
        else -> Icons.Rounded.Build
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("interactive_dialog_overlay"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = headerIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dialog.title.ifBlank { "交互选择" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (dialog.subtitle.isNotBlank()) {
                        Text(
                            text = dialog.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭弹窗",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (dialog.searchable) {
                OutlinedTextField(
                    value = localQuery,
                    onValueChange = {
                        localQuery = it
                        onSearchChanged(it)
                    },
                    placeholder = { Text("搜索过滤选项…") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = if (localQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = {
                                localQuery = ""
                                onSearchChanged("")
                            }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清除搜索",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("interactive_dialog_search"),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (dialog.options.isEmpty()) {
                    Text(
                        text = "没有匹配的选项，试试修改或清除搜索关键词。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                    )
                }
                dialog.options.forEachIndexed { idx, opt ->
                    val isSelected = idx == dialog.selectedIndex || opt.selected
                    Surface(
                        onClick = { onSelectOption(idx) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.dp else 0.5.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected || opt.current) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (opt.current) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = extras.success.copy(alpha = 0.16f),
                                        ) {
                                            Text(
                                                text = "当前",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extras.success,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                                if (opt.description.isNotBlank()) {
                                    Text(
                                        text = opt.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (opt.current) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = if (opt.current) extras.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("取消 (Esc)")
                }
                OutlinedButton(
                    onClick = onConfirmEnter,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("回车确认")
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserPromptTurn(
    parts: List<UiPart>,
    fetchedMediaPaths: Map<String, String>,
    mediaDownloadProgress: Map<String, Pair<Long, Long>> = emptyMap(),
    highlightedMediaId: String? = null,
    onLongPressText: (String) -> Unit,
    onAutoFetchMedia: (UiPart.Media) -> Unit,
    onOpenImage: (UiPart.Media) -> Unit,
    onOpenVideo: (UiPart.Media) -> Unit,
    onOpenFile: (UiPart.Media) -> Unit = {},
    onCancelFileDownload: (String) -> Unit = {},
) {
    val extras = SidekickThemeExtras.colors
    val haptic = LocalHapticFeedback.current
    val textParts = parts.filterIsInstance<UiPart.Text>()
    val mediaParts = parts.filterIsInstance<UiPart.Media>()
    val userPlainText = remember(textParts) { textParts.joinToString("\n") { it.text }.trim() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        mediaParts.forEach { media ->
            val isHighlighted = highlightedMediaId != null && highlightedMediaId == media.mediaId
            Box(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .then(
                        if (isHighlighted) {
                            Modifier
                                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                                .padding(2.dp)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                MediaPartCard(
                    media = media,
                    resolvedPath = fetchedMediaPaths[media.mediaId],
                    downloadProgress = mediaDownloadProgress[media.mediaId],
                    onAutoFetch = { onAutoFetchMedia(media) },
                    onOpenImage = { onOpenImage(media) },
                    onOpenVideo = { onOpenVideo(media) },
                    onOpenFile = { onOpenFile(media) },
                    onCancelFileDownload = { onCancelFileDownload(media.mediaId) },
                )
            }
        }
        if (textParts.isNotEmpty()) {
            Surface(
                modifier = Modifier.widthIn(max = 320.dp),
                shape = RoundedCornerShape(22.dp),
                color = extras.userBubble,
                border = BorderStroke(0.5.dp, extras.userBubbleBorder),
            ) {
                Column(
                    modifier = Modifier
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                if (userPlainText.isNotEmpty()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPressText(userPlainText)
                                }
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    textParts.forEach { tp ->
                        Text(
                            text = tp.text,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                lineHeight = 23.sp,
                            ),
                            color = extras.onUserBubble,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageActionRow(
    copyContentDescription: String,
    quoteContentDescription: String,
    onCopy: () -> Unit,
    onQuote: () -> Unit,
) {
    var copiedRecently by remember { mutableStateOf(false) }
    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1500)
            copiedRecently = false
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        MessageActionItem(
            icon = if (copiedRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
            label = if (copiedRecently) "已复制" else "复制",
            contentDescription = copyContentDescription,
            highlighted = copiedRecently,
            onClick = {
                onCopy()
                copiedRecently = true
            },
        )
        MessageActionItem(
            icon = Icons.Rounded.FormatQuote,
            label = "引用",
            contentDescription = quoteContentDescription,
            highlighted = false,
            onClick = onQuote,
        )
    }
}

@Composable
private fun MessageActionItem(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
        )
    }
}

private fun summarizeExcerpt(raw: String, maxChars: Int = 160): String {
    val clean = raw
        .replace(Regex("```[\\s\\S]*?```"), " [代码块] ")
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
    return if (clean.length <= maxChars) clean else clean.take(maxChars - 1) + "…"
}

@Composable
private fun LiveThinkingBlock(
    text: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
) {
    val clean = remember(text) { text.trim() }
    if (clean.isEmpty()) return
    var showFull by remember(clean.length > 1200) { mutableStateOf(false) }
    val displayText = when {
        isStreaming -> if (clean.length > 1600) "…" + clean.takeLast(1600) else clean
        clean.length > 1200 && !showFull -> clean.take(1200) + "…"
        else -> clean
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isStreaming) Modifier else Modifier.animateContentSize())
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isStreaming) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.6.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = if (isStreaming) "正在思考" else "思考过程",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = if (isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .then(
                    if (!isStreaming && clean.length > 1200) {
                        Modifier.clickable { showFull = !showFull }
                    } else {
                        Modifier
                    },
                )
                .padding(start = 6.dp, top = 2.dp, bottom = 2.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(
                        if (isStreaming) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(1.dp),
                    ),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = displayText,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MediaPartCard(
    media: UiPart.Media,
    resolvedPath: String?,
    downloadProgress: Pair<Long, Long>? = null,
    onAutoFetch: () -> Unit,
    onOpenImage: () -> Unit,
    onOpenVideo: () -> Unit,
    onOpenFile: () -> Unit = {},
    onCancelFileDownload: () -> Unit = {},
) {
    val extras = SidekickThemeExtras.colors

    LaunchedEffect(media.mediaId) {
        if (media.kind.equals("image", ignoreCase = true) &&
            resolvedPath == null &&
            media.localUri == null &&
            media.mediaId.isNotBlank()
        ) {
            onAutoFetch()
        }
    }

    when (media.kind.lowercase()) {
        "image" -> {
            val cachedBmp = remember(resolvedPath, media.localUri, media.thumbnailB64) {
                peekMediaBitmapCache(resolvedPath, media.localUri, media.thumbnailB64, maxDim = 1080)
            }
            val previewBmp by produceState<ImageBitmap?>(
                initialValue = cachedBmp,
                resolvedPath,
                media.localUri,
                media.thumbnailB64,
            ) {
                if (cachedBmp != null) {
                    value = cachedBmp
                } else {
                    value = withContext(Dispatchers.IO) {
                        decodeMediaBitmap(resolvedPath, media.localUri, media.thumbnailB64, maxDim = 1080)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (previewBmp != null) {
                    Surface(
                        onClick = onOpenImage,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Image(
                            bitmap = previewBmp!!,
                            contentDescription = media.name,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(onClick = onOpenImage)
                            .padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = media.name.ifBlank { "图片" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (media.sizeBytes > 0) {
                            Text(
                                text = formatByteSize(media.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Surface(
                        onClick = onOpenImage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 64.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = media.name.ifBlank { null },
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = media.name.ifBlank { "图片" },
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = buildList {
                                    if (media.width > 0 && media.height > 0) add("${media.width}×${media.height}")
                                    if (media.sizeBytes > 0) add(formatByteSize(media.sizeBytes))
                                }.joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        "video" -> {
            val context = LocalContext.current
            val cachedPoster = remember(resolvedPath, media.localUri, media.thumbnailB64) {
                peekVideoPosterBitmapCache(resolvedPath, media.localUri, media.thumbnailB64)
            }
            val videoThumb by produceState<ImageBitmap?>(
                initialValue = cachedPoster,
                resolvedPath,
                media.localUri,
                media.thumbnailB64,
            ) {
                if (cachedPoster != null) {
                    value = cachedPoster
                } else {
                    value = withContext(Dispatchers.IO) {
                        decodeVideoPosterBitmap(context, resolvedPath, media.localUri, media.thumbnailB64)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    onClick = onOpenVideo,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = extras.terminalBg,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (videoThumb != null) {
                            Image(
                                bitmap = videoThumb!!,
                                contentDescription = media.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.58f),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "视频预览",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        if (media.durationMs > 0L) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Black.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp),
                            ) {
                                Text(
                                    text = formatDuration(media.durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = media.name.ifBlank { "视频" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (media.sizeBytes > 0) {
                        Text(
                            text = formatByteSize(media.sizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        "audio" -> {
            val context = LocalContext.current
            val audioPath = resolvedPath ?: media.localUri?.takeIf { it.startsWith("/") }
            val audioUri = media.localUri?.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
            val hasSource = !audioPath.isNullOrBlank() || audioUri != null
            var isPlaying by remember(media.mediaId) { mutableStateOf(false) }
            var pendingPlay by remember(media.mediaId) { mutableStateOf(false) }
            var totalMs by remember(media.mediaId) { mutableStateOf(media.durationMs) }
            var positionMs by remember(media.mediaId) { mutableStateOf(0L) }
            var player by remember(media.mediaId) { mutableStateOf<MediaPlayer?>(null) }

            DisposableEffect(audioPath, audioUri) {
                var created: MediaPlayer? = null
                if (hasSource) {
                    runCatching {
                        val mp = MediaPlayer().apply {
                            when {
                                !audioPath.isNullOrBlank() -> setDataSource(audioPath)
                                audioUri != null -> setDataSource(context, audioUri)
                            }
                            setOnPreparedListener { ready ->
                                val d = ready.duration.toLong()
                                if (d > 0L) totalMs = d
                                if (pendingPlay) {
                                    pendingPlay = false
                                    isPlaying = true
                                    runCatching { ready.start() }
                                }
                            }
                            setOnCompletionListener {
                                isPlaying = false
                                positionMs = 0L
                            }
                            setOnErrorListener { _, _, _ ->
                                isPlaying = false
                                pendingPlay = false
                                true
                            }
                            prepareAsync()
                        }
                        created = mp
                        player = mp
                    }.onFailure {
                        pendingPlay = false
                        isPlaying = false
                    }
                }
                onDispose {
                    isPlaying = false
                    player = null
                    runCatching {
                        created?.stop()
                    }
                    runCatching {
                        created?.release()
                    }
                }
            }

            LaunchedEffect(isPlaying, player) {
                while (isPlaying) {
                    delay(150L)
                    val mp = player ?: break
                    val active = runCatching { mp.isPlaying }.getOrDefault(false)
                    val cur = runCatching { mp.currentPosition.toLong() }.getOrDefault(positionMs)
                    positionMs = cur
                    if (!active && cur >= totalMs && totalMs > 0L) {
                        isPlaying = false
                    }
                }
            }

            val progress = if (totalMs > 0L) (positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) else 0f

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (!hasSource) {
                                    pendingPlay = true
                                    onAutoFetch()
                                    return@clickable
                                }
                                val mp = player ?: return@clickable
                                if (isPlaying) {
                                    runCatching { mp.pause() }
                                    isPlaying = false
                                } else {
                                    runCatching { mp.start() }
                                    isPlaying = true
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (pendingPlay && !hasSource) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "暂停音频" else "播放音频",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = media.name.ifBlank { "语音" },
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        AudioWaveformBars(
                            accent = MaterialTheme.colorScheme.primary,
                            track = MaterialTheme.colorScheme.surfaceContainerHighest,
                            active = isPlaying,
                            progress = progress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp),
                        )
                    }
                    Text(
                        text = when {
                            isPlaying && totalMs > 0L -> "${formatDuration(positionMs)} / ${formatDuration(totalMs)}"
                            totalMs > 0L -> formatDuration(totalMs)
                            else -> formatByteSize(media.sizeBytes)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        else -> {
            val isApk = remember(media.mimeType, media.name) {
                isApkMedia(media.mimeType, media.name)
            }
            val isDownloading = downloadProgress != null
            val downloadedBytes = downloadProgress?.first ?: 0L
            val totalBytes = (downloadProgress?.second ?: media.sizeBytes).coerceAtLeast(1L)
            val progressFraction = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            val progressPct = (progressFraction * 100f).toInt().coerceIn(0, 100)
            val isCached = !resolvedPath.isNullOrBlank()

            Surface(
                onClick = if (isDownloading) ({}) else onOpenFile,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, extras.hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("media_file_card"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = if (isApk) Icons.Rounded.ArrowDownward else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = media.name.ifBlank { "文件附件" },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = when {
                                isDownloading -> "${formatByteSize(downloadedBytes)} / ${formatByteSize(totalBytes)} · $progressPct%"
                                isCached -> buildList {
                                    if (media.sizeBytes > 0L) add(formatByteSize(media.sizeBytes))
                                    add(if (isApk) "已缓存，点击安装" else "已缓存，点击打开")
                                }.joinToString(" · ")
                                else -> buildList {
                                    if (media.sizeBytes > 0L) add(formatByteSize(media.sizeBytes))
                                    add(if (isApk) "点击下载并安装" else "点击下载")
                                }.joinToString(" · ")
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isDownloading) {
                            TextButton(
                                onClick = onCancelFileDownload,
                                modifier = Modifier.testTag("media_file_cancel"),
                            ) {
                                Text("取消")
                            }
                        } else {
                            val actionLabel = when {
                                isCached && isApk -> "安装"
                                isCached -> "打开"
                                isApk -> "下载安装"
                                else -> "下载"
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                    if (isDownloading) {
                        LinearProgressIndicator(
                            progress = { progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionAttachmentsSheet(
    attachments: List<SessionAttachmentEntry>,
    fetchedMediaPaths: Map<String, String>,
    onLocate: (SessionAttachmentEntry) -> Unit,
    onOpenMedia: (UiPart.Media) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filterKind by remember { mutableStateOf("all") }
    val reversed = remember(attachments) { attachments.asReversed() }
    val filtered = remember(reversed, filterKind) {
        when (filterKind) {
            "all" -> reversed
            "image" -> reversed.filter { it.media.kind.equals("image", ignoreCase = true) }
            "video" -> reversed.filter { it.media.kind.equals("video", ignoreCase = true) }
            "audio" -> reversed.filter { it.media.kind.equals("audio", ignoreCase = true) }
            else -> reversed.filter {
                val k = it.media.kind.lowercase()
                k != "image" && k != "video" && k != "audio"
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(max = 560.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "会话附件 (${attachments.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭")
                }
            }

            if (attachments.isNotEmpty()) {
                val filterOptions = listOf(
                    "all" to "全部",
                    "image" to "图片",
                    "video" to "视频",
                    "audio" to "音频",
                    "file" to "文件",
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filterOptions, key = { it.first }) { (key, label) ->
                        FilterChip(
                            selected = filterKind == key,
                            onClick = { filterKind = key },
                            label = { Text(label) },
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (attachments.isEmpty()) "当前已加载的对话中暂无附件" else "该分类下暂无附件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(
                        filtered,
                        key = { idx, e -> "${e.turnKey}-${e.media.mediaId}-$idx" },
                    ) { _, entry ->
                        val media = entry.media
                        val isImage = media.kind.equals("image", ignoreCase = true)
                        val isVideo = media.kind.equals("video", ignoreCase = true)
                        val isAudio = media.kind.equals("audio", ignoreCase = true)
                        val icon = when {
                            isImage -> Icons.Rounded.Image
                            isVideo -> Icons.Rounded.Videocam
                            isAudio -> Icons.Rounded.AudioFile
                            isApkMedia(media.mimeType, media.name) -> Icons.Rounded.ArrowDownward
                            else -> Icons.Rounded.Description
                        }
                        val thumbPath = fetchedMediaPaths[media.mediaId]
                        val thumbBmp by produceState<ImageBitmap?>(
                            initialValue = null,
                            thumbPath,
                            media.localUri,
                            media.thumbnailB64,
                            isImage,
                        ) {
                            value = if (isImage) {
                                withContext(Dispatchers.IO) {
                                    decodeMediaBitmap(thumbPath, media.localUri, media.thumbnailB64, maxDim = 256)
                                }
                            } else {
                                null
                            }
                        }

                        Surface(
                            onClick = { onLocate(entry) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (thumbBmp != null) {
                                            Image(
                                                bitmap = thumbBmp!!,
                                                contentDescription = media.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = media.name.ifBlank {
                                            when {
                                                isImage -> "图片"
                                                isVideo -> "视频"
                                                isAudio -> "语音"
                                                else -> "文件"
                                            }
                                        },
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = buildList {
                                        add(entry.senderLabel)
                                        if (media.sizeBytes > 0L) add(formatByteSize(media.sizeBytes))
                                        if (media.durationMs > 0L) add(formatDuration(media.durationMs))
                                    }.joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (entry.contextExcerpt.isNotBlank()) {
                                        Text(
                                            text = entry.contextExcerpt,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { onOpenMedia(media) },
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "打开附件",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioWaveformBars(
    accent: Color,
    track: Color,
    active: Boolean,
    progress: Float = 0.5f,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val heights = floatArrayOf(0.35f, 0.7f, 0.5f, 0.95f, 0.6f, 0.8f, 0.4f, 0.9f, 0.55f, 0.75f, 0.45f, 0.65f, 0.35f)
        val count = heights.size
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2.dp.toPx())
        heights.forEachIndexed { idx, ratio ->
            val h = size.height * ratio
            val x = idx * (barWidth + gap)
            val y = (size.height - h) / 2f
            val threshold = (idx + 1).toFloat() / count
            val barColor = if (active) {
                if (threshold <= progress + 0.04f) accent else track
            } else {
                if (progress > 0.01f && threshold <= progress + 0.04f) accent else track
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
private fun VideoPlayerDialog(
    media: UiPart.Media,
    resolvedPath: String?,
    isLoading: Boolean,
    isDemo: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val localPath = resolvedPath ?: media.localUri?.takeIf { it.startsWith("/") }
    val contentUri = media.localUri?.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
    val hasPlayableSource = !localPath.isNullOrBlank() || contentUri != null
    var isPrepared by remember(localPath, contentUri) { mutableStateOf(false) }
    var playbackError by remember(localPath, contentUri) { mutableStateOf(false) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    val posterBmp by produceState<ImageBitmap?>(
        initialValue = null,
        localPath,
        media.localUri,
        media.thumbnailB64,
    ) {
        value = withContext(Dispatchers.IO) {
            decodeVideoPosterBitmap(context, localPath, media.localUri, media.thumbnailB64)
        }
    }

    DisposableEffect(videoViewRef) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 72.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (hasPlayableSource && !playbackError) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setOnPreparedListener { mp ->
                                    isPrepared = true
                                    mp.isLooping = false
                                    runCatching { start() }
                                }
                                setOnErrorListener { _, _, _ ->
                                    playbackError = true
                                    true
                                }
                                runCatching {
                                    when {
                                        !localPath.isNullOrBlank() -> setVideoPath(localPath)
                                        contentUri != null -> setVideoURI(contentUri)
                                    }
                                }
                                videoViewRef = this
                            }
                        },
                        update = { view ->
                            videoViewRef = view
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }

                if (!hasPlayableSource || !isPrepared || playbackError) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (posterBmp != null) {
                            Image(
                                bitmap = posterBmp!!,
                                contentDescription = media.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.45f)),
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 20.dp),
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(32.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Videocam,
                                    contentDescription = media.name,
                                    tint = Color.White,
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                            Text(
                                text = when {
                                    playbackError -> "暂无法解码该视频格式"
                                    isLoading -> "正在加密拉取视频…"
                                    hasPlayableSource -> "正在缓冲视频…"
                                    isDemo -> "演示视频预览（真机连接或本地选取视频可直接播放）"
                                    else -> "等待从主机加密拉取视频…"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = media.name.ifBlank { "视频播放" },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                Text(
                    text = listOfNotNull(
                        media.mimeType.ifBlank { null },
                        if (media.durationMs > 0) formatDuration(media.durationMs) else null,
                        if (media.sizeBytes > 0) formatByteSize(media.sizeBytes) else null,
                        if (hasPlayableSource && !playbackError) "已解密播放" else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭视频", tint = Color.White)
            }
        }
    }
}

/** Collapse a cached summary into a one-paragraph snippet for the handover sheet. */
internal fun handoverSummarySnippet(markdown: String): String =
    markdown.lineSequence()
        .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .joinToString(" ")
        .take(240)

/** The same summary, trimmed for prefilling the handover note. */
internal fun handoverSummaryNote(markdown: String): String =
    markdown.lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .joinToString("\n")
        .take(1200)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HandoverBottomSheet(
    sourceTool: String,
    sourceSessionId: String,
    sourceTitle: String,
    sourceSummary: String,
    sourceCwd: String,
    availableTools: List<ToolInfo>,
    otherSessions: List<SessionEntity>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (targetTool: String, targetSid: String?, note: String, includeContext: Boolean) -> Unit,
) {
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selectableTools = remember(availableTools, otherSessions) {
        if (availableTools.isNotEmpty()) availableTools
        else otherSessions.map { it.tool }.distinct().map { ToolInfo(name = it, structured_history = true) }
    }
    var selectedTool by remember(sourceTool, selectableTools) {
        mutableStateOf(
            selectableTools.firstOrNull { !it.name.equals(sourceTool, ignoreCase = true) }?.name
                ?: selectableTools.firstOrNull()?.name.orEmpty(),
        )
    }
    var selectedTargetSid by remember { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var includeContext by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("移交给同机其他 Agent", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "选好目标后，下面会写明「交给谁」；确认后手机直接切进目标会话。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // 来源卡片：把「正在移交什么」写清楚 —— 标题、简介、工作区、Session ID。
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "来源会话",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ToolIcon(tool = sourceTool, size = 22.dp, contentDescription = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sourceTitle.ifBlank { ToolVisuals.label(sourceTool) },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    ToolVisuals.label(sourceTool),
                                    sourceSessionId.takeIf { it.isNotBlank() }?.take(8),
                                    sourceCwd.takeIf { it.isNotBlank() },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    val snippet = handoverSummarySnippet(sourceSummary)
                    Text(
                        text = if (snippet.isNotBlank()) "简介：$snippet" else "暂无会话简介（可在会话菜单里生成）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (selectableTools.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "目标 Agent（新建同目录会话）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(selectableTools, key = { it.name }) { t ->
                            val isSelected = selectedTargetSid == null && selectedTool.equals(t.name, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedTargetSid = null
                                    selectedTool = t.name
                                },
                                label = { Text("＋ 新建 ${ToolVisuals.label(t.name)}") },
                                leadingIcon = { ToolIcon(tool = t.name, size = 18.dp, contentDescription = null) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }
            }

            if (otherSessions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "或注入到同机运行中会话",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(otherSessions, key = { it.sid }) { sess ->
                            val isSelected = selectedTargetSid == sess.sid
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (isSelected) {
                                        selectedTargetSid = null
                                    } else {
                                        selectedTargetSid = sess.sid
                                        selectedTool = sess.tool
                                    }
                                },
                                label = {
                                    val title = sess.title?.takeIf { it.isNotBlank() }?.take(24) ?: "未命名会话"
                                    Column {
                                        Text(
                                            text = "${ToolVisuals.label(sess.tool)} · $title",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                sess.cwd.takeIf { it.isNotBlank() }?.substringAfterLast('/'),
                                                sess.sid.take(6),
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall
                                                .copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                },
                                leadingIcon = { ToolIcon(tool = sess.tool, size = 18.dp, contentDescription = null) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }
            }

            // 目标卡片：实时写明「交给谁」—— 新建同目录会话，还是注入某个运行中会话。
            val targetSession = otherSessions.firstOrNull { it.sid == selectedTargetSid }
            if (selectedTool.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "将移交给",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ToolIcon(tool = selectedTool, size = 22.dp, contentDescription = null)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (targetSession != null) {
                                        val targetDesc = targetSession.title?.takeIf { it.isNotBlank() }
                                            ?: targetSession.sid.take(8)
                                        "${ToolVisuals.label(selectedTool)} · $targetDesc"
                                    } else {
                                        "${ToolVisuals.label(selectedTool)} · 新建会话"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (targetSession != null) {
                                        listOfNotNull(
                                            "注入到运行中会话",
                                            targetSession.sid.take(8),
                                            targetSession.cwd.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ")
                                    } else {
                                        listOfNotNull(
                                            "在来源会话同一工作区新建",
                                            sourceCwd.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ")
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            text = "自动附带：来源 Agent、Session ID、工作区" +
                                if (includeContext) "、最近对话 / 终端上下文" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (sourceSummary.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            val insert = handoverSummaryNote(sourceSummary)
                            note = if (note.isBlank()) insert else "$note\n\n$insert"
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("插入会话简介")
                    }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("移交内容与指令") },
                placeholder = { Text("说明当前已完成工作、关键约束、待办事项或需要继续处理的文件…") },
                minLines = 2,
                maxLines = 5,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable {
                        SidekickHaptics.tick(view)
                        includeContext = !includeContext
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("附带最近对话 / 终端上下文（可选）", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "默认关闭；开启后会额外提取最近对话或终端输出一并发送",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = includeContext,
                    onCheckedChange = {
                        SidekickHaptics.tick(view)
                        includeContext = it
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("取消")
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onSubmit(selectedTool, selectedTargetSid, note.trim(), includeContext) },
                    enabled = !busy && selectedTool.isNotBlank() && (note.isNotBlank() || includeContext),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (selectedTool.isNotBlank()) "移交给 ${ToolVisuals.label(selectedTool)}" else "确认移交",
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaLightboxDialog(
    media: UiPart.Media,
    resolvedPath: String?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 4f)
        offset = if (scale > 1f) offset + panChange else Offset.Zero
    }
    val fullBmp by produceState<ImageBitmap?>(
        initialValue = null,
        resolvedPath,
        media.localUri,
        media.thumbnailB64,
    ) {
        value = withContext(Dispatchers.IO) {
            decodeMediaBitmap(resolvedPath, media.localUri, media.thumbnailB64, maxDim = 2048)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.95f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 72.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
                    .transformable(state = transformState),
                contentAlignment = Alignment.Center,
            ) {
                if (fullBmp != null) {
                    Image(
                        bitmap = fullBmp!!,
                        contentDescription = media.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = media.name,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(72.dp),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = media.name.ifBlank { "图片预览" },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                Text(
                    text = listOfNotNull(
                        media.mimeType.ifBlank { null },
                        if (media.width > 0 && media.height > 0) "${media.width}×${media.height}" else null,
                        if (media.sizeBytes > 0) formatByteSize(media.sizeBytes) else null,
                        if (resolvedPath != null) "原图已解密" else if (isLoading) "正在拉取原图…" else "双指缩放",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCBD5E1),
                )
            }

            if (isLoading) {
                CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(20.dp)
                        .size(22.dp),
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭预览", tint = Color.White)
            }
        }
    }
}

private fun mediaBitmapCacheKey(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
    maxDim: Int,
): String? {
    val filePath = localPath ?: localUri?.takeIf { it.startsWith("/") }
    if (!filePath.isNullOrBlank()) return "img:f:$filePath:$maxDim"
    if (!thumbnailB64.isNullOrBlank()) return "img:b:${thumbnailB64.hashCode()}:${thumbnailB64.length}:$maxDim"
    return null
}

private fun peekMediaBitmapCache(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
    maxDim: Int,
): ImageBitmap? = mediaBitmapCacheKey(localPath, localUri, thumbnailB64, maxDim)?.let(RenderCaches::getBitmap)

private fun decodeMediaBitmap(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
    maxDim: Int,
): ImageBitmap? {
    val cacheKey = mediaBitmapCacheKey(localPath, localUri, thumbnailB64, maxDim)
    if (cacheKey != null) {
        RenderCaches.getBitmap(cacheKey)?.let { return it }
    }
    val filePath = localPath ?: localUri?.takeIf { it.startsWith("/") }
    if (!filePath.isNullOrBlank()) {
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, opts)
            var sample = 1
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(filePath, decodeOpts)?.asImageBitmap()
        }.getOrNull()?.let { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
            return bmp
        }
    }
    if (!thumbnailB64.isNullOrBlank()) {
        return runCatching {
            val raw = Base64.getDecoder().decode(thumbnailB64)
            BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap()
        }.getOrNull()?.also { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
        }
    }
    return null
}

private fun videoPosterCacheKey(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
): String? {
    val id = localPath ?: localUri ?: thumbnailB64?.let { "${it.hashCode()}:${it.length}" }
    return id?.let { "vid:$it" }
}

private fun peekVideoPosterBitmapCache(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
): ImageBitmap? = videoPosterCacheKey(localPath, localUri, thumbnailB64)?.let(RenderCaches::getBitmap)

private fun decodeVideoPosterBitmap(
    context: Context,
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
): ImageBitmap? {
    val cacheKey = videoPosterCacheKey(localPath, localUri, thumbnailB64)
    if (cacheKey != null) {
        RenderCaches.getBitmap(cacheKey)?.let { return it }
    }
    decodeMediaBitmap(localPath = null, localUri = null, thumbnailB64 = thumbnailB64, maxDim = 960)?.let { bmp ->
        cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
        return bmp
    }
    val path = localPath ?: localUri?.takeIf { it.startsWith("/") }
    if (!path.isNullOrBlank()) {
        runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(path)
                r.getFrameAtTime(0)?.asImageBitmap()
            } finally {
                r.release()
            }
        }.getOrNull()?.let { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
            return bmp
        }
    }
    if (!localUri.isNullOrBlank() && localUri.startsWith("content://")) {
        runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, Uri.parse(localUri))
                r.getFrameAtTime(0)?.asImageBitmap()
            } finally {
                r.release()
            }
        }.getOrNull()?.let { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
            return bmp
        }
    }
    return null
}

@Composable
internal fun MarkdownContent(
    md: String,
    textColor: Color,
    onCopyCode: (String) -> Unit,
    selectionEnabled: Boolean = true,
    onLinkClick: ((String) -> Unit)? = null,
) {
    val blocks = remember(md) { RenderCaches.getOrParseMarkdown(md) }
    // Every link must go through [MarkdownLinkHandler]: the default Compose UriHandler would turn
    // an agent-written `file:///…` into a system Intent and crash the app.
    val context = LocalContext.current
    val handler = LocalMarkdownLinkHandler.current ?: DefaultMarkdownLinkHandler
    val click = onLinkClick ?: remember(handler) {
        { url: String -> handler.open(context, url) }
    }
    MarkdownBlocks(
        blocks = blocks,
        textColor = textColor,
        onCopyCode = onCopyCode,
        selectionEnabled = selectionEnabled,
        onLinkClick = click,
    )
}

/**
 * Wraps [content] in a [SelectionContainer] only when selection is on.
 *
 * A selectable text block takes focus on touch: tapping the growing body of a streaming answer
 * moved focus off the follow-up input and closed the keyboard.
 */
@Composable
private fun MaybeSelection(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (enabled) {
        SelectionContainer(modifier = modifier, content = content)
    } else {
        Box(modifier = modifier, content = { content() })
    }
}

@Composable
private fun MarkdownBlocks(
    blocks: List<MdBlock>,
    textColor: Color,
    onCopyCode: (String) -> Unit,
    nested: Boolean = false,
    selectionEnabled: Boolean = true,
    onLinkClick: ((String) -> Unit)? = null,
) {
    val extras = SidekickThemeExtras.colors
    val codeBg = extras.codeBg
    val codeFg = extras.codeText
    val linkColor = MaterialTheme.colorScheme.secondary
    val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    Column(verticalArrangement = Arrangement.spacedBy(if (nested) 8.dp else 14.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Paragraph -> {
                    val styled = remember(block.spans, codeBg, codeFg, linkColor, highlightBg) {
                        spansToAnnotatedString(block.spans, codeBg, codeFg, linkColor, highlightBg, onLinkClick)
                    }
                    MaybeSelection(enabled = selectionEnabled) {
                        Text(
                            text = styled,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = if (nested) 15.sp else 16.sp,
                                lineHeight = if (nested) 24.sp else 26.sp,
                                letterSpacing = 0.1.sp,
                            ),
                            color = textColor,
                        )
                    }
                }
                is MdBlock.Heading -> {
                    val styled = remember(block.spans, block.level, codeBg, codeFg, linkColor, highlightBg) {
                        spansToAnnotatedString(block.spans, codeBg, codeFg, linkColor, highlightBg, onLinkClick)
                    }
                    val fontSize = when (block.level) {
                        1 -> 23.sp
                        2 -> 20.sp
                        3 -> 18.sp
                        4 -> 17.sp
                        5 -> 16.sp
                        else -> 15.sp
                    }
                    MaybeSelection(enabled = selectionEnabled) {
                        Text(
                            text = styled,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.35f,
                                fontWeight = if (block.level <= 1) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = textColor,
                        )
                    }
                }
                is MdBlock.Code -> CodeBlockCard(
                    lang = block.lang,
                    code = block.code,
                    onCopy = { onCopyCode(block.code) },
                )
                is MdBlock.Quote -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(vertical = 2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    MarkdownBlocks(
                        blocks = block.blocks,
                        textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        onCopyCode = onCopyCode,
                        nested = true,
                        selectionEnabled = selectionEnabled,
                        onLinkClick = onLinkClick,
                    )
                }
                is MdBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    block.items.forEach { item ->
                        val styled = remember(item.spans, codeBg, codeFg, linkColor, highlightBg) {
                            spansToAnnotatedString(item.spans, codeBg, codeFg, linkColor, highlightBg, onLinkClick)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (item.depth * 16).dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = when (item.checkbox) {
                                    true -> "☑"
                                    false -> "☐"
                                    null -> item.marker
                                },
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 14.sp,
                                    lineHeight = 24.sp,
                                    fontFamily = if (item.ordered || item.checkbox != null) FontFamily.Default else FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.widthIn(min = 20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            MaybeSelection(enabled = selectionEnabled, modifier = Modifier.weight(1f)) {
                                Text(
                                    text = styled,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 16.sp,
                                        lineHeight = 24.sp,
                                        letterSpacing = 0.1.sp,
                                    ),
                                    color = textColor,
                                )
                            }
                        }
                    }
                }
                is MdBlock.Table -> MarkdownTableBlock(
                    table = block,
                    codeBg = codeBg,
                    codeText = codeFg,
                    linkColor = linkColor,
                    highlightBg = highlightBg,
                    selectionEnabled = selectionEnabled,
                    onLinkClick = onLinkClick,
                )
                MdBlock.Divider -> HairlineDivider()
                is MdBlock.Html -> MaybeSelection(enabled = selectionEnabled) {
                    Text(
                        text = block.raw,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownTableBlock(
    table: MdBlock.Table,
    codeBg: Color,
    codeText: Color,
    linkColor: Color,
    highlightBg: Color,
    selectionEnabled: Boolean = true,
    onLinkClick: ((String) -> Unit)? = null,
) {
    val extras = SidekickThemeExtras.colors
    val colCount = table.header.size.coerceAtLeast(1)
    val columnWidth = when {
        colCount <= 1 -> 240.dp
        colCount == 2 -> 196.dp
        colCount == 3 -> 164.dp
        else -> 140.dp
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        MaybeSelection(enabled = selectionEnabled) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    table.header.forEach { cell ->
                        TableCell(
                            spans = cell,
                            codeBg = codeBg,
                            codeText = codeText,
                            linkColor = linkColor,
                            highlightBg = highlightBg,
                            columnWidth = columnWidth,
                            header = true,
                            onLinkClick = onLinkClick,
                        )
                    }
                }
                table.rows.forEach { row ->
                    HairlineDivider()
                    Row {
                        for (c in 0 until colCount) {
                            TableCell(
                                spans = row.getOrElse(c) { emptyList() },
                                codeBg = codeBg,
                                codeText = codeText,
                                linkColor = linkColor,
                                highlightBg = highlightBg,
                                columnWidth = columnWidth,
                                header = false,
                                onLinkClick = onLinkClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableCell(
    spans: List<MdSpan>,
    codeBg: Color,
    codeText: Color,
    linkColor: Color,
    highlightBg: Color,
    columnWidth: Dp,
    header: Boolean,
    onLinkClick: ((String) -> Unit)? = null,
) {
    val styled = remember(spans, codeBg, codeText, linkColor, highlightBg) {
        spansToAnnotatedString(spans, codeBg, codeText, linkColor, highlightBg, onLinkClick)
    }
    Text(
        text = styled,
        style = if (header) {
            MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        } else {
            MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp)
        },
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .width(columnWidth)
            .padding(horizontal = 12.dp, vertical = if (header) 9.dp else 8.dp),
    )
}

private fun spansToAnnotatedString(
    spans: List<MdSpan>,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color,
    highlightBg: Color,
    onLinkClick: ((String) -> Unit)? = null,
): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        if (span.text.isEmpty()) return@forEach
        val style = SpanStyle(
            fontWeight = if (span.bold) FontWeight.SemiBold else null,
            fontStyle = if (span.italic) FontStyle.Italic else null,
            textDecoration = when {
                span.strike -> TextDecoration.LineThrough
                span.linkUrl != null -> TextDecoration.Underline
                else -> null
            },
            fontFamily = if (span.code) FontFamily.Monospace else null,
            fontSize = if (span.code) 14.sp else TextUnit.Unspecified,
            background = when {
                span.code -> codeBg
                span.highlight -> highlightBg
                else -> Color.Unspecified
            },
            color = when {
                span.linkUrl != null -> linkColor
                span.code -> codeFg
                else -> Color.Unspecified
            },
        )
        val url = span.linkUrl
        if (url == null) {
            withStyle(style) { append(span.text) }
        } else {
            withLink(
                LinkAnnotation.Url(
                    url = url,
                    styles = TextLinkStyles(style = style),
                    linkInteractionListener = onLinkClick?.let { cb ->
                        androidx.compose.ui.text.LinkInteractionListener { cb(url) }
                    },
                ),
            ) {
                withStyle(style) { append(span.text) }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    lang: String,
    code: String,
    onCopy: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    var copiedRecently by remember { mutableStateOf(false) }
    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1500)
            copiedRecently = false
        }
    }
    val highlighted = remember(code, lang, extras.isDark) {
        RenderCaches.getOrHighlightCode(code, lang, extras.isDark) {
            highlightCode(code, lang, extras.isDark)
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = extras.codeBg,
        border = if (extras.isDark) null else BorderStroke(0.5.dp, extras.codeBorder),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(extras.codeHeaderBg)
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = lang.ifBlank { "code" },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            onCopy()
                            copiedRecently = true
                        }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = if (copiedRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "复制代码",
                        tint = if (copiedRecently) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = if (copiedRecently) "已复制" else "复制",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (copiedRecently) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SelectionContainer {
                Text(
                    text = highlighted,
                    color = extras.codeText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
    }
}

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "interface", "object", "data", "sealed", "enum",
    "if", "else", "when", "for", "while", "do", "return", "break", "continue",
    "suspend", "inline", "override", "private", "internal", "public", "open",
    "import", "package", "try", "catch", "finally", "throw", "true", "false", "null",
    "func", "type", "struct", "chan", "go", "defer", "select", "range", "nil", "map",
    "const", "let", "async", "await", "export", "from", "function", "typeof", "undefined",
    "def", "lambda", "with", "yield", "None", "True", "False", "pass", "raise", "and", "or", "not",
    "fn", "impl", "trait", "pub", "mut", "match", "use", "mod", "local", "then", "end",
    "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "CREATE", "TABLE", "DELETE", "UPDATE",
)

internal fun highlightCode(
    code: String,
    lang: String,
    isDark: Boolean,
): AnnotatedString {
    val kwColor = if (isDark) Color(0xFFFF7B72) else Color(0xFFCF222E)
    val strColor = if (isDark) Color(0xFFA5D6FF) else Color(0xFF0A3069)
    val commentColor = if (isDark) Color(0xFF8B949E) else Color(0xFF57606A)
    val numColor = if (isDark) Color(0xFF79C0FF) else Color(0xFF0550AE)
    val annColor = if (isDark) Color(0xFFD2A8FF) else Color(0xFF6639BA)
    val l = lang.lowercase()
    val hashComment = l in setOf("py", "python", "sh", "bash", "zsh", "yaml", "yml", "toml", "rb", "ruby", "conf")
    val dashComment = l in setOf("sql", "lua")

    return buildAnnotatedString {
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]
            // Line comments
            if ((c == '/' && i + 1 < n && code[i + 1] == '/') ||
                (hashComment && c == '#') ||
                (dashComment && c == '-' && i + 1 < n && code[i + 1] == '-')
            ) {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) {
                    append(code.substring(i, end))
                }
                i = end
                continue
            }
            // String literals
            if (c == '"' || c == '\'' || c == '`') {
                var j = i + 1
                while (j < n) {
                    if (code[j] == '\\' && j + 1 < n) {
                        j += 2
                        continue
                    }
                    if (code[j] == c) {
                        j++
                        break
                    }
                    if (code[j] == '\n' && c != '`') break
                    j++
                }
                withStyle(SpanStyle(color = strColor)) { append(code.substring(i, j)) }
                i = j
                continue
            }
            // Annotations (@...)
            if (c == '@' && i + 1 < n && code[i + 1].isLetter()) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                withStyle(SpanStyle(color = annColor)) { append(code.substring(i, j)) }
                i = j
                continue
            }
            // Numbers
            if (c.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit())) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '.')) j++
                withStyle(SpanStyle(color = numColor)) { append(code.substring(i, j)) }
                i = j
                continue
            }
            // Identifiers & keywords
            if (c.isLetter() || c == '_') {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                val word = code.substring(i, j)
                when {
                    word in CODE_KEYWORDS -> withStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.Medium)) {
                        append(word)
                    }
                    word.first().isUpperCase() -> withStyle(SpanStyle(color = numColor)) {
                        append(word)
                    }
                    else -> append(word)
                }
                i = j
                continue
            }
            append(c)
            i++
        }
    }
}

// Markdown inline rendering lives in MarkdownAst.kt (spans) and spansToAnnotatedString above.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionComposer(
    tool: String,
    draftKey: String = "",
    isRunning: Boolean = false,
    interruptingTurn: Boolean = false,
    sessionConfig: SessionConfigUi? = null,
    pendingRuntimeRequests: List<RuntimeRequestUi> = emptyList(),
    expandRequestSignal: Int = 0,
    workspaceContext: dev.ddgrcf.sidekick.vm.WorkspaceContextUi? = null,
    turnStartedMs: Long? = null,
    pendingInsertSnippet: Pair<Int, String>? = null,
    dismissSignal: Int,
    pendingAttachments: List<PendingAttachment>,
    quotedMessage: QuotedMessage?,
    fileSuggestions: List<WorkspaceFileSuggestion>,
    slashCommands: List<SlashCommandSuggestion>,
    screenLines: List<AnsiLine>,
    onPopupVisibleChanged: (Boolean) -> Unit = {},
    onSearchFiles: (String) -> Unit,
    onClearQuote: () -> Unit,
    onAddAttachment: (PendingAttachment) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSendInput: (String, Boolean) -> Unit,
    onSendKey: (Key) -> Unit,
    onInterruptTurn: () -> Unit = { onSendKey(Key.KEY_CTRL_C) },
    onToggleLivePtyStream: (Boolean) -> Unit = {},
    onOpenSettingsSheet: () -> Unit = {},
    onOpenBtw: (QuotedMessage?, String?) -> Unit = { _, _ -> },
    onCompactSession: (String) -> Unit = { instructions ->
        val cmd = if (instructions.isBlank()) "/compact" else "/compact ${instructions.trim()}"
        onSendInput(cmd, true)
    },
    onRespondApproval: (requestId: String, decision: String, feedback: String) -> Unit = { _, _, _ -> },
    onRespondUserInput: (requestId: String, answers: List<RuntimeAnswerInput>, cancelled: Boolean) -> Unit = { _, _, _ -> },
    onFocusChanged: (Boolean) -> Unit,
) {
    var fieldState by rememberSaveable(draftKey, stateSaver = TextFieldValue.Saver) {
        val initial = SessionDraftCache.get(draftKey)
        mutableStateOf(TextFieldValue(text = initial, selection = TextRange(initial.length)))
    }
    var autocompleteDismissed by rememberSaveable { mutableStateOf(false) }
    val text = fieldState.text
    val slashQuery = remember(text) { extractLeadingSlashQuery(text) }
    val atMatch = remember(text, slashQuery) {
        if (slashQuery == null) COMPOSER_AT_MENTION_REGEX.find(text) else null
    }
    val atQuery = atMatch?.groupValues?.getOrNull(1)

    fun updateText(newText: String) {
        autocompleteDismissed = false
        SessionDraftCache.put(draftKey, newText)
        fieldState = TextFieldValue(text = newText, selection = TextRange(newText.length))
    }

    var composerFocused by remember { mutableStateOf(false) }
    var showMediaSheet by rememberSaveable { mutableStateOf(false) }
    var showChatFileExplorer by rememberSaveable { mutableStateOf(false) }
    var livePtySlashMode by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val extras = SidekickThemeExtras.colors
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val view = LocalView.current

    fun hideKeyboard() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    // Clearing a live IME composition is not the same as clearing text: the keyboard
    // re-commits the old composition a frame later and the sent prompt reappears in the
    // field. Drop focus first, then reset the value with an explicit empty composition.
    fun clearComposer() {
        hideKeyboard()
        autocompleteDismissed = false
        SessionDraftCache.put(draftKey, "")
        fieldState = TextFieldValue(text = "", selection = TextRange(0), composition = null)
    }

    LaunchedEffect(pendingInsertSnippet?.first) {
        val snippet = pendingInsertSnippet?.second
        if (!snippet.isNullOrBlank()) {
            val next = if (fieldState.text.isBlank()) snippet else "${fieldState.text.trimEnd()}\n$snippet"
            updateText(next)
        }
    }

    LaunchedEffect(dismissSignal) {
        if (dismissSignal > 0) {
            livePtySlashMode = false
            autocompleteDismissed = true
        }
    }
    LaunchedEffect(atQuery) {
        if (atQuery != null) {
            onSearchFiles(atQuery)
        }
    }
    LaunchedEffect(slashQuery) {
        if (slashQuery == null && livePtySlashMode) {
            livePtySlashMode = false
        }
    }

    val filteredCommands = remember(slashCommands, slashQuery) {
        if (slashQuery == null) {
            emptyList()
        } else {
            val q = slashQuery.trim().lowercase()
            if (q.isEmpty()) {
                slashCommands
            } else {
                val prefix = slashCommands.filter { it.name.lowercase().startsWith(q) }
                val rest = slashCommands.filter {
                    !it.name.lowercase().startsWith(q) &&
                        (it.name.lowercase().contains(q) || it.description.lowercase().contains(q))
                }
                prefix + rest
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val att = withContext(Dispatchers.IO) { resolvePendingAttachment(context, uri, MediaKind.IMAGE, "image/*") }
                onAddAttachment(att)
            }
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val att = withContext(Dispatchers.IO) { resolvePendingAttachment(context, uri, MediaKind.VIDEO, "video/*") }
                onAddAttachment(att)
            }
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val att = withContext(Dispatchers.IO) { resolvePendingAttachment(context, uri, MediaKind.AUDIO, "audio/*") }
                onAddAttachment(att)
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val att = withContext(Dispatchers.IO) { resolvePendingAttachment(context, uri, null, "application/octet-stream") }
                onAddAttachment(att)
            }
        }
    }

    fun dispatchSend() {
        val trimmedRaw = text.trim()
        val lowerRaw = trimmedRaw.lowercase()
        if (lowerRaw == "/btw" || lowerRaw.startsWith("/btw ")) {
            val q = trimmedRaw.drop(4).trim()
            val quote = quotedMessage
            livePtySlashMode = false
            onClearQuote()
            clearComposer()
            onOpenBtw(quote, q.ifBlank { null })
            return
        }
        val payload = formatMessageWithQuote(quotedMessage, text)
        val pendingApproval = pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.APPROVAL }
        val pendingUserInput = if (pendingApproval == null) {
            pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.USER_INPUT }
        } else {
            null
        }
        val trimmedCmd = payload.trim().lowercase()
        val isSettingsSlashCmd = pendingApproval == null &&
            pendingUserInput == null &&
            pendingAttachments.isEmpty() &&
            quotedMessage == null &&
            sessionConfig != null &&
            trimmedCmd in setOf("/model", "/models", "/thinking", "/settings", "/config", "/context")
        val isCompactSlashCmd = pendingApproval == null &&
            pendingUserInput == null &&
            pendingAttachments.isEmpty() &&
            quotedMessage == null &&
            (trimmedCmd == "/compact" || trimmedCmd.startsWith("/compact "))
        when {
            isSettingsSlashCmd -> {
                livePtySlashMode = false
                clearComposer()
                onOpenSettingsSheet()
            }
            isCompactSlashCmd -> {
                val focus = trimmedRaw.drop(8).trim()
                livePtySlashMode = false
                clearComposer()
                onCompactSession(focus)
            }
            payload.isNotEmpty() && pendingApproval != null -> {
                onRespondApproval(pendingApproval.requestId, "decline", payload)
                livePtySlashMode = false
                onClearQuote()
                clearComposer()
            }
            payload.isNotEmpty() && pendingUserInput != null -> {
                val qid = pendingUserInput.questions.firstOrNull()?.id ?: pendingUserInput.requestId
                onRespondUserInput(
                    pendingUserInput.requestId,
                    listOf(RuntimeAnswerInput(questionId = qid, customText = payload.trim())),
                    false,
                )
                livePtySlashMode = false
                onClearQuote()
                clearComposer()
            }
            payload.isNotEmpty() || pendingAttachments.isNotEmpty() -> {
                onSendInput(payload, true)
                livePtySlashMode = false
                onClearQuote()
                clearComposer()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val topApproval = pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.APPROVAL }
        val topUserInput = if (topApproval == null) {
            pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.USER_INPUT }
        } else {
            null
        }
        if (topApproval != null) {
            DockedApprovalCard(
                request = topApproval,
                onDecision = { dec ->
                    onRespondApproval(topApproval.requestId, dec, "")
                },
                onOpenBtw = {
                    val excerpt = listOf(topApproval.title, topApproval.detail)
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                        .take(240)
                    val author = "待审批 · ${topApproval.toolName.ifBlank { "工具" }}"
                    onOpenBtw(QuotedMessage(author, excerpt), null)
                },
            )
        } else if (topUserInput != null) {
            DockedUserInputCard(
                request = topUserInput,
                expandSignal = expandRequestSignal,
                onSubmit = { answers, cancelled ->
                    onRespondUserInput(topUserInput.requestId, answers, cancelled)
                    hideKeyboard()
                },
                onOpenBtw = {
                    val excerpt = topUserInput.questions
                        .joinToString("\n") { it.question }
                        .take(240)
                    onOpenBtw(QuotedMessage("Agent 提问", excerpt), null)
                },
            )
        }

        val showSlashPopup = !autocompleteDismissed && (slashQuery != null || livePtySlashMode)
        val showAtPopup = !autocompleteDismissed && slashQuery == null && !livePtySlashMode && atQuery != null && fileSuggestions.isNotEmpty()
        LaunchedEffect(showSlashPopup || showAtPopup) {
            onPopupVisibleChanged(showSlashPopup || showAtPopup)
        }

        AnimatedVisibility(visible = showSlashPopup) {
            SlashCommandAutocompleteSheet(
                tool = tool,
                commands = filteredCommands,
                livePtyMode = livePtySlashMode,
                screenLines = screenLines,
                onToggleLivePty = {
                    val next = !livePtySlashMode
                    livePtySlashMode = next
                    onToggleLivePtyStream(next)
                    if (next) {
                        onSendInput("/", false)
                    } else {
                        onSendKey(Key.KEY_ESCAPE)
                    }
                },
                onSelectCommand = { cmd ->
                    livePtySlashMode = false
                    val lower = cmd.name.lowercase()
                    val isSettingsCmd = lower in setOf("model", "models", "thinking", "settings", "config", "context")
                    if (lower == "btw") {
                        val quote = quotedMessage
                        onClearQuote()
                        clearComposer()
                        onOpenBtw(quote, null)
                    } else if (isSettingsCmd && sessionConfig != null) {
                        SidekickHaptics.tick(view)
                        updateText("")
                        hideKeyboard()
                        onOpenSettingsSheet()
                    } else if (cmd.argsHint.isBlank() && lower in setOf(
                            "model", "models", "thinking", "settings", "config", "theme", "resume", "tree",
                        )
                    ) {
                        SidekickHaptics.tick(view)
                        updateText("")
                        onSendInput("/${cmd.name}", true)
                        hideKeyboard()
                    } else {
                        updateText(if (cmd.argsHint.isNotBlank()) "/${cmd.name} " else "/${cmd.name}")
                    }
                },
                onSendKey = onSendKey,
            )
        }

        AnimatedVisibility(visible = showAtPopup) {
            FileMentionAutocompleteSheet(
                files = fileSuggestions,
                onSelectFile = { file ->
                    val range = atMatch?.range
                    if (range != null) {
                        val leadingSpace = if (text.substring(range).startsWith(" ")) " " else ""
                        updateText(text.replaceRange(range, "$leadingSpace@${file.relPath} "))
                    } else {
                        updateText("$text@${file.relPath} ")
                    }
                },
            )
        }

        var highContextNudgeDismissed by rememberSaveable(draftKey) { mutableStateOf(false) }
        val highCtxPercent = sessionConfig?.contextUsage?.percent ?: -1
        AnimatedVisibility(visible = highCtxPercent >= 85 && !highContextNudgeDismissed && !isRunning) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("high_context_nudge_banner"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "上下文已用 $highCtxPercent%，建议压缩释放空间",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            SidekickHaptics.click(view)
                            highContextNudgeDismissed = true
                            onCompactSession("")
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("压缩", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    IconButton(
                        onClick = { highContextNudgeDismissed = true },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "忽略提示",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = quotedMessage != null) {
            quotedMessage?.let { quote ->
                QuotedMessageBanner(
                    quote = quote,
                    onClear = onClearQuote,
                )
            }
        }

        AnimatedVisibility(visible = pendingAttachments.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(pendingAttachments, key = { it.id }) { att ->
                    PendingAttachmentChip(att = att, onRemove = { onRemoveAttachment(att.id) })
                }
            }
        }

        // Composer: one line when idle (field + send), and a bottom action row once the user is
        // typing. The send affordance always sits on the last row so a prompt that grew to four
        // lines can never lift it into the air.
        val composerExpanded = composerFocused || text.isNotEmpty() ||
            pendingAttachments.isNotEmpty() || quotedMessage != null
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, extras.hairline),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val hasPayloadNow = text.isNotEmpty() || quotedMessage != null || pendingAttachments.isNotEmpty()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextField(
                        value = fieldState,
                        onValueChange = { next ->
                            autocompleteDismissed = false
                            SessionDraftCache.put(draftKey, next.text)
                            fieldState = next
                            val nextSlash = extractLeadingSlashQuery(next.text)
                            val nextAt = if (nextSlash == null) {
                                COMPOSER_AT_MENTION_REGEX.find(next.text)?.groupValues?.getOrNull(1)
                            } else {
                                null
                            }
                            if (nextAt != null && nextAt != atQuery) {
                                onSearchFiles(nextAt)
                            }
                        },
                        placeholder = {
                            val pendingApprovalNow = pendingRuntimeRequests.any { it.kind == RuntimeRequestKindUi.APPROVAL }
                            val pendingInputNow = !pendingApprovalNow && pendingRuntimeRequests.any { it.kind == RuntimeRequestKindUi.USER_INPUT }
                            Text(
                                text = when {
                                    pendingApprovalNow -> "输入反馈以拒绝并引导 Agent…"
                                    pendingInputNow -> "输入文字直接回复当前提问…"
                                    isRunning -> "运行中，输入内容可插队引导…"
                                    else -> "输入指令…"
                                },
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
                        singleLine = false,
                        maxLines = 4,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                        keyboardActions = KeyboardActions.Default,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp, max = 112.dp)
                            .padding(start = 8.dp, end = if (composerExpanded) 8.dp else 0.dp, top = 2.dp)
                            .onFocusChanged {
                                if (it.isFocused) autocompleteDismissed = false
                                composerFocused = it.isFocused
                                onFocusChanged(it.isFocused)
                            },
                    )
                    // Idle: the send affordance rides the field's own row and the action row is gone.
                    if (!composerExpanded) {
                        ComposerTrailingControls(
                            isRunning = isRunning,
                            interrupting = interruptingTurn,
                            hasPayload = hasPayloadNow,
                            onSend = { dispatchSend() },
                            onInterrupt = onInterruptTurn,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = composerExpanded,
                    enter = expandVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                        fadeIn(animationSpec = tween(160)),
                    exit = shrinkVertically(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                        fadeOut(animationSpec = tween(120)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { showMediaSheet = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "添加附件",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (sessionConfig != null) {
                            ComposerConfigIcon(
                                config = sessionConfig,
                                onClick = onOpenSettingsSheet,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        ComposerTrailingControls(
                            isRunning = isRunning,
                            interrupting = interruptingTurn,
                            hasPayload = hasPayloadNow,
                            onSend = { dispatchSend() },
                            onInterrupt = onInterruptTurn,
                        )
                    }
                }
            }
        }
    }

    if (showMediaSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMediaSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text("添加到 ${ToolVisuals.label(tool)}", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                HairlineDivider()
                MediaPickerTile(
                    icon = Icons.Rounded.FolderOpen,
                    title = "聊天软件文件（微信 / QQ / 飞书）",
                    subtitle = "探查近期接收的文档、压缩包与媒体文件（≤ 16 MiB）",
                    onClick = {
                        showMediaSheet = false
                        showChatFileExplorer = true
                    },
                )
                HairlineDivider(Modifier.padding(start = 34.dp))
                MediaPickerTile(
                    icon = Icons.Rounded.Description,
                    title = "常规文件（PDF / 文档 / 代码 / 压缩包）",
                    subtitle = "从系统文件管理器选择任意本地文件（≤ 16 MiB）",
                    onClick = {
                        showMediaSheet = false
                        filePicker.launch(arrayOf("*/*"))
                    },
                )
                HairlineDivider(Modifier.padding(start = 34.dp))
                MediaPickerTile(
                    icon = Icons.Rounded.Image,
                    title = "图片",
                    subtitle = "选择本地图片并端到端加密发送（≤ 16 MiB）",
                    onClick = {
                        showMediaSheet = false
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                )
                HairlineDivider(Modifier.padding(start = 34.dp))
                MediaPickerTile(
                    icon = Icons.Rounded.Videocam,
                    title = "视频",
                    subtitle = "选择本地视频并端到端加密发送（≤ 16 MiB）",
                    onClick = {
                        showMediaSheet = false
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                )
                HairlineDivider(Modifier.padding(start = 34.dp))
                MediaPickerTile(
                    icon = Icons.Rounded.AudioFile,
                    title = "音频",
                    subtitle = "选择本地音频并端到端加密发送（≤ 16 MiB）",
                    onClick = {
                        showMediaSheet = false
                        audioPicker.launch("audio/*")
                    },
                )
                HairlineDivider(Modifier.padding(start = 34.dp))
                MediaPickerTile(
                    icon = Icons.Rounded.ContentPaste,
                    title = "粘贴剪贴板",
                    subtitle = "插入当前系统剪贴板文本",
                    onClick = {
                        showMediaSheet = false
                        val clip = clipboard.getText()?.text
                        if (!clip.isNullOrEmpty()) updateText(text + clip)
                    },
                )
            }
        }
    }

    if (showChatFileExplorer) {
        ChatAppFileExplorerSheet(
            onDismiss = { showChatFileExplorer = false },
            onSelectFile = { att ->
                onAddAttachment(att)
                showChatFileExplorer = false
            },
            onOpenSystemPicker = {
                showChatFileExplorer = false
                filePicker.launch(arrayOf("*/*"))
            },
        )
    }
}

@Composable
private fun ComposerTrailingControls(
    isRunning: Boolean,
    interrupting: Boolean = false,
    hasPayload: Boolean,
    onSend: () -> Unit,
    onInterrupt: () -> Unit,
) {
    if (isRunning) {
        ComposerStopButton(interrupting = interrupting, onClick = onInterrupt)
        if (hasPayload) {
            Spacer(Modifier.width(4.dp))
            val view = LocalView.current
            val steerInteraction = remember { MutableInteractionSource() }
            val steerPressed by steerInteraction.collectIsPressedAsState()
            var steerHapticFired by remember { mutableStateOf(false) }
            LaunchedEffect(steerPressed) {
                if (steerPressed) {
                    SidekickHaptics.click(view)
                    steerHapticFired = true
                }
            }
            val steerScale by animateFloatAsState(
                targetValue = if (steerPressed) 0.92f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessHigh,
                ),
                label = "composer_steer_scale",
            )
            Surface(
                onClick = {
                    if (!steerHapticFired) {
                        SidekickHaptics.click(view)
                    }
                    steerHapticFired = false
                    onSend()
                },
                interactionSource = steerInteraction,
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .graphicsLayer {
                        scaleX = steerScale
                        scaleY = steerScale
                    }
                    .semantics { contentDescription = "插队发送" }
                    .testTag("composer_steer_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "插队",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    } else {
        ComposerSendButton(
            enabled = hasPayload,
            onClick = onSend,
            modifier = Modifier.testTag("composer_send_button"),
        )
    }
}

@Composable
private fun ComposerSendButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed, enabled) {
        if (pressed && enabled) {
            SidekickHaptics.click(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "composer_send_scale",
    )

    val bg = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                enabled = enabled,
                onClick = {
                    if (!hapticFiredOnPress && enabled) {
                        SidekickHaptics.click(view)
                    }
                    hapticFiredOnPress = false
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = bg,
            modifier = Modifier
                .size(36.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .alpha(if (enabled) 1f else 0.45f),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = "发送",
                    tint = fg,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun ComposerStopButton(
    interrupting: Boolean = false,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            SidekickHaptics.heavy(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "composer_stop_scale",
    )

    Box(
        modifier = Modifier.size(44.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (interrupting) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(42.dp)
                    .testTag("composer_stop_progress"),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .testTag("composer_stop_button")
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                    onClick = {
                        if (!hapticFiredOnPress) {
                            SidekickHaptics.heavy(view)
                        }
                        hapticFiredOnPress = false
                        onClick()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .size(36.dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "停止生成",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingAttachmentChip(
    att: PendingAttachment,
    onRemove: () -> Unit,
) {
    val icon = when (att.kind) {
        MediaKind.IMAGE -> Icons.Rounded.Image
        MediaKind.VIDEO -> Icons.Rounded.Videocam
        MediaKind.AUDIO -> Icons.Rounded.AudioFile
        MediaKind.FILE -> Icons.Rounded.Description
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = att.kind.label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Column(
                modifier = Modifier
                    .widthIn(max = 140.dp)
                    .padding(vertical = 6.dp),
            ) {
                Text(
                    text = att.name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        if (att.sizeBytes > 0) append(formatByteSize(att.sizeBytes)).append(" · ")
                        append(if (att.usesBlobTier) "Blob" else "Noise")
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.Close, contentDescription = "移除附件", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun MediaPickerTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun KeycapChip(
    label: String,
    danger: Boolean,
    onClick: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "keycap_scale",
    )

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = {
                    if (!hapticFiredOnPress) {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                    hapticFiredOnPress = false
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (danger) extras.keycapDangerBg else extras.keycapBg,
            border = BorderStroke(
                width = if (pressed) 1.5.dp else 1.dp,
                color = when {
                    danger -> MaterialTheme.colorScheme.error.copy(alpha = if (pressed) 0.85f else 0.45f)
                    pressed -> MaterialTheme.colorScheme.primary
                    else -> extras.keycapBorder
                },
            ),
            modifier = Modifier.graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 30.dp)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = if (danger) extras.keycapDangerText else extras.keycapText,
                )
            }
        }
    }
}

private fun extractLeadingSlashQuery(text: String): String? {
    if (text.contains('\n') || !text.startsWith("/")) return null
    val rest = text.removePrefix("/")
    return if (rest.none { it.isWhitespace() }) rest else null
}

private fun formatMessageWithQuote(quote: QuotedMessage?, text: String): String {
    val body = text.trim()
    if (quote == null) return text
    val line = "> [${quote.author}]: ${quote.excerpt.replace('\n', ' ').trim()}"
    return if (body.isEmpty()) line else "$line\n\n$text"
}

@Composable
private fun QuotedMessageBanner(
    quote: QuotedMessage,
    onClear: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "引用 ${quote.author}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = quote.excerpt,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onClear) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "取消引用",
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SlashCommandAutocompleteSheet(
    tool: String,
    commands: List<SlashCommandSuggestion>,
    livePtyMode: Boolean,
    screenLines: List<AnsiLine>,
    onToggleLivePty: () -> Unit,
    onSelectCommand: (SlashCommandSuggestion) -> Unit,
    onSendKey: (Key) -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (livePtyMode) "终端实时菜单 · ${ToolVisuals.label(tool)}"
                        else "命令 · ${ToolVisuals.label(tool)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onToggleLivePty,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = if (livePtyMode) "返回列表" else "终端实时 >_",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            HairlineDivider()
            if (livePtyMode) {
                val tailLines = remember(screenLines) {
                    screenLines
                        .map { l -> l.spans.joinToString("") { it.text }.trimEnd() }
                        .filter { it.isNotBlank() }
                        .takeLast(8)
                }
                Surface(
                    color = extras.terminalBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (tailLines.isEmpty()) "已向终端输入 /，等待 PTY 补全菜单输出…"
                        else tailLines.joinToString("\n"),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = extras.terminalFg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        "↑" to Key.KEY_UP,
                        "↓" to Key.KEY_DOWN,
                        "Tab" to Key.KEY_TAB,
                        "⏎" to Key.KEY_ENTER,
                        "Esc" to Key.KEY_ESCAPE,
                    ).forEach { (label, key) ->
                        KeycapChip(label = label, danger = false, onClick = { onSendKey(key) })
                    }
                }
            } else if (commands.isEmpty()) {
                Text(
                    text = "没有匹配的命令，可点右上角「终端实时 >_」直连 CLI 菜单",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 150.dp),
                ) {
                    itemsIndexed(commands, key = { _, c -> "${c.source}_${c.name}" }) { idx, cmd ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onSelectCommand(cmd) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "/${cmd.name}",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (cmd.argsHint.isNotBlank()) {
                                        Text(
                                            text = cmd.argsHint,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                if (cmd.description.isNotBlank()) {
                                    Text(
                                        text = cmd.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Text(
                                text = cmd.source.tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (idx < commands.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileMentionAutocompleteSheet(
    files: List<WorkspaceFileSuggestion>,
    onSelectFile: (WorkspaceFileSuggestion) -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "引用工作区文件",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            HairlineDivider()
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 150.dp),
            ) {
                itemsIndexed(files, key = { _, f -> f.relPath }) { idx, file ->
                    val name = file.relPath.substringAfterLast('/')
                    val parent = file.relPath.substringBeforeLast('/', "")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onSelectFile(file) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (parent.isNotBlank()) {
                                Text(
                                    text = parent,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (file.sizeBytes > 0L) {
                            Text(
                                text = formatByteSize(file.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (idx < files.lastIndex) {
                        HairlineDivider(Modifier.padding(start = 40.dp))
                    }
                }
            }
        }
    }
}

private fun resolvePendingAttachment(
    context: Context,
    uri: Uri,
    kind: MediaKind?,
    defaultMime: String,
): PendingAttachment {
    var name = uri.lastPathSegment ?: "attachment"
    var size = 0L
    val rawMime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { if (it.isNotBlank()) name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
    }
    val mime = rawMime.ifBlank { inferMimeTypeFromName(name, defaultMime) }
    return PendingAttachment(
        id = UUID.randomUUID().toString(),
        uri = uri.toString(),
        name = name,
        mimeType = mime,
        sizeBytes = size,
        kind = kind ?: inferMediaKind(mime, name),
    )
}

private fun formatByteSize(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KiB"
    else -> String.format(Locale.US, "%.1f MiB", bytes / (1024.0 * 1024.0))
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}

internal fun parseBtwAsideMessage(raw: String): Pair<String, String>? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val quotePrefix = "> **[旁白 /btw]**"
    if (trimmed.startsWith(quotePrefix)) {
        val rest = trimmed.removePrefix(quotePrefix)
        val firstNewline = rest.indexOf('\n')
        return if (firstNewline >= 0) {
            val q = rest.substring(0, firstNewline).trim()
            val body = rest.substring(firstNewline + 1).trim()
            q to body
        } else {
            rest.trim() to ""
        }
    }
    val boldPrefix = "**[旁白 /btw]**"
    if (trimmed.startsWith(boldPrefix)) {
        return "" to trimmed.removePrefix(boldPrefix).trim()
    }
    val plainPrefix = "[旁白 /btw]"
    if (trimmed.startsWith(plainPrefix)) {
        return "" to trimmed.removePrefix(plainPrefix).trim()
    }
    return null
}

@Composable
private fun BtwAsideCard(
    question: String,
    answer: String,
    onCopyCode: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("btw_aside_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.QuestionAnswer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "旁白 /btw · 未计入主上下文",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (question.isNotBlank()) {
                Text(
                    text = question,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                HairlineDivider()
            }
            if (answer.isNotBlank()) {
                MarkdownContent(
                    md = answer,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    onCopyCode = onCopyCode,
                )
            }
        }
    }
}

@Composable
private fun SystemEventDividerRow(turn: ChatTurn.SystemEvent) {
    val extras = SidekickThemeExtras.colors
    val isPending = turn.kind == "compact_started"
    val borderColor = when {
        turn.isError -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
        isPending -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        else -> extras.hairline
    }
    val containerColor = when {
        turn.isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.32f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = when {
        turn.isError -> MaterialTheme.colorScheme.error
        isPending -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("system_event_row_${turn.kind}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HairlineDivider(modifier = Modifier.weight(1f))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = containerColor,
            border = BorderStroke(0.5.dp, borderColor),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when {
                        isPending -> CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.6.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        turn.isError -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp),
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = turn.title,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = if (turn.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (turn.detail.isNotBlank()) {
                    Text(
                        text = turn.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        HairlineDivider(modifier = Modifier.weight(1f))
    }
}
