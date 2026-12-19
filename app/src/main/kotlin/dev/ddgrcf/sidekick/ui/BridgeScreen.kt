package dev.ddgrcf.sidekick.ui

import androidx.compose.material3.TabRowDefaults
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.toFallbackActivity
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.proto.v1.Workspace
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.BridgeViewModel
import dev.ddgrcf.sidekick.vm.ConversationKey
import dev.ddgrcf.sidekick.vm.liveConversations
import dev.ddgrcf.sidekick.vm.liveKey
import dev.ddgrcf.sidekick.vm.QuotaInfoUi
import dev.ddgrcf.sidekick.vm.WorkspacePickerUiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.clickable

@Composable
fun BridgeScreen(
    bridgeId: String,
    bridgeName: String,
    vm: BridgeViewModel,
    onBack: () -> Unit,
    onOpenSession: (sid: String, tool: String, title: String, convId: String, structured: Boolean) -> Unit,
    onOpenHistory: (HistoryEntity) -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    LaunchedEffect(bridgeId) { vm.onScreenVisible(bridgeId) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, bridgeId) {
        var skipInitialResume = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (skipInitialResume) {
                    skipInitialResume = false
                } else {
                    vm.refreshSessionsQuietly(bridgeId)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val tools by vm.tools.collectAsStateWithLifecycle()
    val workspaces by vm.workspaces.collectAsStateWithLifecycle()
    val toolQuotas by vm.toolQuotas.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val syncingHistory by vm.syncingHistory.collectAsStateWithLifecycle()
    val pullRefreshing by vm.pullRefreshing.collectAsStateWithLifecycle()
    val startingSession by vm.startingSession.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val hiddenHistoryCount by vm.hiddenHistoryCount.collectAsStateWithLifecycle()
    val sessionActivities by vm.sessionActivities.collectAsStateWithLifecycle()
    val aiTitlesByKey by vm.aiTitlesByKey.collectAsStateWithLifecycle()
    val summarySheet by vm.summarySheet.collectAsStateWithLifecycle()
    val briefingSheet by vm.briefingSheet.collectAsStateWithLifecycle()
    val handoverBusy by vm.handoverBusy.collectAsStateWithLifecycle()
    val workspacePicker by vm.workspacePicker.collectAsStateWithLifecycle()

    BridgeContent(
        bridgeName = bridgeName,
        bridgeId = bridgeId,
        sessions = sessions,
        history = history,
        sessionActivities = sessionActivities,
        aiTitlesByKey = aiTitlesByKey,
        tools = tools,
        workspaces = workspaces,
        toolQuotas = toolQuotas,
        refreshPickerQuotas = vm::refreshPickerQuotas,
        loading = loading,
        syncingHistory = syncingHistory,
        pullRefreshing = pullRefreshing,
        startingSession = startingSession,
        error = error,
        hiddenHistoryCount = hiddenHistoryCount,
        onBack = onBack,
        onRefresh = { vm.refresh(userInitiated = true) },
        onOpenBriefing = { vm.openWorkstationBriefing(bridgeName) },
        onOpenSessionSummary = { s ->
            val resolvedTitle = s.convId?.let { aiTitlesByKey[it] } ?: aiTitlesByKey[s.sid] ?: (s.title ?: s.sid)
            vm.openSessionSummary(s.sid, s.convId.orEmpty(), s.tool, resolvedTitle, s.cwd)
        },
        onOpenHistorySummary = { h ->
            val resolvedTitle = aiTitlesByKey[h.convId] ?: (h.title ?: h.convId)
            vm.openSessionSummary(h.convId, h.convId, h.tool, resolvedTitle, h.cwd)
        },
        onClickSession = { s ->
            val resolvedTitle = s.convId?.let { aiTitlesByKey[it] } ?: aiTitlesByKey[s.sid] ?: (s.title ?: s.sid)
            onOpenSession(s.sid, s.tool, resolvedTitle, s.convId ?: "", vm.isStructured(s.tool))
        },
        onClickHistory = onOpenHistory,
        onStartNew = { tool, cwd ->
            if (tool.equals("shell", ignoreCase = true)) {
                vm.startShellTerminal(cwd) { sid, title ->
                    onOpenSession(sid, "shell", title, "", false)
                }
            } else {
                vm.startOrResume(tool, cwd) { sid, convId, structured ->
                    onOpenSession(sid, tool, sid, convId, structured)
                }
            }
        },
        handoverBusy = handoverBusy,
        onHandoverSession = { sourceSid, targetTool, targetSid, note, includeCtx ->
            vm.handover(sourceSid, targetTool, targetSid, note, includeCtx) { sid, tool, title, convId, structured ->
                onOpenSession(sid, tool, title, convId, structured)
            }
        },
        onDeleteSession = vm::deleteSession,
        onDeleteHistory = vm::deleteHistory,
        onRestoreHiddenHistory = vm::restoreHiddenHistory,
        workspacePicker = workspacePicker,
        onOpenWorkspacePicker = { vm.openWorkspacePicker() },
        onCloseWorkspacePicker = vm::closeWorkspacePicker,
        onBrowseWorkspaceDir = { path -> vm.browseWorkspaceDir(path) },
        onToggleWorkspaceHidden = vm::toggleWorkspacePickerHidden,
        onCreateWorkspaceFolder = { folderName, registerAsWorkspace, onSelected ->
            vm.createWorkspaceFolder(folderName, registerAsWorkspace, onSelected)
        },
        onSelectCurrentWorkspace = { onSelected ->
            vm.selectCurrentDirAsWorkspace(onSelected)
        },
    )

    ConversationSummarySheet(
        visible = summarySheet.visible,
        tool = summarySheet.tool,
        fallbackTitle = summarySheet.fallbackTitle,
        cwd = summarySheet.cwd,
        state = summarySheet.state,
        showOpenSessionButton = true,
        onDismiss = vm::dismissSessionSummary,
        onIncrementalUpdate = vm::incrementalUpdateSessionSummary,
        onRefreshSummary = vm::refreshSessionSummary,
        onOpenSession = {
            val liveMatch = sessions.firstOrNull {
                if (summarySheet.convId.isBlank()) it.sid == summarySheet.sid
                else it.liveKey() == ConversationKey(bridgeId, summarySheet.tool, summarySheet.convId)
            }
            if (liveMatch != null) {
                val resolvedTitle = liveMatch.convId?.let { aiTitlesByKey[it] }
                    ?: aiTitlesByKey[liveMatch.sid]
                    ?: (liveMatch.title ?: liveMatch.sid)
                onOpenSession(
                    liveMatch.sid,
                    liveMatch.tool,
                    resolvedTitle,
                    liveMatch.convId.orEmpty(),
                    vm.isStructured(liveMatch.tool),
                )
            } else {
                val histMatch = history.firstOrNull { it.tool == summarySheet.tool && it.convId == summarySheet.convId }
                if (histMatch != null) {
                    onOpenHistory(histMatch)
                } else if (summarySheet.convId.isBlank()) {
                    onOpenSession(
                        summarySheet.sid,
                        summarySheet.tool,
                        summarySheet.state.smartTitle.ifBlank { summarySheet.fallbackTitle },
                        summarySheet.convId,
                        vm.isStructured(summarySheet.tool),
                    )
                }
            }
        },
        onOpenSettings = onOpenSettings,
    )

    WorkstationBriefingSheet(
        visible = briefingSheet.visible,
        bridgeName = briefingSheet.bridgeName.ifBlank { bridgeName },
        state = briefingSheet.state,
        followUpTurns = briefingSheet.followUpTurns,
        aiTitlesByKey = aiTitlesByKey,
        allSessions = sessions,
        pendingSends = vm.pendingSends.collectAsStateWithLifecycle().value,
        sendingPendingId = vm.sendingPendingId.collectAsStateWithLifecycle().value,
        onConfirmSend = vm::confirmPendingSend,
        onDismissSend = vm::dismissPendingSend,
        onDismiss = vm::dismissWorkstationBriefing,
        onIncrementalUpdate = vm::incrementalUpdateWorkstationBriefing,
        onRegenerate = vm::refreshWorkstationBriefing,
        onAskFollowUp = vm::askBriefingFollowUp,
        onOpenSession = { s ->
            val resolvedTitle = s.convId?.let { aiTitlesByKey[it] } ?: aiTitlesByKey[s.sid] ?: (s.title ?: s.sid)
            onOpenSession(s.sid, s.tool, resolvedTitle, s.convId.orEmpty(), vm.isStructured(s.tool))
        },
        onOpenSettings = onOpenSettings,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BridgeContent(
    bridgeName: String,
    sessions: List<SessionEntity>,
    history: List<HistoryEntity>,
    tools: List<ToolInfo>,
    workspaces: List<Workspace>,
    error: String?,
    toolQuotas: Map<String, QuotaInfoUi> = emptyMap(),
    refreshPickerQuotas: suspend () -> Unit = {},
    sessionActivities: Map<String, SessionLiveActivity> = emptyMap(),
    loading: Boolean = false,
    syncingHistory: Boolean = false,
    pullRefreshing: Boolean = false,
    startingSession: Boolean = false,
    isDemo: Boolean = false,
    hiddenHistoryCount: Int = 0,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onClickSession: (SessionEntity) -> Unit,
    onClickHistory: (HistoryEntity) -> Unit,
    onStartNew: (tool: String, cwd: String) -> Unit,
    onDeleteSession: (SessionEntity) -> Unit = {},
    onDeleteHistory: (HistoryEntity) -> Unit = {},
    onRestoreHiddenHistory: () -> Unit = {},
    aiTitlesByKey: Map<String, String> = emptyMap(),
    onOpenBriefing: (() -> Unit)? = null,
    onOpenSessionSummary: ((SessionEntity) -> Unit)? = null,
    onOpenHistorySummary: ((HistoryEntity) -> Unit)? = null,
    handoverBusy: Boolean = false,
    onHandoverSession: (
        sourceSid: String,
        targetTool: String,
        targetSid: String?,
        note: String,
        includeContext: Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
    workspacePicker: WorkspacePickerUiState = WorkspacePickerUiState(),
    onOpenWorkspacePicker: () -> Unit = {},
    onCloseWorkspacePicker: () -> Unit = {},
    onBrowseWorkspaceDir: (String) -> Unit = {},
    onToggleWorkspaceHidden: () -> Unit = {},
    onCreateWorkspaceFolder: (folderName: String, registerAsWorkspace: Boolean, onSelected: (String) -> Unit) -> Unit = { _, _, _ -> },
    onSelectCurrentWorkspace: ((String) -> Unit) -> Unit = {},
    bridgeId: String = "",
) {
    var tabIdx by rememberSaveable { mutableIntStateOf(0) }
    var showStartSheet by rememberSaveable { mutableStateOf(false) }
    var pickedWorkspaceCwd by remember { mutableStateOf<String?>(null) }
    var pickedWorkspaceSeq by remember { mutableIntStateOf(0) }
    var revealedKey by remember { mutableStateOf<String?>(null) }
    var pendingStopSession by remember { mutableStateOf<SessionEntity?>(null) }
    var sheetSession by remember { mutableStateOf<SessionEntity?>(null) }
    var handoverSource by remember { mutableStateOf<SessionEntity?>(null) }
    var sheetHistory by remember { mutableStateOf<HistoryEntity?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("conversation_view", 0)
    var pinned by remember { mutableStateOf(prefs.getStringSet("pinned", emptySet()).orEmpty().toSet()) }
    var archived by remember { mutableStateOf(prefs.getStringSet("archived", emptySet()).orEmpty().toSet()) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    fun SessionEntity.pinKey() = "$bridgeId:${convId?.ifBlank { null } ?: sid}"
    fun HistoryEntity.pinKey() = "$bridgeId:$convId"
    fun togglePin(id: String) {
        pinned = if (id in pinned) pinned - id else pinned + id
        prefs.edit().putStringSet("pinned", pinned).apply()
    }
    val liveByKey = remember(sessions) { liveConversations(sessions) }
    fun openEntry(entry: HistoryEntity) {
        val live = liveByKey[entry.historyKey()]
        if (live != null && entry.relation != "subagent") onClickSession(live) else onClickHistory(entry)
    }
    val matches = remember(query, sessions, history, aiTitlesByKey, pinned, archived, showArchived) {
        val term = query.trim()
        fun match(vararg values: String?) = term.isEmpty() || values.any { it?.contains(term, true) == true }
        val active = if (term.isEmpty()) sessions else sessions.filter {
            match(it.sid, it.title, it.tool, it.cwd, aiTitlesByKey[it.sid], it.convId?.let(aiTitlesByKey::get))
        }
        val past = history.filter {
            (it.pinKey() in archived) == showArchived &&
                match(it.convId, it.title, it.tool, it.cwd, it.preview, aiTitlesByKey[it.convId])
        }
        if (pinned.isEmpty()) active to past else active.sortedByDescending { it.pinKey() in pinned } to
            past.sortedByDescending { it.pinKey() in pinned }
    }
    val groups = remember(matches.second, query.isNotBlank()) {
        historyGroups(matches.second, searching = query.isNotBlank())
    }
    var relatedKey by rememberSaveable(bridgeId) { mutableStateOf<String?>(null) }
    val relatedGroup = relatedKey?.let { key -> groups.find { it.main.branchKey() == key && it.related.isNotEmpty() } }
    LaunchedEffect(relatedKey, relatedGroup == null) {
        if (relatedGroup == null) relatedKey = null
    }
    val sources = remember(history) { history.associateBy { it.historyKey() } }
    fun title(h: HistoryEntity) = aiTitlesByKey[h.convId] ?: h.title ?: h.convId
    val sessionsListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    fun showNotice(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val hasArchive = remember(history, archived) { history.any { it.pinKey() in archived } }
    val searchFocus = remember { FocusRequester() }
    fun closeSearch() {
        searching = false
        query = ""
    }
    LaunchedEffect(tabIdx, showArchived, query) {
        revealedKey = null
        if (searching || showArchived) {
            if (tabIdx == 0) sessionsListState.scrollToItem(0) else historyListState.scrollToItem(0)
        }
    }
    LaunchedEffect(sessionsListState.isScrollInProgress) {
        if (sessionsListState.isScrollInProgress) revealedKey = null
    }
    LaunchedEffect(historyListState.isScrollInProgress) {
        if (historyListState.isScrollInProgress) revealedKey = null
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(lifecycle, tabIdx) {
        if (tabIdx != 1) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = ZonedDateTime.now()
                today = now.toLocalDate()
                val midnight = today.plusDays(1).atStartOfDay(now.zone)
                kotlinx.coroutines.delay((midnight.toInstant().toEpochMilli() - now.toInstant().toEpochMilli()).coerceAtLeast(1L))
            }
        }
    }

    val historyRow: @Composable (HistoryEntity, Int, String?) -> Unit = { h, count, groupId ->
        val rowKey = "h::${h.branchKey()}"
        SwipeRevealActionRow(
            revealed = revealedKey == rowKey,
            actionLabel = "移除",
            actionContentDescription = "移除历史 ${h.convId}",
            actionIcon = Icons.Rounded.VisibilityOff,
            actionContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            actionContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            backgroundColor = if (groupId == null) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surface,
            onRevealChange = { open ->
                revealedKey = if (open) rowKey else if (revealedKey == rowKey) null else revealedKey
            },
            onClick = {
                SidekickHaptics.click(view)
                relatedKey = null
                openEntry(h)
            },
            onLongClick = {
                relatedKey = null
                sheetHistory = h
            },
            onAction = {
                revealedKey = null
                onDeleteHistory(h)
            },
        ) {
            HistoryRowContent(
                entry = h,
                displayTitle = title(h),
                activity = liveByKey[h.historyKey()]?.let { sessionActivities[it.sid] ?: it.toFallbackActivity() },
                sourceName = if (h.parentId.isBlank() || h.parentId == groupId) null
                    else sources[h.historyKey(h.parentId)]?.let { title(it) } ?: h.parentId.take(12),
                showRelation = groupId == null,
                today = today,
                count = count,
                onOpenRelated = {
                    SidekickHaptics.tick(view)
                    revealedKey = null
                    relatedKey = h.branchKey()
                },
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            SearchBarTransition(searching) { isSearching ->
                if (isSearching) {
                    LaunchedEffect(searching) { if (searching) searchFocus.requestFocus() }
                    SidekickTopSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索会话、工具或项目路径",
                        onClose = { closeSearch() },
                        focusRequester = searchFocus,
                    )
                } else {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(bridgeName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (isDemo) DemoTag()
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = {
                                SidekickHaptics.tick(view)
                                when {
                                    tabIdx == 1 && showArchived -> showArchived = false
                                    else -> onBack()
                                }
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                            }
                        },
                        actions = {
                            if (tabIdx == 1 && (hasArchive || showArchived)) {
                                IconButton({ showArchived = !showArchived }) {
                                    Icon(if (showArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive, if (showArchived) "返回历史" else "查看归档")
                                }
                            }
                            IconButton({
                                SidekickHaptics.tick(view)
                                searching = true
                            }) { Icon(Icons.Rounded.Search, contentDescription = "搜索会话") }
                            if (onOpenBriefing != null && sessions.isNotEmpty()) {
                                IconButton(onClick = {
                                    SidekickHaptics.click(view)
                                    onOpenBriefing()
                                }) {
                                    Icon(Icons.Rounded.Description, contentDescription = "工作站简报")
                                }
                            }
                            IconButton(onClick = {
                                SidekickHaptics.tick(view)
                                onRefresh()
                            }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                            }
                        },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tools.isNotEmpty() && !searching && !(tabIdx == 0 && sessions.isEmpty() && !loading && error.isNullOrBlank())) {
                FloatingActionButton(
                    onClick = {
                        SidekickHaptics.click(view)
                        showStartSheet = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 1.dp,
                        pressedElevation = 2.dp,
                        focusedElevation = 1.dp,
                        hoveredElevation = 2.dp,
                    ),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "新建会话")
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(
                selectedTabIndex = tabIdx,
                contentColor = MaterialTheme.colorScheme.secondary,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabIdx, matchContentSize = true),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                },
                containerColor = MaterialTheme.colorScheme.background,
                divider = { HairlineDivider() },
            ) {
                Tab(
                    selectedContentColor = MaterialTheme.colorScheme.secondary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selected = tabIdx == 0,
                    onClick = {
                        if (tabIdx != 0) SidekickHaptics.tick(view)
                        tabIdx = 0
                    },
                    text = { Text("会话 (${matches.first.size})") },
                )
                Tab(
                    selectedContentColor = MaterialTheme.colorScheme.secondary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selected = tabIdx == 1,
                    onClick = {
                        if (tabIdx != 1) SidekickHaptics.tick(view)
                        tabIdx = 1
                    },
                    text = {
                        Text(
                            text = if (showArchived) "已归档 (${groups.size})" else "全部历史 (${groups.size})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
            androidx.activity.compose.BackHandler(enabled = !searching && tabIdx == 1 && showArchived) { showArchived = false }
            if (searching) {
                androidx.activity.compose.BackHandler { closeSearch() }
                val onSessionsEmpty = tabIdx == 0 && matches.first.isEmpty() && (sessions.isNotEmpty() || !loading)
                val onHistoryEmpty = tabIdx == 1 && matches.second.isEmpty() && (history.isNotEmpty() || (!loading && !syncingHistory))
                if (query.isNotBlank() && error.isNullOrBlank() && (onSessionsEmpty || onHistoryEmpty)) {
                    val otherCount = if (tabIdx == 0) groups.size else matches.first.size
                    val otherLabel = if (tabIdx == 1) "会话" else if (showArchived) "已归档" else "全部历史"
                    EmptyStateView(
                        icon = Icons.Rounded.Search,
                        title = "没有匹配的会话",
                        subtitle = if (otherCount > 0) {
                            "当前标签无结果，但在「$otherLabel」中找到 $otherCount 条匹配"
                        } else {
                            "尝试更换关键词，或清空搜索条件"
                        },
                        actionLabel = if (otherCount > 0) "查看$otherLabel ($otherCount)" else "清空搜索",
                        onAction = if (otherCount > 0) {
                            {
                                SidekickHaptics.tick(view)
                                tabIdx = if (tabIdx == 0) 1 else 0
                            }
                        } else {
                            { query = "" }
                        },
                    )
                }
            }
            if (tabIdx == 1 && history.isNotEmpty() && matches.second.isEmpty() && query.isBlank()) {
                EmptyStateView(
                    icon = if (showArchived) Icons.Rounded.Archive else Icons.Rounded.History,
                    title = if (showArchived) "暂无归档" else "历史已归档",
                    subtitle = if (showArchived) "长按任意历史记录即可归档" else "已归档的历史可在归档视图中查看",
                    actionLabel = if (showArchived) "返回历史" else "查看归档",
                    onAction = { showArchived = !showArchived },
                )
            }
            if (startingSession) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "正在启动会话…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            PullToRefreshBox(
                isRefreshing = pullRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                if (tabIdx == 0) {
                    RefreshListColumn(
                        state = sessionsListState,
                        showProgress = !pullRefreshing && (loading || startingSession),
                    ) {
                        if (!error.isNullOrBlank()) {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                    ErrorBanner(error, actionLabel = "重试", onAction = onRefresh)
                                }
                            }
                        }
                        when {
                            loading && sessions.isEmpty() -> {
                                item {
                                    ListRowSkeleton(count = 4)
                                }
                            }
                            sessions.isEmpty() && query.isBlank() && error.isNullOrBlank() -> {
                                item {
                                    EmptyStateView(
                                        icon = TerminalIcon,
                                        title = "暂无运行中会话",
                                        subtitle = if (tools.isNotEmpty()) {
                                            "新建会话，或从历史记录继续之前的对话"
                                        } else {
                                            "当前未检测到运行中的会话"
                                        },
                                        actionLabel = if (tools.isNotEmpty()) "新建会话" else null,
                                        onAction = if (tools.isNotEmpty()) {
                                            { showStartSheet = true }
                                        } else null,
                                    )
                                }
                            }
                            sessions.isNotEmpty() -> {
                                itemsIndexed(
                                    matches.first,
                                    key = { _, it -> it.sid },
                                    contentType = { _, _ -> "live_session" },
                                ) { idx, s ->
                                    val rowKey = "s::${s.sid}"
                                    SwipeRevealActionRow(
                                        revealed = revealedKey == rowKey,
                                        actionLabel = if (s.live) "停止" else "移除",
                                        actionContentDescription = if (s.live) "停止会话 ${s.sid}" else "移除会话 ${s.sid}",
                                        actionIcon = if (s.live) Icons.Rounded.StopCircle else Icons.Rounded.DeleteOutline,
                                        onRevealChange = { open ->
                                            revealedKey = if (open) rowKey else if (revealedKey == rowKey) null else revealedKey
                                        },
                                        onClick = {
                                            SidekickHaptics.click(view)
                                            onClickSession(s)
                                        },
                                        onLongClick = {
                                            sheetSession = s
                                        },
                                        onAction = {
                                            revealedKey = null
                                            if (s.live) {
                                                pendingStopSession = s
                                            } else {
                                                onDeleteSession(s)
                                            }
                                        },
                                    ) {
                                        SessionItemRow(
                                            session = s,
                                            activity = sessionActivities[s.sid] ?: s.toFallbackActivity(),
                                            displayTitle = s.convId?.let { aiTitlesByKey[it] }
                                                ?: aiTitlesByKey[s.sid]
                                                ?: (s.title ?: s.sid),
                                            onOpenSummary = onOpenSessionSummary?.let { cb ->
                                                {
                                                    SidekickHaptics.tick(view)
                                                    cb(s)
                                                }
                                            },
                                        )
                                    }
                                    if (idx < matches.first.lastIndex) {
                                        HairlineDivider(Modifier.padding(start = 52.dp))
                                    } else {
                                        HairlineDivider()
                                    }
                                }
                            }
                        }
                    }
                } else {
                    RefreshListColumn(
                        state = historyListState,
                        showProgress = !pullRefreshing && (syncingHistory || startingSession),
                    ) {
                        if (!error.isNullOrBlank()) {
                            item {
                                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                    ErrorBanner(error, actionLabel = "重试", onAction = onRefresh)
                                }
                            }
                        }
                        if (hiddenHistoryCount > 0) {
                            item(key = "hidden-history-banner") {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "已隐藏 $hiddenHistoryCount 条历史",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = {
                                                SidekickHaptics.tick(view)
                                                onRestoreHiddenHistory()
                                            },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                        ) {
                                            Text("恢复全部")
                                        }
                                    }
                                }
                                HairlineDivider()
                            }
                        }
                        when {
                            (loading || syncingHistory) && history.isEmpty() -> {
                                item {
                                    ListRowSkeleton(count = 4)
                                }
                            }
                            history.isEmpty() && query.isBlank() && error.isNullOrBlank() -> {
                                item {
                                    EmptyStateView(
                                        icon = Icons.Rounded.History,
                                        title = "暂无历史记录",
                                        subtitle = "该电脑上尚未发现结构化 AI 会话历史",
                                    )
                                }
                            }
                            history.isNotEmpty() -> {
                                itemsIndexed(
                                    groups,
                                    key = { _, group -> group.main.branchKey() },
                                    contentType = { _, _ -> "history_entry" },
                                ) { idx, group ->
                                    historyRow(group.main, group.related.size, null)
                                    if (idx < groups.lastIndex) {
                                        HairlineDivider(Modifier.padding(start = 16.dp))
                                    } else {
                                        HairlineDivider()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingStopSession?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingStopSession = null },
            title = { Text("停止并移除会话？") },
            text = { Text("将终止本地运行的「${target.title ?: target.sid}」进程并从列表中移除（历史记录仍会保留）。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        SidekickHaptics.heavy(view)
                        pendingStopSession = null
                        onDeleteSession(target)
                    },
                ) {
                    Text("停止并移除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingStopSession = null }) { Text("取消") }
            },
        )
    }

    sheetSession?.let { s ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetSession = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = s.convId?.let { aiTitlesByKey[it] } ?: aiTitlesByKey[s.sid] ?: (s.title ?: s.sid),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = s.cwd,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                SheetActionRow(
                    icon = Icons.Rounded.PushPin,
                    label = if (s.pinKey() in pinned) "取消置顶" else "置顶会话",
                    onClick = {
                        val wasPinned = s.pinKey() in pinned
                        togglePin(s.pinKey())
                        sheetSession = null
                        showNotice(if (wasPinned) "已取消置顶" else "已置顶会话")
                    },
                )
                SheetActionRow(
                    icon = TerminalIcon,
                    label = "进入会话",
                    onClick = {
                        sheetSession = null
                        onClickSession(s)
                    },
                )
                if (onOpenSessionSummary != null) {
                    SheetActionRow(
                        icon = Icons.Rounded.Description,
                        label = "查看对话概要",
                        onClick = {
                            sheetSession = null
                            onOpenSessionSummary(s)
                        },
                    )
                }
                SheetActionRow(
                    icon = Icons.Rounded.ContentCopy,
                    label = "复制会话 ID",
                    onClick = {
                        clipboard.setText(AnnotatedString(s.sid))
                        sheetSession = null
                        showNotice("已复制会话 ID")
                    },
                )
                if (s.live && (tools.isNotEmpty() || sessions.any { it.live && it.sid != s.sid })) {
                    SheetActionRow(
                        icon = Icons.Rounded.SwapHoriz,
                        label = "移交给其他 Agent",
                        onClick = {
                            sheetSession = null
                            handoverSource = s
                        },
                    )
                }
                SheetActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = if (s.live) "停止并移除会话" else "从列表移除",
                    destructive = true,
                    onClick = {
                        sheetSession = null
                        if (s.live) {
                            pendingStopSession = s
                        } else {
                            onDeleteSession(s)
                        }
                    },
                )
            }
        }
    }

    handoverSource?.let { s ->
        // Target chips must show the same title the session list shows: the bridge leaves
        // `Session.title` empty for mux / lease sessions, and only `aiTitlesByKey` has their
        // locally generated smart title.
        val resolvedTitle: (SessionEntity) -> String = { o ->
            o.convId?.let { aiTitlesByKey[it] } ?: aiTitlesByKey[o.sid] ?: (o.title ?: o.sid)
        }
        HandoverBottomSheet(
            sourceTool = s.tool,
            sourceSessionId = s.sid,
            sourceTitle = resolvedTitle(s),
            sourceSummary = "",
            sourceCwd = s.cwd,
            availableTools = tools,
            otherSessions = sessions.filter { it.live && it.sid != s.sid }
                .map { it.copy(title = resolvedTitle(it)) },
            busy = handoverBusy,
            onDismiss = { handoverSource = null },
            onSubmit = { targetTool, targetSid, note, includeCtx ->
                handoverSource = null
                onHandoverSession(s.sid, targetTool, targetSid, note, includeCtx)
            },
        )
    }

    relatedGroup?.let { group ->
        RelatedHistorySheet(
            group = group,
            title = title(group.main),
            onDismiss = { relatedKey = null; revealedKey = null },
        ) { entry -> historyRow(entry, 0, group.main.convId) }
    }

    sheetHistory?.let { h ->
        if (history.none { it.convId == h.convId && it.tool == h.tool }) {
            LaunchedEffect(h) { sheetHistory = null }
            return@let
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetHistory = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = aiTitlesByKey[h.convId] ?: (h.title ?: h.convId),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = h.cwd,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                SheetActionRow(
                    icon = Icons.Rounded.PushPin,
                    label = if (h.pinKey() in pinned) "取消置顶" else "置顶会话",
                    onClick = {
                        val wasPinned = h.pinKey() in pinned
                        togglePin(h.pinKey())
                        sheetHistory = null
                        showNotice(if (wasPinned) "已取消置顶" else "已置顶会话")
                    },
                )
                SheetActionRow(
                    icon = Icons.Rounded.Archive,
                    label = if (showArchived) "移出归档" else "归档历史",
                    onClick = {
                        val unarchive = showArchived
                        archived = if (unarchive) archived - h.pinKey() else archived + h.pinKey()
                        prefs.edit().putStringSet("archived", archived).apply()
                        sheetHistory = null
                        showNotice(if (unarchive) "已移出归档" else "已归档历史")
                    },
                )
                SheetActionRow(
                    icon = Icons.Rounded.History,
                    label = if (h.resumable && h.relation != "subagent") "继续对话" else "查看历史",
                    onClick = {
                        sheetHistory = null
                        openEntry(h)
                    },
                )
                if (onOpenHistorySummary != null) {
                    SheetActionRow(
                        icon = Icons.Rounded.Description,
                        label = "查看对话概要",
                        onClick = {
                            sheetHistory = null
                            onOpenHistorySummary(h)
                        },
                    )
                }
                SheetActionRow(
                    icon = Icons.Rounded.ContentCopy,
                    label = "复制对话 ID",
                    onClick = {
                        clipboard.setText(AnnotatedString(h.convId))
                        sheetHistory = null
                        showNotice("已复制对话 ID")
                    },
                )
                SheetActionRow(
                    icon = Icons.Rounded.VisibilityOff,
                    label = "从列表移除",
                    subtitle = "保留电脑原文件",
                    destructive = true,
                    onClick = {
                        sheetHistory = null
                        onDeleteHistory(h)
                    },
                )
            }
        }
    }

    if (showStartSheet) {
        val owner = LocalLifecycleOwner.current
        var checking by remember { mutableStateOf(true) }
        var refreshKey by remember { mutableStateOf(0) }
        val candidates = remember(tools) { tools.filter { it.installed && it.name.lowercase() in quotaTools } }
        val latestQuotas by rememberUpdatedState(toolQuotas)
        val providers = remember(candidates) {
            candidates.map { it.name.trim().lowercase().let { name -> if (name == "agy") "antigravity" else name } }.distinct()
        }
        LaunchedEffect(owner, providers, refreshKey) {
            if (providers.isEmpty()) {
                checking = false
                return@LaunchedEffect
            }
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var manual = refreshKey != 0
                fun needsRefresh() = providers.any { needsQuotaRefresh(latestQuotas[it], System.currentTimeMillis()) }
                while (true) {
                    if (manual || needsRefresh()) {
                        manual = false
                        checking = true
                        refreshPickerQuotas()
                        for (wait in listOf(3_000L, 10_000L)) {
                            if (!needsRefresh()) break
                            kotlinx.coroutines.delay(wait)
                            if (needsRefresh()) refreshPickerQuotas()
                        }
                    }
                    checking = false
                    kotlinx.coroutines.delay(60_000L)
                }
            }
        }
        StartSessionSheet(
            tools = tools,
            workspaces = workspaces,
            toolQuotas = toolQuotas,
            checking = checking,
            onRefresh = if (candidates.isEmpty()) null else ({ refreshKey++ }),
            pickedWorkspaceSeq = pickedWorkspaceSeq,
            pickedWorkspaceCwd = pickedWorkspaceCwd,
            onOpenWorkspacePicker = onOpenWorkspacePicker,
            onDismiss = {
                onCloseWorkspacePicker()
                pickedWorkspaceCwd = null
                showStartSheet = false
            },
            onStart = { tool, cwd ->
                onCloseWorkspacePicker()
                pickedWorkspaceCwd = null
                showStartSheet = false
                onStartNew(tool, cwd)
            },
        )
        WorkspaceDirectoryPickerDialog(
            state = workspacePicker,
            existingWorkspaces = workspaces,
            onDismiss = onCloseWorkspacePicker,
            onBrowseDir = onBrowseWorkspaceDir,
            onToggleHidden = onToggleWorkspaceHidden,
            onCreateFolder = { folderName, registerAsWorkspace ->
                onCreateWorkspaceFolder(folderName, registerAsWorkspace) { chosen ->
                    pickedWorkspaceCwd = chosen
                    pickedWorkspaceSeq++
                }
            },
            onSelectCurrentDir = {
                onSelectCurrentWorkspace { chosen ->
                    pickedWorkspaceCwd = chosen
                    pickedWorkspaceSeq++
                }
            },
        )
    }
}

@Composable
private fun SessionItemRow(
    session: SessionEntity,
    activity: SessionLiveActivity,
    displayTitle: String = session.title ?: session.sid,
    onOpenSummary: (() -> Unit)? = null,
) {
    val extras = SidekickThemeExtras.colors
    val needsAttention = session.live && (
        activity.state == SessionActivityState.APPROVAL ||
            activity.state == SessionActivityState.INPUT
        )
    val hasError = session.live && activity.state == SessionActivityState.ERROR
    val accentColor = when {
        needsAttention -> extras.warning
        hasError -> MaterialTheme.colorScheme.error
        else -> null
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        if (accentColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .fillMaxHeight()
                    .padding(vertical = 10.dp)
                    .background(accentColor, RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 68.dp)
                .padding(start = 16.dp, end = if (onOpenSummary != null) 6.dp else 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolIcon(tool = session.tool, size = 22.dp)
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val showStatusSubtitle = session.live &&
                    activity.state != SessionActivityState.IDLE &&
                    activity.statusText.isNotBlank()
                if (showStatusSubtitle) {
                    val subtitleColor = when (activity.state) {
                        SessionActivityState.APPROVAL, SessionActivityState.INPUT -> extras.onWarningContainer
                        SessionActivityState.WORKING -> MaterialTheme.colorScheme.secondary
                        SessionActivityState.ERROR -> MaterialTheme.colorScheme.error
                        SessionActivityState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = activity.statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        text = session.cwd,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (session.live) {
                SessionActivityBadge(activity = activity)
            }
            if (onOpenSummary != null) {
                Spacer(Modifier.width(2.dp))
                IconButton(
                    onClick = onOpenSummary,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = "查看对话概要",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RelatedHistorySheet(
    group: HistoryGroup,
    title: String,
    onDismiss: () -> Unit,
    row: @Composable (HistoryEntity) -> Unit,
) {
    val sections = remember(group.related) {
        listOf("fork" to "Fork", "subagent" to "子任务 · 只读").mapNotNull { (kind, label) ->
            val entries = group.related.filter { it.relation == kind }
            if (entries.isEmpty()) null else label to entries
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("关联会话", style = MaterialTheme.typography.titleLarge)
                Text(title, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "关闭关联会话") }
        }
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 16.dp)) {
            for ((label, entries) in sections) {
                item {
                    Text("$label · ${entries.size}", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                itemsIndexed(entries, key = { _, h -> h.branchKey() }) { i, h ->
                    if (i > 0) HairlineDivider(Modifier.padding(start = 16.dp))
                    row(h)
                }
            }
        }
    }
}

@Composable
private fun HistoryRowContent(
    entry: HistoryEntity,
    displayTitle: String,
    sourceName: String?,
    showRelation: Boolean,
    activity: SessionLiveActivity?,
    today: LocalDate,
    count: Int,
    onOpenRelated: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val preview = remember(entry.preview) { historyPreview(entry.preview.orEmpty()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                ToolIcon(tool = entry.tool, size = 20.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(displayTitle, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(ToolVisuals.label(entry.tool), color = muted, style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (showRelation && entry.relation.isNotBlank()) {
                        val fork = entry.relation == "fork"
                        Icon(if (fork) Icons.Rounded.CallSplit else Icons.Rounded.AccountTree,
                            if (fork) "Fork" else "子任务", Modifier.size(14.dp), tint = muted)
                    }
                    if (activity != null && activity.state != SessionActivityState.IDLE) {
                        SessionActivityBadge(activity, compact = true)
                    }
                }
            }
            // A single trailing column keeps the time fixed even when other rows have children.
            Column(
                Modifier.then(if (count > 0) Modifier.clickable(onClick = onOpenRelated) else Modifier)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text(historyTime(entry.updatedMs, today), style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum", lineHeight = MaterialTheme.typography.titleMedium.lineHeight),
                    color = muted, maxLines = 1)
                if (count > 0) {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val tint = MaterialTheme.colorScheme.secondary
                        Icon(Icons.Rounded.Layers, "查看 $count 条关联会话", Modifier.size(16.dp), tint = tint)
                        Text(count.toString(), color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }
        if (sourceName != null) {
            Text((if (entry.relation == "fork") "派生自 " else "上级 ") + sourceName,
                modifier = Modifier.padding(start = 36.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall, color = muted)
        }
        if (preview.isNotEmpty()) {
            Text(preview, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = muted, modifier = Modifier.padding(start = 36.dp, top = 4.dp))
        }
    }
}

internal val quotaTools = setOf("codex", "agy", "antigravity", "claude", "opencode", "devin", "omp", "grok")

internal fun pickerQuotaText(installed: Boolean, quota: QuotaInfoUi?): String? {
    if (!installed) return "未安装"
    if (quota != null && quota.hasDetails) {
        val windows = quota.windows.sortedByDescending { it.usedPercent }.map {
            "${it.label.ifBlank { "额度" }} 剩 ${it.remainingPercent}%"
        }
        return (windows + quota.summary.trim()).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartSessionSheet(
    tools: List<ToolInfo>,
    workspaces: List<Workspace>,
    toolQuotas: Map<String, QuotaInfoUi> = emptyMap(),
    checking: Boolean,
    onRefresh: (() -> Unit)?,
    pickedWorkspaceSeq: Int = 0,
    pickedWorkspaceCwd: String? = null,
    onOpenWorkspacePicker: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onStart: (String, String) -> Unit,
) {
    var selectedTool by remember(tools) { mutableStateOf(tools.firstOrNull { it.installed }?.name.orEmpty()) }
    var selectedCwd by remember { mutableStateOf(workspaces.firstOrNull()?.cwd ?: "") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val view = LocalView.current

    LaunchedEffect(pickedWorkspaceSeq, pickedWorkspaceCwd) {
        val picked = pickedWorkspaceCwd
        if (!picked.isNullOrBlank()) {
            selectedCwd = picked
        }
    }
    LaunchedEffect(workspaces) {
        if (selectedCwd.isBlank() || workspaces.none { it.cwd == selectedCwd }) {
            val fallback = pickedWorkspaceCwd?.takeIf { it.isNotBlank() } ?: workspaces.firstOrNull()?.cwd.orEmpty()
            if (fallback.isNotBlank()) {
                selectedCwd = fallback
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
                .navigationBarsPadding(),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
            ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("新建会话", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    if (onRefresh != null) IconButton(onClick = onRefresh, enabled = !checking) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新 Agent 额度")
                    }
                }
                Spacer(Modifier.height(14.dp))
                SectionHeader("选择 Agent", modifier = Modifier.padding(bottom = 6.dp))
                HairlineDivider()
            }
            itemsIndexed(tools, key = { _, t -> t.name }) { idx, t ->
                val selected = selectedTool == t.name
                Surface(
                    enabled = t.installed,
                    onClick = {
                        SidekickHaptics.tick(view)
                        selectedTool = t.name
                    },
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToolIcon(tool = t.name, size = 22.dp)
                        Spacer(Modifier.width(12.dp))
                        val normTool = t.name.trim().lowercase().let { if (it == "agy") "antigravity" else it }
                        val snapshot = toolQuotas[normTool]?.takeIf { t.installed }
                        val quota = visibleQuota(snapshot)
                        val detail = remember(t.installed, quota) { pickerQuotaText(t.installed, quota) }
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(ToolVisuals.label(t.name), style = MaterialTheme.typography.titleSmall)
                                if (quota != null && quota.plan.isNotBlank()) {
                                    Text(
                                        quota.planLabel, Modifier.padding(start = 6.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (detail == null) {
                                QuotaPlaceholder(loading = checking && normTool in quotaTools)
                            } else if (detail.isNotBlank()) {
                                val used = quota?.bindingWindow?.usedPercent ?: 0
                                Text(detail, style = MaterialTheme.typography.labelSmall,
                                    color = if (used >= 60) usageSeverityColor(used) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = if (selected) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "已选中",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                if (idx < tools.lastIndex) {
                    HairlineDivider(Modifier.padding(start = 34.dp))
                } else {
                    HairlineDivider()
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SectionHeader("选择工作区")
                    if (onOpenWorkspacePicker != null) {
                        TextButton(
                            onClick = onOpenWorkspacePicker,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("浏览目录")
                        }
                    }
                }
                HairlineDivider()
            }
            itemsIndexed(workspaces, key = { _, ws -> ws.cwd }) { idx, ws ->
                val selected = selectedCwd == ws.cwd
                val folderName = ws.cwd.trimEnd('/').substringAfterLast('/').ifBlank { ws.cwd }
                Surface(
                    onClick = {
                        SidekickHaptics.tick(view)
                        selectedCwd = ws.cwd
                    },
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(folderName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                ws.cwd,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "已选中",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                if (idx < workspaces.lastIndex) {
                    HairlineDivider(Modifier.padding(start = 34.dp))
                } else {
                    HairlineDivider()
                }
            }
            if (onOpenWorkspacePicker != null) {
                item {
                    Surface(
                        onClick = onOpenWorkspacePicker,
                        color = if (workspaces.isEmpty()) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = if (workspaces.isEmpty()) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (workspaces.isEmpty()) 8.dp else 4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (workspaces.isEmpty()) "选择或新建工作区" else "浏览目录或新建工作区",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "在电脑目录中选择文件夹或新建项目目录",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            }
            HairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        SidekickHaptics.confirm(view)
                        onStart("shell", selectedCwd)
                    },
                    enabled = selectedCwd.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("start_shell_terminal_button"),
                ) {
                    Icon(TerminalIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("终端", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = {
                        SidekickHaptics.confirm(view)
                        onStart(selectedTool, selectedCwd)
                    },
                    enabled = selectedTool.isNotBlank() && selectedCwd.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("启动会话", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private val historyClock = DateTimeFormatter.ofPattern("HH:mm")
private val historyDate = DateTimeFormatter.ofPattern("MM-dd")

internal fun historyTime(ms: Long, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
    if (ms <= 0L) return ""
    val time = Instant.ofEpochMilli(ms).atZone(zone)
    return when (time.toLocalDate()) {
        today -> time.format(historyClock)
        today.minusDays(1) -> "昨天"
        else -> time.format(historyDate)
    }
}

// Stored previews can end halfway through a Markdown URL. Only clean the display copy.
private val previewLink = Regex("""!?\[([^\]\n]*)\]\((?:[^()\n]++|\([^()\n]*+\))*+\)?""")
private val previewAddress = Regex("""(?:https?://|file:/|content://|(?<!\S)(?:~?/|[A-Za-z]:\\))[^\s，。；！？、]+""", RegexOption.IGNORE_CASE)
private val previewSpace = Regex("""\s+""")

internal fun historyPreview(raw: String): String = raw
    .replace(previewLink) { it.groupValues[1] }
    .replace(previewAddress, "")
    .replace(previewSpace, " ")
    .trim()
