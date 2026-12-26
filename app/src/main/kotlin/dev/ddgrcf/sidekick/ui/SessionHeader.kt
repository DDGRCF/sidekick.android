package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.SessionViewMode

internal object BelowOverflowButton : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width
            else anchorBounds.left
        return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)), anchorBounds.bottom)
    }
}

@Composable
private fun SessionOverflowMenu(
    anchorBottom: Int,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val available = LocalWindowInfo.current.containerSize.height - anchorBottom -
        WindowInsets.safeDrawing.getBottom(density)
    val maxHeight = with(density) { (available.toDp() - 8.dp).coerceAtLeast(1.dp) }
    Popup(
        popupPositionProvider = BelowOverflowButton,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            shadowElevation = 6.dp,
        ) {
            Column(
                Modifier.widthIn(max = 280.dp).width(IntrinsicSize.Max).heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                content = content,
            )
        }
    }
}

internal val SessionHeaderHeight = 56.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SessionAdaptiveHeader(
    tool: String,
    sessionId: String,
    structuredHistory: Boolean,
    expanded: Boolean,
    showOverflow: Boolean,
    canHandover: Boolean = false,
    avatarPhase: String = "idle",
    onToggleExpanded: () -> Unit,
    onBack: () -> Unit,
    workspaceContext: dev.ddgrcf.sidekick.vm.WorkspaceContextUi? = null,
    workspaceContextLoading: Boolean = false,
    turnStartedMs: Long? = null,
    taskPill: TaskOverview? = null,
    onOpenTasks: (() -> Unit)? = null,
    onOpenWorkspaceSheet: (() -> Unit)? = null,
    onOpenOverflow: () -> Unit,
    onDismissOverflow: () -> Unit,
    attachmentCount: Int = 0,
    onOpenAttachments: (() -> Unit)? = null,
    onSearchConversation: (() -> Unit)? = null,
    onOpenModelPicker: (() -> Unit)? = null,
    modelPickerLabel: String = tr(R.string.docklet_change_model_model),
    onOpenHandover: () -> Unit = {},
    onFork: (() -> Unit)? = null,
    onRestartAgent: (() -> Unit)? = null,
    onTakeOverAsRpc: (() -> Unit)? = null,
    onCopySessionId: () -> Unit,
    onOpenBtw: (() -> Unit)? = null,
    sessionTitle: String = "",
    viewMode: SessionViewMode = SessionViewMode.CHAT,
    isRpcSession: Boolean = false,
    switchingMode: String? = null,
    onToggleViewMode: (() -> Unit)? = null,
    darkTerminalStyle: Boolean = false,
) {
    val view = LocalView.current
    val headerBg = if (darkTerminalStyle) TerminalChromeBg else MaterialTheme.colorScheme.background
    val headerFg = if (darkTerminalStyle) TerminalKeyFg else MaterialTheme.colorScheme.onBackground
    Surface(
        color = headerBg,
        contentColor = headerFg,
        modifier = Modifier
            .fillMaxWidth()
            .background(headerBg)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = SessionHeaderHeight)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    SidekickHaptics.tick(view)
                    onBack()
                }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = tr(R.string.docklet_back),
                        tint = headerFg,
                    )
                }

                val identities = LocalAgentIdentities.current
                val sessionKey = LocalSessionAvatarKey.current
                val customAvatar = if (viewMode == SessionViewMode.CHAT && tool.isNotBlank() && identities != null && sessionKey.isNotBlank()) {
                    identities.getOrNull(sessionKey, tool)
                } else null
                var editingAvatar by remember(identities, LocalAgentAvatarController.current, tool) { mutableStateOf(false) }

                // 玩偶独立于标题 Row 的圆角 clip 之外，确保粒子特效可以突破边界自由飞出顶栏！
                if (viewMode == SessionViewMode.CHAT && tool.isNotBlank()) {
                    if (identities != null && sessionKey.isNotBlank()) {
                        val avatarController = LocalAgentAvatarController.current
                        if (customAvatar != null) {
                            Box(
                                modifier = Modifier
                                    .offset(x = (-6).dp)
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .zIndex(20f)
                                    .testTag("session_agent_icon")
                                    .pointerInput(avatarController) {
                                        awaitEachGesture {
                                            val point = awaitFirstDown(requireUnconsumed = false).position
                                            avatarController?.followTouch(point.x / size.width, point.y / size.height)
                                        }
                                    }
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClickLabel = tr(R.string.agent_avatar_poke),
                                        onLongClickLabel = tr(R.string.agent_avatar_edit),
                                        onClick = {
                                            val dizzy = avatarController?.tap() == true
                                            if (dizzy) SidekickHaptics.tick(view) else SidekickHaptics.click(view)
                                        },
                                        onDoubleClick = {
                                            avatarController?.doubleTap()
                                            SidekickHaptics.click(view)
                                        },
                                        onLongClick = {
                                            SidekickHaptics.tick(view)
                                            editingAvatar = true
                                        },
                                    )
                                    .semantics {
                                        contentDescription = customAvatar.name + " · " + tr(R.string.agent_avatar_gesture_hint)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                AgentAvatar(
                                    identity = customAvatar,
                                    badgeTool = tool,
                                    size = 44.dp,
                                    phase = avatarPhase,
                                    controller = avatarController,
                                )
                            }
                        } else {
                            ToolIcon(
                                tool = tool,
                                size = 23.dp,
                                contentDescription = ToolVisuals.label(tool).takeIf { sessionTitle.isNotBlank() },
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .testTag("session_agent_icon")
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .clickable(onClickLabel = tr(R.string.agent_avatar_edit)) {
                                        SidekickHaptics.tick(view)
                                        editingAvatar = true
                                    },
                            )
                        }
                        if (editingAvatar) {
                            AgentAvatarEditor(
                                original = customAvatar ?: defaultAgentIdentity(tool),
                                hasCustom = customAvatar != null,
                                dismiss = { editingAvatar = false },
                                save = { updated, visit ->
                                    identities.save(sessionKey, updated, visit = visit)
                                    editingAvatar = false
                                },
                                clear = {
                                    avatarController?.director?.mind?.reset()
                                    avatarController?.work?.prompt("")
                                    identities.clear(sessionKey)
                                    editingAvatar = false
                                },
                            )
                        }
                    } else {
                        ToolIcon(
                            tool = tool,
                            size = 23.dp,
                            contentDescription = ToolVisuals.label(tool).takeIf { sessionTitle.isNotBlank() },
                            modifier = Modifier.padding(horizontal = 4.dp).testTag("session_agent_icon"),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            onClickLabel = if (expanded) tr(R.string.docklet_collapse_session_information) else tr(R.string.docklet_expand_session_information),
                            onClick = {
                                SidekickHaptics.tick(view)
                                onToggleExpanded()
                            },
                        )
                        .semantics(mergeDescendants = true) {
                            stateDescription = if (expanded) tr(R.string.docklet_session_information_expanded) else tr(R.string.docklet_session_information_collapsed)
                        }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = sessionTitle.ifBlank { ToolVisuals.label(tool) },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = headerFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val pillAction = if (taskPill != null) onOpenTasks else onOpenWorkspaceSheet
                if (pillAction != null && !darkTerminalStyle) {
                    HeaderWorkspacePill(
                        tasks = taskPill,
                        workspaceContext = workspaceContext,
                        turnStartedMs = turnStartedMs,
                        loading = workspaceContextLoading,
                        onClick = {
                            SidekickHaptics.click(view)
                            pillAction()
                        },
                    )
                }

                var anchorBottom by remember { mutableStateOf(0) }
                Box(Modifier.onGloballyPositioned { anchorBottom = it.boundsInWindow().bottom.toInt() }) {
                    IconButton(onClick = {
                        SidekickHaptics.tick(view)
                        onOpenOverflow()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = tr(R.string.docklet_more_actions),
                            tint = headerFg,
                        )
                    }
                    if (showOverflow && anchorBottom > 0) SessionOverflowMenu(
                        anchorBottom = anchorBottom,
                        onDismissRequest = onDismissOverflow,
                    ) {
                        val menuColors = MenuDefaults.itemColors(leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant)
                        val inTerminal = viewMode == SessionViewMode.TERMINAL
                        if (!inTerminal && onOpenTasks != null) {
                            DropdownMenuItem(
                                colors = menuColors,
                                text = { Text(tr(R.string.docklet_background_task)) },
                                leadingIcon = { Icon(WorkspaceIcons.Tasks, null) },
                                onClick = { onDismissOverflow(); onOpenTasks() },
                            )
                        }
                        if (!inTerminal && taskPill != null && onOpenWorkspaceSheet != null) {
                            DropdownMenuItem(
                                colors = menuColors,
                                text = { Text(tr(R.string.docklet_workspace_files)) },
                                leadingIcon = { Icon(OpenFolderIcon, null) },
                                onClick = { onDismissOverflow(); onOpenWorkspaceSheet() },
                            )
                        }
                        if (inTerminal) {
                            val switchToRpc = onTakeOverAsRpc ?: onToggleViewMode
                            if (switchToRpc != null) {
                                DropdownMenuItem(
                                    colors = menuColors,
                                    text = { Text(tr(R.string.docklet_switch_to_streaming)) },
                                    leadingIcon = { Icon(Icons.Rounded.Sync, contentDescription = null) },
                                    modifier = Modifier.testTag("session_take_over_rpc"),
                                    onClick = {
                                        SidekickHaptics.click(view)
                                        onDismissOverflow()
                                        switchToRpc()
                                    },
                                )
                            }
                        } else if (onToggleViewMode != null) {
                            DropdownMenuItem(
                                colors = menuColors,
                                text = { Text(tr(R.string.docklet_switch_terminal)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = TerminalIcon,
                                        contentDescription = null,
                                    )
                                },
                                modifier = Modifier.testTag("session_view_mode_toggle"),
                                onClick = {
                                    SidekickHaptics.click(view)
                                    onDismissOverflow()
                                    onToggleViewMode()
                                },
                            )
                        }
                        if (onFork != null) {
                            DropdownMenuItem(
                                colors = menuColors,
                                text = { Text(tr(R.string.docklet_create_branch)) },
                                leadingIcon = { Icon(Icons.Rounded.CallSplit, null) },
                                enabled = switchingMode == null,
                                onClick = { onDismissOverflow(); onFork() },
                            )
                        }
                        if (onRestartAgent != null) {
                            DropdownMenuItem(
                                colors = menuColors,
                                text = { Text(tr(R.string.docklet_restart_session)) },
                                leadingIcon = { Icon(ActionIcons.Refresh, contentDescription = null) },
                                enabled = switchingMode == null,
                                onClick = {
                                    onDismissOverflow()
                                    onRestartAgent()
                                },
                            )
                        }
                        if (canHandover) {
                            DropdownMenuItem(
                                colors = menuColors,
                                text = { Text(tr(R.string.docklet_hand_off_session)) },
                                leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onDismissOverflow()
                                    onOpenHandover()
                                },
                            )
                        }
                        if ((onTakeOverAsRpc != null || canHandover) &&
                            (onOpenModelPicker != null || sessionId.isNotBlank() ||
                                (structuredHistory && (onSearchConversation != null || onOpenBtw != null || onOpenAttachments != null)))
                        ) {
                            HairlineDivider()
                        }
                        if (onOpenModelPicker != null) {
                            DropdownMenuItem(
                                colors = menuColors,
                                text = { Text(modelPickerLabel) },
                                leadingIcon = { Icon(ActionIcons.ModelSettings, contentDescription = null) },
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onDismissOverflow()
                                    onOpenModelPicker()
                                },
                            )
                        }
                        if (viewMode == SessionViewMode.CHAT && tool.isNotBlank() && identities != null && sessionKey.isNotBlank()) {
                            DropdownMenuItem(
                                colors = menuColors,
                                text = { Text(tr(R.string.agent_avatar_edit)) },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onDismissOverflow()
                                    editingAvatar = true
                                },
                            )
                        }
                        if (structuredHistory) {
                            if (onSearchConversation != null) {
                                DropdownMenuItem(
                                    colors = menuColors,
                                    text = { Text(tr(R.string.docklet_search_conversation)) },
                                    leadingIcon = { Icon(ActionIcons.Search, contentDescription = null) },
                                    onClick = {
                                        SidekickHaptics.tick(view)
                                        onDismissOverflow()
                                        onSearchConversation()
                                    },
                                )
                            }
                            if (onOpenBtw != null) {
                                DropdownMenuItem(
                                    colors = menuColors,
                                    text = { Text(tr(R.string.docklet_aside_follow_up)) },
                                    leadingIcon = { Icon(ActionIcons.Aside, contentDescription = null) },
                                    onClick = {
                                        SidekickHaptics.tick(view)
                                        onDismissOverflow()
                                        onOpenBtw()
                                    },
                                )
                            }
                            if (onOpenAttachments != null) {
                                DropdownMenuItem(
                                    colors = menuColors,
                                    text = {
                                        Text(
                                            if (attachmentCount > 0) tr(R.string.docklet_attachments_2, attachmentCount) else tr(R.string.docklet_attachment),
                                        )
                                    },
                                    leadingIcon = { Icon(AttachmentIcons.Attach, contentDescription = null) },
                                    onClick = {
                                        SidekickHaptics.tick(view)
                                        onDismissOverflow()
                                        onOpenAttachments()
                                    },
                                )
                            }
                        }
                        if (sessionId.isNotBlank()) {
                            DropdownMenuItem(
                                colors = menuColors,
                                text = { Text(tr(R.string.docklet_copy_id)) },
                                leadingIcon = { Icon(ActionIcons.Copy, contentDescription = null) },
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onDismissOverflow()
                                    onCopySessionId()
                                },
                            )
                        }
                    }
                }
            }

            if (switchingMode != null) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .testTag("session_mode_switching_bar"),
                )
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
internal fun SessionTitleDetailsOverlay(
    visible: Boolean,
    sessionId: String,
    connectionState: ConnectionState,
    isDemo: Boolean,
    sessionConfig: SessionConfigUi? = null,
    onOpenUsage: (() -> Unit)? = null,
    onOpenPreview: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                        .testTag("session_details_meta_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .then(if (onOpenUsage != null && sessionConfig != null)
                                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                                    .clickable(onClickLabel = tr(R.string.docklet_view_usage_and_quota), onClick = onOpenUsage)
                            else Modifier)
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ConnectionStatusPill(
                            state = connectionState,
                            compact = connectionState == ConnectionState.CONNECTED,
                        )
                        val ctxUsage = sessionConfig?.contextUsage
                        if (ctxUsage != null) {
                            val ctxColor = usageSeverityColor(ctxUsage.percent)
                            Text(
                                text = when {
                                    ctxUsage.percent in 0..100 -> "Ctx ${ctxUsage.percent}%"
                                    ctxUsage.usedTokens > 0 -> "Ctx ${ctxUsage.usedTokens} tokens"
                                    ctxUsage.maxTokens > 0 -> "Ctx — / ${formatCompactTokens(ctxUsage.maxTokens)}"
                                    else -> "Ctx —"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = if (ctxUsage.percent >= 60) ctxColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        val quota = sessionConfig?.quota
                        val windows = quota?.windowsForModel(sessionConfig.model).orEmpty()
                        val primaryQuota = windows.maxByOrNull { it.usedPercent }
                        val periods = windows.filter { it.windowMinutes == 300L || it.windowMinutes == 10080L }
                        val showPeriods = periods.size == 2 && periods[0].windowMinutes != periods[1].windowMinutes &&
                            primaryQuota in periods
                        val plan = quota?.planLabel.orEmpty()
                        if (primaryQuota == null && quota?.hasDetails == true) {
                            Text(
                                text = plan.ifBlank { quota.summary },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (showPeriods) {
                            val sorted = periods.sortedBy { it.windowMinutes }
                            val tints = sorted.map {
                                if (it.usedPercent >= 60) usageSeverityColor(it.usedPercent) else MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Text(
                                text = buildAnnotatedString {
                                    sorted.forEachIndexed { i, window ->
                                        if (i > 0) append(" · ")
                                        val duration = if (window.windowMinutes == 300L) "5h" else "7d"
                                        withStyle(SpanStyle(color = tints[i])) { append(tr(R.string.docklet_remaining_2, duration, window.remainingPercent)) }
                                    }
                                },
                                modifier = Modifier.weight(1f, fill = false),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        } else if (primaryQuota != null) {
                            val qColor = usageSeverityColor(primaryQuota.usedPercent)
                            Text(
                                text = listOf(tr(R.string.docklet_remaining_3, primaryQuota.remainingPercent), primaryQuota.label, plan).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = if (primaryQuota.usedPercent >= 60) qColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        val shortSid = remember(sessionId) { compactSessionIdBadge(sessionId) }
                        if (!showPeriods && shortSid.isNotEmpty()) {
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
                    if (onOpenPreview != null) {
                        IconButton(
                            onClick = {
                                SidekickHaptics.tick(view)
                                onOpenPreview()
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DesktopWindows,
                                contentDescription = tr(R.string.docklet_screen_preview),
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                HairlineDivider()
            }
        }
    }
}

@Composable
internal fun ScrollToBottomButton(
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
                onClickLabel = tr(R.string.docklet_back_to_bottom),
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
                    contentDescription = tr(R.string.docklet_back_to_bottom),
                    modifier = Modifier
                        .size(20.dp)
                        .offset(y = arrowOffsetY),
                )
            }
        }
    }
}

/** One row of the chat list: a committed turn or a prompt that is still only local. */
