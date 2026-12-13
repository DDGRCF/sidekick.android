package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.withFrameNanos
import dev.ddgrcf.sidekick.core.llm.TranscriptCompactor
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import dev.ddgrcf.sidekick.core.llm.LocalModelCatalog
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.BriefingStreamState
import dev.ddgrcf.sidekick.data.SummaryStreamState
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatAiTime(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(tsMs))
}

data class BriefingFollowUpTurn(
    val id: String,
    val question: String,
    val answerMarkdown: String = "",
    val toolLogs: List<String> = emptyList(),
    val running: Boolean = false,
    val error: String? = null,
    val staleBriefing: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConversationSummarySheet(
    visible: Boolean,
    tool: String,
    fallbackTitle: String,
    cwd: String,
    state: SummaryStreamState,
    showOpenSessionButton: Boolean = true,
    onDismiss: () -> Unit,
    onIncrementalUpdate: (() -> Unit)? = null,
    onRefreshSummary: () -> Unit,
    onOpenSession: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    if (!visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val displayTitle = state.smartTitle.ifBlank { fallbackTitle }.ifBlank { ToolVisuals.label(tool) }
    val repoName = cwd.trim().trimEnd('/', '\\').substringAfterLast('/').ifBlank { cwd }
    val incHandler = onIncrementalUpdate ?: onRefreshSummary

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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ToolIcon(tool = tool, size = 20.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        if (repoName.isNotBlank()) add(repoName)
                        if (state.modelId.isNotBlank()) add(LocalModelCatalog.byId(state.modelId).displayName)
                        if (state.backendUsed.isNotBlank()) add(state.backendUsed.uppercase())
                        if (state.speedCharsPerSec > 0f) add("${state.speedCharsPerSec.toInt()} 字/s")
                    }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onRefreshSummary,
                    enabled = !state.streaming && !state.loadingModel,
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "重新生成概要")
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭")
                }
            }

            if (state.loadingModel || state.fetchingMessages || state.streaming) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            } else {
                HairlineDivider()
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 480.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.loadingModel || state.fetchingMessages || state.updatingIncremental || (state.streaming && state.markdown.isBlank())) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Text(
                                text = when {
                                    state.fetchingMessages -> "正在同步会话最近消息…"
                                    state.loadingModel -> "正在加载端侧模型 ${LocalModelCatalog.byId(state.modelId).displayName}…"
                                    state.updatingIncremental -> "正在基于历史概要合并新消息…"
                                    else -> "模型已就绪，正在读取上下文生成概要首字…"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (state.cachedUsed && !state.streaming) {
                    val timeLabel = formatAiTime(state.updatedMs)
                    val timeSuffix = if (timeLabel.isNotBlank()) "（$timeLabel）" else ""
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (state.hasPendingNewMessages) {
                                        "已载入历史概要$timeSuffix · 另有 ${state.newMessageCount} 条新消息"
                                    } else {
                                        "已载入历史概要$timeSuffix · 已是最新"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                if (state.hasPendingNewMessages) {
                                    TextButton(onClick = incHandler) {
                                        Text("增量更新")
                                    }
                                }
                            }
                        }
                    }
                }

                if (!state.gpuFallbackReason.isNullOrBlank()) {
                    item {
                        Text(
                            text = "自动模式已回退 CPU：${state.gpuFallbackReason}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (state.missingModel) {
                    item {
                        MissingLocalModelGuideCard(onOpenSettings = {
                            onDismiss()
                            onOpenSettings()
                        })
                    }
                } else if (!state.error.isNullOrBlank()) {
                    item {
                        ErrorBanner(state.error)
                    }
                }

                if (state.markdown.isNotBlank()) {
                    item {
                        MarkdownContent(
                            md = state.markdown,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = { code -> clipboard.setText(AnnotatedString(code)) },
                            selectionEnabled = !state.streaming,
                        )
                    }
                }

                if (state.touchedFiles.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "涉及文件",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                state.touchedFiles.forEach { f ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = f,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (state.markdown.isNotBlank()) {
                            clipboard.setText(AnnotatedString("$displayTitle\n\n${state.markdown}"))
                        }
                    },
                    enabled = state.markdown.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("复制概要")
                }
                if (showOpenSessionButton) {
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenSession()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("进入会话")
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

private val legacySessionLinkRe = Regex("\\[((?:\\\\.|[^\\]\\n])+)\\]\\(sidekick://session/[^)\\s\\n]+\\)")

/** The title shown on the deterministic "快速直达会话" jump buttons. */
private fun sessionLabel(s: SessionEntity, aiTitlesByKey: Map<String, String>): String {
    val conv = s.convId?.takeIf { it.isNotBlank() && !it.startsWith("_pending_") }
    return conv?.let { aiTitlesByKey[it] }?.takeIf { it.isNotBlank() }
        ?: aiTitlesByKey[s.sid]?.takeIf { it.isNotBlank() }
        ?: s.title?.takeIf { it.isNotBlank() }
        ?: s.sid
}

/** Strips any legacy persisted `[title](sidekick://session/...)` links back to plain text. */
private fun stripLegacySessionLinks(md: String): String =
    if (!md.contains("sidekick://session/")) {
        md
    } else {
        legacySessionLinkRe.replace(md) { m ->
            m.groupValues[1]
                .replace("\\[", "[")
                .replace("\\]", "]")
                .replace("\\\\", "\\")
        }
    }

/**
 * Bottom sheet that follows the finger and settles when it is released.
 *
 * ModalBottomSheet's own drag handling bounced between the finger and the settled position when
 * the list was already at the top, so the pull is read from the nested-scroll channel, moved onto
 * this sheet's own offset, and settled on release: past the threshold the sheet slides out,
 * otherwise it goes back up.
 */
@Composable
private fun PullDownSheet(
    sheetHeight: Dp,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val heightPx = with(LocalDensity.current) { sheetHeight.toPx() }
    val density = LocalDensity.current
    val deadZonePx = with(density) { 12.dp.toPx() }
    val closeThresholdPx = heightPx * 0.25f
    val scope = rememberCoroutineScope()
    // What the finger pulled, and what the sheet shows for it: the sheet moves at 45% of the
    // pull after a small dead zone, so reaching the top of the list does not drag the sheet along.
    val pullPx = remember { mutableFloatStateOf(0f) }
    val shownPx = remember { mutableFloatStateOf(heightPx) }

    fun render(raw: Float) {
        pullPx.floatValue = raw
        shownPx.floatValue = ((raw - deadZonePx).coerceAtLeast(0f) * 0.45f).coerceAtMost(heightPx)
    }

    fun animateShownTo(target: Float, then: () -> Unit = {}) {
        scope.launch {
            animate(shownPx.floatValue, target, animationSpec = tween(220)) { value, _ ->
                shownPx.floatValue = value
            }
            if (target == 0f) pullPx.floatValue = 0f
            then()
        }
    }

    // Release: far enough or fast enough slides out, otherwise the sheet goes back up.
    val settle: (Float) -> Unit = { velocityY ->
        if (shownPx.floatValue > closeThresholdPx || velocityY > 1200f) {
            animateShownTo(heightPx) { onDismiss() }
        } else {
            animateShownTo(0f)
        }
    }
    val close = { animateShownTo(heightPx) { onDismiss() } }

    LaunchedEffect(Unit) { animateShownTo(0f) }

    val connection = remember(heightPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Pushing back up while the sheet is pulled down moves the sheet, not the list.
                if (available.y < 0f && pullPx.floatValue > 0f) {
                    val take = (-available.y).coerceAtMost(pullPx.floatValue)
                    render(pullPx.floatValue - take)
                    return Offset(0f, -take)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && source == NestedScrollSource.UserInput) {
                    render(pullPx.floatValue + available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                // A fling that never pulled the sheet is the list's own: leave it alone.
                if (pullPx.floatValue > 0f) settle(available.y)
                return Velocity.Zero
            }
        }
    }

    // A Dialog window covers the whole screen; as a plain Box the sheet only covered the content
    // area of the screen behind it and left its app bar visible.
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            // Without this the dialog window itself is resized by the keyboard and the sheet's
            // height follows it; insets are delivered to the content instead.
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Color.Black.copy(
                            alpha = 0.28f * (1f - shownPx.floatValue / heightPx).coerceIn(0f, 1f),
                        ),
                    )
                    .clickable { close() },
            )
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(sheetHeight)
                    .offset { IntOffset(0, shownPx.floatValue.roundToInt()) }
                    .nestedScroll(connection),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragEnd = { settle(0f) },
                                    onDragCancel = { settle(0f) },
                                ) { change, dragAmount ->
                                    change.consume()
                                    render((pullPx.floatValue + dragAmount).coerceIn(0f, heightPx * 2f))
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp)),
                        )
                    }
                    content()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorkstationBriefingSheet(
    visible: Boolean,
    bridgeName: String,
    state: BriefingStreamState,
    followUpTurns: List<BriefingFollowUpTurn>,
    aiTitlesByKey: Map<String, String> = emptyMap(),
    allSessions: List<SessionEntity> = emptyList(),
    pendingSends: List<dev.ddgrcf.sidekick.data.PendingSessionSend> = emptyList(),
    sendingPendingId: String = "",
    onConfirmSend: (String) -> Unit = {},
    onDismissSend: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onIncrementalUpdate: (() -> Unit)? = null,
    onRegenerate: () -> Unit,
    onAskFollowUp: (String) -> Unit,
    onOpenSession: (SessionEntity) -> Unit,
    onOpenSettings: () -> Unit,
) {
    if (!visible) return
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val view = LocalView.current
    val extras = SidekickThemeExtras.colors
    val anyBusy = state.loadingModel || state.streaming || followUpTurns.any { it.running }
    val incHandler = onIncrementalUpdate ?: onRegenerate
    val listState = rememberLazyListState()
    val newestTurn = followUpTurns.lastOrNull()
    val pinnedSend = pendingSends.firstOrNull()
    // The display height, not the window's: a Dialog window is resized by the IME, so a height
    // derived from the window configuration jumped tall on focus and settled back late on close.
    val density = LocalDensity.current
    val maxSheetHeight = with(density) {
        LocalContext.current.resources.displayMetrics.heightPixels.toDp()
    } * 0.9f

    // Follow the stream only while the user has not taken over. Any drag stops following, so a
    // scroll gesture is never yanked back to the end.
    var followStream by remember(state.streaming, newestTurn?.id) { mutableStateOf(true) }
    LaunchedEffect(listState, state.streaming, newestTurn?.id) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) followStream = false
        }
    }

    // Follow the row being rewritten, even when cached rows, links and older questions
    // follow it. Progress occupies item zero for the entire generation.
    LaunchedEffect(state.writingSid, state.rows, followStream) {
        val sid = state.writingSid ?: return@LaunchedEffect
        if (!state.streaming || !followStream) return@LaunchedEffect
        val index = state.rows.indexOfFirst { it.sid == sid }
        if (index < 0) return@LaunchedEffect
        withFrameNanos { }
        val layout = listState.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.key == "briefing:$sid" }
        if (item == null || item.offset < layout.viewportStartOffset) {
            listState.scrollToItem(index + 1)
        } else {
            val extra = item.offset + item.size - layout.viewportEndOffset
            if (extra > 0) listState.scrollBy(extra.toFloat())
        }
    }
    LaunchedEffect(newestTurn?.id, newestTurn?.answerMarkdown, newestTurn?.toolLogs?.size, followStream) {
        if (newestTurn?.running != true || !followStream) return@LaunchedEffect
        withFrameNanos { }
        val count = listState.layoutInfo.totalItemsCount
        if (count > 0) listState.scrollToItem(count - 1)
    }

    PullDownSheet(sheetHeight = maxSheetHeight, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // One inset, not two: the IME inset already contains the navigation bar while the
                // keyboard is up, so stacking navigationBarsPadding on imePadding left a gap.
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$bridgeName · 工作站全局简报",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val counts = buildList {
                        if (state.approvalCount > 0) add("${state.approvalCount} 待审批")
                        if (state.inputCount > 0) add("${state.inputCount} 待回答")
                        if (state.errorCount > 0) add("${state.errorCount} 异常")
                        if (state.workingCount > 0) add("${state.workingCount} 工作中")
                        if (state.idleCount > 0) add("${state.idleCount} 空闲")
                        if (state.backendUsed.isNotBlank()) add(state.backendUsed.uppercase())
                        if (state.contextMaxTokens > 0) add("${state.contextMaxTokens / 1024}K")
                        if (state.speedCharsPerSec > 0f) add("${state.speedCharsPerSec.toInt()} 字/s")
                        if (state.cachedUsed && !state.streaming && !state.hasPendingUpdates) {
                            val timeLabel = formatAiTime(state.cachedUpdatedMs)
                            if (timeLabel.isNotBlank()) add("更新于 $timeLabel")
                        }
                    }.joinToString(" · ")
                    if (counts.isNotBlank()) {
                        Text(
                            text = counts,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (state.approvalCount + state.inputCount + state.errorCount > 0) {
                                extras.onWarningContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                IconButton(onClick = onRegenerate, enabled = !anyBusy) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新简报")
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭")
                }
            }

            if (anyBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            } else {
                HairlineDivider()
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.streaming || state.loadingModel || state.updatingIncremental || state.progressNote.isNotBlank()) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Text(
                                text = when {
                                    state.progressNote.isNotBlank() -> state.progressNote
                                    state.loadingModel -> "正在加载端侧模型并汇总 ${state.sessionCount} 个会话…"
                                    state.updatingIncremental -> "正在基于历史简报增量更新…"
                                    else -> "正在提炼工作站会话进展…"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (state.cachedUsed && !state.streaming && state.hasPendingUpdates) {
                    val timeLabel = formatAiTime(state.cachedUpdatedMs)
                    val timeSuffix = if (timeLabel.isNotBlank()) "（$timeLabel）" else ""
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "已载入历史简报$timeSuffix · 检测到工作站变动",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = incHandler) {
                                    Text("增量更新")
                                }
                            }
                        }
                    }
                }

                if (!state.gpuFallbackReason.isNullOrBlank()) {
                    item {
                        Text(
                            text = "自动模式已回退 CPU：${state.gpuFallbackReason}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (state.missingModel) {
                    item {
                        MissingLocalModelGuideCard(onOpenSettings = {
                            onDismiss()
                            onOpenSettings()
                        })
                    }
                } else if (!state.error.isNullOrBlank()) {
                    item {
                        ErrorBanner(state.error)
                    }
                }

                if (state.rows.isNotEmpty()) {
                    itemsIndexed(state.rows, key = { _, row -> "briefing:${row.sid}" }) { index, row ->
                        val section = TranscriptCompactor.briefingSectionFor(row.stateLabel)
                        val previous = state.rows.getOrNull(index - 1)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (previous == null || TranscriptCompactor.briefingSectionFor(previous.stateLabel) != section) {
                                Text(section, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            val line = remember(row) {
                                val title = row.title.takeUnless { it.isBlank() || it == row.sid } ?: "未命名会话"
                                if (row.line.isBlank()) title else "$title：${stripLegacySessionLinks(row.line)}"
                            }
                            if (row.sid == state.writingSid) {
                                // Do not cache a Markdown tree for every prefix of the same line.
                                Text("• $line", style = MaterialTheme.typography.bodyMedium)
                            } else {
                                MarkdownContent(
                                    md = "- $line",
                                    textColor = MaterialTheme.colorScheme.onSurface,
                                    onCopyCode = { code -> clipboard.setText(AnnotatedString(code)) },
                                    selectionEnabled = !state.streaming,
                                )
                            }
                        }
                    }
                } else if (state.markdown.isNotBlank()) {
                    item {
                        MarkdownContent(
                            md = remember(state.markdown) { stripLegacySessionLinks(state.markdown) },
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = { code -> clipboard.setText(AnnotatedString(code)) },
                            selectionEnabled = !state.streaming,
                        )
                    }
                }

                if (state.sessions.isNotEmpty() && !state.missingModel) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "快速直达会话",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                state.sessions.forEach { sess ->
                                    val label = sessionLabel(sess, aiTitlesByKey)
                                    FilledTonalButton(
                                        onClick = {
                                            SidekickHaptics.click(view)
                                            onDismiss()
                                            onOpenSession(sess)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        ToolIcon(tool = sess.tool, size = 14.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                items(pendingSends.drop(1), key = { it.id }) { req ->
                    PendingSendCard(
                        req = req,
                        sendingPendingId = sendingPendingId,
                        onConfirmSend = onConfirmSend,
                        onDismissSend = onDismissSend,
                    )
                }

                items(followUpTurns, key = { it.id }) { turn ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HairlineDivider()
                        Spacer(Modifier.height(2.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "追问：${turn.question}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                        if (turn.staleBriefing) {
                            Text(
                                text = "基于未更新的历史简报回答",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                        turn.toolLogs.forEach { step ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(start = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SubdirectoryArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = step,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (!turn.error.isNullOrBlank()) {
                            ErrorBanner(turn.error)
                        } else if (turn.answerMarkdown.isNotBlank()) {
                            MarkdownContent(
                                md = remember(turn.answerMarkdown) {
                                    stripLegacySessionLinks(turn.answerMarkdown)
                                },
                                textColor = MaterialTheme.colorScheme.onSurface,
                                onCopyCode = { code -> clipboard.setText(AnnotatedString(code)) },
                                selectionEnabled = !turn.running,
                            )
                        } else if (turn.running) {
                            Text(
                                text = "正在调用工具检索细节并生成回答…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Anchor for the follow-the-stream scroll: it sits after the block that grows.
                item { Spacer(Modifier.height(1.dp)) }
            }

            if (!state.missingModel) {
                HairlineDivider()
                // The newest queued send is pinned above the input: it is the one action that must
                // not be scrolled out of reach, and it no longer hides below a long briefing.
                pinnedSend?.let { req ->
                    PendingSendCard(
                        req = req,
                        sendingPendingId = sendingPendingId,
                        onConfirmSend = onConfirmSend,
                        onDismissSend = onDismissSend,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
                // Always present: removing the row while a turn runs made the input row jump.
                FollowUpInputBar(
                    anyBusy = anyBusy,
                    onAskFollowUp = onAskFollowUp,
                )
            }
        }
    }
}

/**
 * Chips plus the follow-up field.
 *
 * It owns its text state and takes only stable parameters, so a streamed answer repainting the
 * list 20 times a second does not relayout the row the user is typing in.
 */
@Composable
private fun FollowUpInputBar(
    anyBusy: Boolean,
    onAskFollowUp: (String) -> Unit,
) {
    var queryText by remember { mutableStateOf("") }
    val view = LocalView.current
    val quickQuestions = remember {
        listOf("哪个会话报错", "改了哪些文件", "最先处理哪个")
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(quickQuestions) { chipLabel ->
            FilterChip(
                selected = false,
                enabled = !anyBusy,
                onClick = {
                    SidekickHaptics.tick(view)
                    onAskFollowUp(chipLabel)
                },
                label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
    val canSend = queryText.isNotBlank() && !anyBusy
    fun submitQuery() {
        val q = queryText.trim()
        if (q.isNotEmpty() && !anyBusy) {
            SidekickHaptics.click(view)
            queryText = ""
            onAskFollowUp(q)
        }
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            TextField(
                value = queryText,
                onValueChange = { queryText = it },
                placeholder = {
                    Text(
                        text = "追问细节（如：哪个会话报错 / 改了哪些文件）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                textStyle = MaterialTheme.typography.bodyMedium,
                singleLine = false,
                maxLines = 3,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitQuery() }),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp, max = 92.dp),
            )
            Surface(
                onClick = { submitQuery() },
                enabled = canSend,
                shape = CircleShape,
                color = if (canSend) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                modifier = Modifier
                    .padding(bottom = 10.dp)
                    .size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = "发送追问",
                        tint = if (canSend) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingSendCard(
    req: dev.ddgrcf.sidekick.data.PendingSessionSend,
    sendingPendingId: String,
    onConfirmSend: (String) -> Unit,
    onDismissSend: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    Surface(
        color = extras.warningContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "待确认发送",
                style = MaterialTheme.typography.labelMedium,
                color = extras.onWarningContainer,
            )
            Text(
                text = "目标：${req.title}（${req.tool} · ${req.sid.take(6)}）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = req.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        SidekickHaptics.tick(view)
                        onDismissSend(req.id)
                    },
                    enabled = sendingPendingId != req.id,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("取消", maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        SidekickHaptics.confirm(view)
                        onConfirmSend(req.id)
                    },
                    enabled = sendingPendingId != req.id,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(if (sendingPendingId == req.id) "发送中…" else "发送", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun MissingLocalModelGuideCard(
    onOpenSettings: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "尚未配置端侧小模型",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                text = "支持离线运行 ${LocalModelCatalog.specs.joinToString("、") { it.displayName }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("前往端侧模型设置")
                }
            }
        }
    }
}
