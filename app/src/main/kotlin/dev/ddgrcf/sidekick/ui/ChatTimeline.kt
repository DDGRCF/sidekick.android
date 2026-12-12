package dev.ddgrcf.sidekick.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.FileDownloadUi
import dev.ddgrcf.sidekick.vm.InteractiveDialogState
import dev.ddgrcf.sidekick.vm.OptimisticUserMessage
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import dev.ddgrcf.sidekick.vm.TranscriptLoadState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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

internal suspend fun scrollToListEnd(listState: LazyListState, lastIndex: Int) {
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

internal suspend fun smoothScrollToListEnd(listState: LazyListState, lastIndex: Int) {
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
internal fun ChatView(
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
    mediaDownloadErrors: Map<String, String> = emptyMap(),
    mediaDownloadSpeed: Map<String, Long> = emptyMap(),
    onDismissMediaDownloadError: (String) -> Unit = {},
    onMediaSavedToPublic: (String, String, String) -> Unit = { _, _, _ -> },
    fileDownloads: Map<String, FileDownloadUi> = emptyMap(),
    onCancelWorkspaceDownload: (String) -> Unit = {},
    onDismissFileDownloadError: (String) -> Unit = {},
    onRetryWorkspaceDownload: (String) -> Unit = {},
    workspaceCwd: String = "",
    onCopyText: (String, String) -> Unit,
    onQuoteMessage: (String, String, String?) -> Unit,
    onBtwQuoteMessage: (String, String, String?) -> Unit = { author, excerpt, thumb -> onQuoteMessage(author, excerpt, thumb) },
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
    var highlightedTurnKey by remember { mutableStateOf<String?>(null) }
    var jumpToQuotedTurnSeq by remember { mutableIntStateOf(0) }
    var jumpToQuotedTurnRequest by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var mediaLinkJumpMediaId by remember { mutableStateOf<String?>(null) }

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

    LaunchedEffect(mediaLinkJumpMediaId) {
        val mediaId = mediaLinkJumpMediaId ?: return@LaunchedEffect
        val targetIndex = chatItems.indexOfFirst { item ->
            item is ChatItem.Turn && turnMediaIds(item.turn).contains(mediaId)
        }
        if (targetIndex >= 0) {
            followBottom = false
            listState.animateScrollToItem(targetIndex)
            highlightedMediaId = mediaId
            delay(2_000L)
            if (highlightedMediaId == mediaId) {
                highlightedMediaId = null
            }
        }
        mediaLinkJumpMediaId = null
    }

    val linkContext = LocalContext.current
    val outerLinkHandler = LocalMarkdownLinkHandler.current ?: DefaultMarkdownLinkHandler
    val turnLinkClick: (String) -> Unit = remember(outerLinkHandler) {
        { url ->
            if (url.startsWith("sidekick-media://")) {
                mediaLinkJumpMediaId = url.removePrefix("sidekick-media://").substringBefore('/').trim()
            } else {
                outerLinkHandler.open(linkContext, url)
            }
        }
    }
    val downloadsByTurnKey = remember(chatItems, fileDownloads) {
        fileDownloads.values.mapNotNull { download ->
            chatItems.firstOrNull { item ->
                val (text, names) = turnTextAndMediaNames(item)
                fileDownloadMatchesTurn(download, text, names)
            }?.let { it.key to download }
        }.groupBy({ it.first }, { it.second })
    }

    // Prose paths matching any media anywhere in the conversation jump to that card,
    // not just to a card in the same turn; names used by several files stay plain links.
    val globalMediaLinkTargets = remember(chatItems) {
        mediaLinkTargetsFor(chatItems.flatMap { turnMediaParts(it) })
    }

    LaunchedEffect(jumpToQuotedTurnRequest) {
        val (_, targetKey) = jumpToQuotedTurnRequest ?: return@LaunchedEffect
        val targetIndex = chatItems.indexOfFirst { it.key == targetKey }
        if (targetIndex < 0) return@LaunchedEffect
        followBottom = false
        programmaticScrolling = true
        try {
            listState.animateScrollToItem(targetIndex)
        } finally {
            programmaticScrolling = false
        }
        highlightedTurnKey = targetKey
        delay(1_400L)
        if (highlightedTurnKey == targetKey) {
            highlightedTurnKey = null
        }
    }

    var bubbleMenuText by remember { mutableStateOf<Pair<String, String?>?>(null) }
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
                ) { itemIndex, item ->
                    val isTurnHighlighted = highlightedTurnKey != null && highlightedTurnKey == item.key
                    val highlightColor by animateColorAsState(
                        targetValue = if (isTurnHighlighted) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                        label = "quotedTurnHighlight",
                    )
                    val jumpToQuote: (ParsedQuotedPrompt) -> Boolean = { quote ->
                        val sourceIndex = findQuotedSourceIndex(chatItems, itemIndex, quote)
                        if (sourceIndex != null) {
                            jumpToQuotedTurnSeq++
                            jumpToQuotedTurnRequest = jumpToQuotedTurnSeq to chatItems[sourceIndex].key
                            true
                        } else {
                            false
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (highlightColor.alpha > 0f) {
                                    Modifier.background(highlightColor, RoundedCornerShape(18.dp))
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        when (item) {
                            is ChatItem.Turn -> {
                                val turn = item.turn
                                val isLastTurn = turn === turns.lastOrNull()
                                when (turn) {
                                    is ChatTurn.User -> UserPromptTurn(
                                        parts = turn.textParts + turn.mediaParts,
                                        fetchedMediaPaths = fetchedMediaPaths,
                                        mediaDownloadProgress = mediaDownloadProgress,
                                        mediaDownloadErrors = mediaDownloadErrors,
                                        mediaDownloadSpeed = mediaDownloadSpeed,
                                        onDismissMediaDownloadError = onDismissMediaDownloadError,
                                        onMediaSavedToPublic = onMediaSavedToPublic,
                                        highlightedMediaId = highlightedMediaId,
                                        onLongPressText = { text, thumb -> bubbleMenuText = text to thumb },
                                        onJumpToQuote = jumpToQuote,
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
                                            mediaDownloadErrors = mediaDownloadErrors,
                                            mediaDownloadSpeed = mediaDownloadSpeed,
                                            onDismissMediaDownloadError = onDismissMediaDownloadError,
                                            onMediaSavedToPublic = onMediaSavedToPublic,
                                            workspaceCwd = workspaceCwd,
                                            onLinkClick = turnLinkClick,
                                            mediaLinkTargets = globalMediaLinkTargets,
                                            highlightedMediaId = highlightedMediaId,
                                            onCopyText = onCopyText,
                                            onQuote = { author, excerpt, thumb -> onQuoteMessage(author, excerpt, thumb) },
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
                                    mediaDownloadErrors = mediaDownloadErrors,
                                    mediaDownloadSpeed = mediaDownloadSpeed,
                                    onDismissMediaDownloadError = onDismissMediaDownloadError,
                                    onMediaSavedToPublic = onMediaSavedToPublic,
                                    onLongPressText = { text, thumb -> bubbleMenuText = text to thumb },
                                    onJumpToQuote = jumpToQuote,
                                    onAutoFetchMedia = onAutoFetchMedia,
                                    onOpenImage = onOpenImage,
                                    onOpenVideo = onOpenVideo,
                                    onOpenFile = onOpenFile,
                                    onCancelFileDownload = onCancelFileDownload,
                                )
                            }
                        }
                        DownloadProgressUnderTurn(
                            item = item,
                            downloads = downloadsByTurnKey[item.key].orEmpty(),
                            onCancel = onCancelWorkspaceDownload,
                            onRetry = onRetryWorkspaceDownload,
                            onDismissError = onDismissFileDownloadError,
                        )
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

    bubbleMenuText?.let { (targetText, targetThumb) ->
        val actions = listOf(
            Triple(Icons.Rounded.ContentCopy, "复制消息") {
                bubbleMenuText = null
                onCopyText(targetText, "消息")
            },
            Triple(Icons.Rounded.FormatQuote, "引用回复") {
                bubbleMenuText = null
                onQuoteMessage("你", summarizeExcerpt(targetText), targetThumb)
            },
            Triple(Icons.Rounded.Edit, "填入输入框重编") {
                bubbleMenuText = null
                onReeditMessage(targetText)
            },
            Triple(Icons.Rounded.QuestionAnswer, "旁白追问") {
                bubbleMenuText = null
                onBtwQuoteMessage("你", summarizeExcerpt(targetText), targetThumb)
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
                        onQuoteMessage(target.authorLabel, summarizeExcerpt(target.plainText), target.mediaThumbnailB64)
                    },
                )
                add(
                    Triple(Icons.Rounded.QuestionAnswer, "旁白追问") {
                        assistantMenuTarget = null
                        onBtwQuoteMessage(target.authorLabel, summarizeExcerpt(target.plainText), target.mediaThumbnailB64)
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
    val mediaThumbnailB64: String? = null,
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
    mediaDownloadErrors: Map<String, String> = emptyMap(),
    mediaDownloadSpeed: Map<String, Long> = emptyMap(),
    onDismissMediaDownloadError: (String) -> Unit = {},
    onMediaSavedToPublic: (String, String, String) -> Unit = { _, _, _ -> },
    workspaceCwd: String = "",
    onLinkClick: ((String) -> Unit)? = null,
    mediaLinkTargets: Map<String, String> = emptyMap(),
    highlightedMediaId: String? = null,
    onCopyText: (String, String) -> Unit,
    onQuote: (String, String, String?) -> Unit,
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
                mediaThumbnailB64 = turn.mediaParts.firstOrNull { !it.thumbnailB64.isNullOrBlank() }?.thumbnailB64,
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
                            mediaThumbnailB64 = turn.mediaParts.firstOrNull { !it.thumbnailB64.isNullOrBlank() }?.thumbnailB64,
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
                    val highlightColor by animateColorAsState(
                        targetValue = if (isHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                        label = "media-highlight",
                    )
                    Box(
                        modifier = Modifier.background(highlightColor, RoundedCornerShape(14.dp)),
                    ) {
                        MediaPartCard(
                            media = media,
                            resolvedPath = fetchedMediaPaths[media.mediaId],
                            downloadProgress = mediaDownloadProgress[media.mediaId],
                            downloadError = mediaDownloadErrors[media.mediaId],
                            downloadSpeed = mediaDownloadSpeed[media.mediaId] ?: 0L,
                            onDismissDownloadError = { onDismissMediaDownloadError(media.mediaId) },
                            onMediaSaved = onMediaSavedToPublic,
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
                    mediaLinkTargets = mediaLinkTargets,
                    workspaceCwd = workspaceCwd,
                    onLinkClick = onLinkClick,
                )
            }
        }

        if (activeDraft != null && activeDraft.active && liveText.isNotBlank() && liveText != plainText) {
            val renderedMd = remember(liveText) { "${liveText.trimEnd('\n')} ▍" }
            MarkdownContent(
                md = renderedMd,
                textColor = MaterialTheme.colorScheme.onBackground,
                onCopyCode = { code -> onCopyText(code, "代码") },
                mediaLinkTargets = mediaLinkTargets,
                workspaceCwd = workspaceCwd,
                onLinkClick = onLinkClick,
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
                val highlightColor by animateColorAsState(
                    targetValue = if (isHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                    label = "media-highlight",
                )
                Box(
                    modifier = Modifier.background(highlightColor, RoundedCornerShape(14.dp)),
                ) {
                    MediaPartCard(
                        media = media,
                        resolvedPath = fetchedMediaPaths[media.mediaId],
                        downloadProgress = mediaDownloadProgress[media.mediaId],
                        downloadError = mediaDownloadErrors[media.mediaId],
                        downloadSpeed = mediaDownloadSpeed[media.mediaId] ?: 0L,
                        onDismissDownloadError = { onDismissMediaDownloadError(media.mediaId) },
                        onMediaSaved = onMediaSavedToPublic,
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
                onQuote = { onQuote(authorLabel, summarizeExcerpt(plainText), turn.mediaParts.firstOrNull { !it.thumbnailB64.isNullOrBlank() }?.thumbnailB64) },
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
internal fun InteractiveDialogOverlay(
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
    mediaDownloadErrors: Map<String, String> = emptyMap(),
    mediaDownloadSpeed: Map<String, Long> = emptyMap(),
    onDismissMediaDownloadError: (String) -> Unit = {},
    onMediaSavedToPublic: (String, String, String) -> Unit = { _, _, _ -> },
    highlightedMediaId: String? = null,
    onLongPressText: (String, String?) -> Unit,
    onJumpToQuote: ((ParsedQuotedPrompt) -> Boolean)? = null,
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
    val rawUserText = remember(textParts) { textParts.joinToString("\n") { it.text }.trim() }
    // A prompt that replies to another message carries the quote as a markdown line; render it
    // as a card so the bubble only shows what the user actually wrote.
    val quotedPrompt = remember(rawUserText) { parseQuotedUserPrompt(rawUserText) }
    val userPlainText = quotedPrompt?.body ?: rawUserText

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        mediaParts.forEach { media ->
            val isHighlighted = highlightedMediaId != null && highlightedMediaId == media.mediaId
            val highlightColor by animateColorAsState(
                targetValue = if (isHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                label = "media-highlight",
            )
            Box(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .background(highlightColor, RoundedCornerShape(14.dp)),
            ) {
                MediaPartCard(
                    media = media,
                    resolvedPath = fetchedMediaPaths[media.mediaId],
                    downloadProgress = mediaDownloadProgress[media.mediaId],
                    downloadError = mediaDownloadErrors[media.mediaId],
                    downloadSpeed = mediaDownloadSpeed[media.mediaId] ?: 0L,
                    onDismissDownloadError = { onDismissMediaDownloadError(media.mediaId) },
                    onMediaSaved = onMediaSavedToPublic,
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
                val hasQuote = quotedPrompt != null
                Column(
                    modifier = Modifier
                        .then(if (hasQuote) Modifier.width(IntrinsicSize.Max) else Modifier)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                if (userPlainText.isNotEmpty()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPressText(userPlainText, mediaParts.firstOrNull { !it.thumbnailB64.isNullOrBlank() }?.thumbnailB64)
                                }
                            },
                        )
                        .padding(
                            horizontal = if (hasQuote) 10.dp else 16.dp,
                            vertical = if (hasQuote) 9.dp else 11.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (quotedPrompt != null) {
                        QuotedReplyCard(
                            quote = quotedPrompt,
                            onJumpToSource = onJumpToQuote?.let { jump -> { jump(quotedPrompt) } },
                        )
                    }
                    val visibleText = quotedPrompt?.body ?: rawUserText
                    if (visibleText.isNotEmpty()) {
                        Text(
                            text = visibleText,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                lineHeight = 23.sp,
                            ),
                            color = extras.onUserBubble,
                            modifier = if (hasQuote) Modifier.padding(horizontal = 6.dp) else Modifier,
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

/** A user prompt whose leading `> [author]: excerpt` line is a reply to another message. */
internal data class ParsedQuotedPrompt(
    val author: String,
    val excerpt: String,
    val body: String,
)

private val QUOTED_HEADER = Regex("""^> \[([^\]\n]{1,64})\]: ?(.*)$""")

/**
 * Splits the quote off a prompt produced by `formatMessageWithQuote` so the timeline can
 * render it as a reply card instead of a plain blockquote inside the user bubble.
 * Only a single leading quote line followed by a blank line (or the end of the prompt)
 * qualifies: a free-form markdown quote typed by hand stays untouched.
 */
internal fun parseQuotedUserPrompt(raw: String): ParsedQuotedPrompt? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("> [")) return null
    val newline = trimmed.indexOf('\n')
    val headerLine = if (newline < 0) trimmed else trimmed.substring(0, newline)
    val header = QUOTED_HEADER.matchEntire(headerLine) ?: return null
    val rest = if (newline < 0) "" else trimmed.substring(newline)
    val separator = when {
        newline < 0 -> true
        rest.startsWith("\n\n") -> true
        rest.trim().isEmpty() -> true
        else -> false
    }
    if (!separator) return null
    return ParsedQuotedPrompt(
        author = header.groupValues[1].trim(),
        excerpt = header.groupValues[2].trim(),
        body = if (newline < 0) "" else trimmed.substring(newline + 1).trim(),
    )
}

@Composable
private fun QuotedReplyCard(
    quote: ParsedQuotedPrompt,
    onJumpToSource: (() -> Boolean)? = null,
    modifier: Modifier = Modifier,
) {
    val extras = SidekickThemeExtras.colors
    var expanded by remember(quote.author, quote.excerpt) { mutableStateOf(false) }
    var isTruncated by remember(quote.author, quote.excerpt) { mutableStateOf(false) }
    val canToggle = isTruncated || expanded
    val canClickCard = onJumpToSource != null || canToggle

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (canClickCard) {
                    Modifier.clickable {
                        val jumped = onJumpToSource?.invoke() == true
                        if (!jumped && canToggle) {
                            expanded = !expanded
                        }
                    }
                } else {
                    Modifier
                },
            ),
        shape = RoundedCornerShape(12.dp),
        color = extras.onUserBubble.copy(alpha = 0.08f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .animateContentSize()
                .padding(start = 8.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .fillMaxHeight()
                    .padding(vertical = 1.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
            )
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FormatQuote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = "引用 ${quote.author}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (canToggle) {
                        Spacer(Modifier.weight(1f))
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "收起引用" else "展开引用",
                            tint = extras.onUserBubble.copy(alpha = 0.55f),
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { expanded = !expanded }
                                .padding(2.dp),
                        )
                    }
                }
                if (quote.excerpt.isNotEmpty()) {
                    Text(
                        text = quote.excerpt,
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.onUserBubble.copy(alpha = 0.75f),
                        maxLines = if (expanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (!expanded) {
                                isTruncated = result.hasVisualOverflow
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Locates the most recent chat item before [currentItemIndex] that produced [quote].
 * Matches against Markdown-stripped text so both recent and legacy quoted prompts resolve.
 */
internal fun findQuotedSourceIndex(
    chatItems: List<ChatItem>,
    currentItemIndex: Int,
    quote: ParsedQuotedPrompt,
): Int? {
    val rawNeedle = quote.excerpt.trim().removeSuffix("…").trim()
    if (rawNeedle.isEmpty() || currentItemIndex <= 0) return null
    val normalizedNeedle = summarizeExcerpt(rawNeedle, maxChars = Int.MAX_VALUE)
    if (normalizedNeedle.isEmpty()) return null
    val shortNeedle = normalizedNeedle.take(48)
    val isUserAuthor = quote.author == "你" || quote.author.equals("you", ignoreCase = true)

    fun extractCandidates(item: ChatItem): List<String> = when (item) {
        is ChatItem.Turn -> when (val turn = item.turn) {
            is ChatTurn.User -> if (isUserAuthor) {
                val raw = turn.textParts.joinToString("\n") { it.text }.trim()
                val body = parseQuotedUserPrompt(raw)?.body ?: raw
                listOfNotNull(body.takeIf { it.isNotEmpty() })
            } else {
                emptyList()
            }
            is ChatTurn.Assistant -> if (!isUserAuthor) {
                buildList {
                    val prose = turn.textBlocks.joinToString("\n\n").trim()
                    if (prose.isNotEmpty()) add(prose)
                    turn.questions.forEach { q ->
                        if (q.question.isNotBlank()) add(q.question)
                    }
                }
            } else {
                emptyList()
            }
            is ChatTurn.SystemEvent -> emptyList()
        }
        is ChatItem.Optimistic -> if (isUserAuthor) {
            val raw = item.message.text.trim()
            val body = parseQuotedUserPrompt(raw)?.body ?: raw
            listOfNotNull(body.takeIf { it.isNotEmpty() })
        } else {
            emptyList()
        }
    }

    var fallbackContains: Int? = null
    val upper = (currentItemIndex - 1).coerceAtMost(chatItems.lastIndex)
    for (idx in upper downTo 0) {
        val candidates = extractCandidates(chatItems[idx])
        for (raw in candidates) {
            val normalized = summarizeExcerpt(raw, maxChars = Int.MAX_VALUE)
            if (normalized.startsWith(normalizedNeedle)) return idx
            if (fallbackContains == null && (normalized.contains(normalizedNeedle) || (shortNeedle.length >= 16 && normalized.contains(shortNeedle)))) {
                fallbackContains = idx
            }
        }
    }
    return fallbackContains
}

private val EXCERPT_CODE_BLOCK_REGEX = Regex("""```[\s\S]*?```""")
private val EXCERPT_IMAGE_REGEX = Regex("""!\[([^\]]*)]\([^)]+\)""")
private val EXCERPT_LINK_REGEX = Regex("""\[([^\]]+)]\([^)]+\)""")
private val EXCERPT_LINE_PREFIX_REGEX = Regex("""^(?:#{1,6}\s+|>\s*|[-*+]\s+|\d+\.\s+)""")
private val EXCERPT_INLINE_STYLE_REGEX = Regex("""\*\*|__|~~|`""")
private val EXCERPT_ITALIC_REGEX = Regex("""(?<!\w)\*([^*\n]+)\*(?!\w)""")
private val EXCERPT_WHITESPACE_REGEX = Regex("""\s+""")

internal fun summarizeExcerpt(raw: String, maxChars: Int = 160): String {
    val clean = raw
        .replace(EXCERPT_CODE_BLOCK_REGEX, " [代码块] ")
        // Image embeds are dropped from excerpts entirely; the quote banner shows the
        // real thumbnail (carried on QuotedMessage) instead of placeholder text.
        .replace(EXCERPT_IMAGE_REGEX, " ")
        .replace(EXCERPT_LINK_REGEX, "$1")
        .lines()
        .map { line ->
            var s = line.trim()
            while (EXCERPT_LINE_PREFIX_REGEX.containsMatchIn(s)) {
                s = EXCERPT_LINE_PREFIX_REGEX.replaceFirst(s, "").trimStart()
            }
            s
        }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .replace(EXCERPT_INLINE_STYLE_REGEX, "")
        .replace(EXCERPT_ITALIC_REGEX, "$1")
        .replace(EXCERPT_WHITESPACE_REGEX, " ")
        .trim()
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

private fun turnMediaParts(item: ChatItem): List<UiPart.Media> = when (item) {
    is ChatItem.Turn -> when (val turn = item.turn) {
        is ChatTurn.User -> turn.mediaParts
        is ChatTurn.Assistant -> turn.mediaParts
        is ChatTurn.SystemEvent -> emptyList()
    }
    is ChatItem.Optimistic -> emptyList()
}

private fun turnMediaIds(turn: ChatTurn): List<String> = when (turn) {
    is ChatTurn.User -> turn.mediaParts.map { it.mediaId }
    is ChatTurn.Assistant -> turn.mediaParts.map { it.mediaId }
    is ChatTurn.SystemEvent -> emptyList()
}

private fun turnTextAndMediaNames(item: ChatItem): Pair<String, List<String>> = when (item) {
    is ChatItem.Turn -> when (val turn = item.turn) {
        is ChatTurn.User -> turn.textParts.joinToString("\n") { it.text } to turn.mediaParts.map { it.name }
        is ChatTurn.Assistant -> turn.textBlocks.joinToString("\n") to turn.mediaParts.map { it.name }
        is ChatTurn.SystemEvent -> turn.detail to emptyList()
    }
    is ChatItem.Optimistic -> item.message.text to emptyList()
}

/**
 * Shows the file transfer under the turn that owns it, so leaving the file page does not hide
 * the transfer. Binding is by workspace relPath (see [fileDownloadMatchesTurn]), and the row
 * stays visible after a failure so the user can retry from the chat itself.
 */
@Composable
private fun DownloadProgressUnderTurn(
    item: ChatItem,
    downloads: List<FileDownloadUi>,
    onCancel: (String) -> Unit = {},
    onRetry: (String) -> Unit = {},
    onDismissError: (String) -> Unit = {},
) {
    // Active progress lives on the card and the composer transfer bar now; the under-turn
    // row only remains for failures, which need their retry/dismiss in context.
    val failedDownloads = downloads.filter { it.error != null }
    if (failedDownloads.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        failedDownloads.forEach { download ->
            TransferProgressRow(
                bytes = download.bytes,
                total = download.total,
                speedPerSec = download.bytesPerSec,
                error = download.error,
                onRetry = if (download.error != null && download.relPath.isNotBlank()) {
                    ({ onRetry(download.relPath) })
                } else {
                    null
                },
                onCancel = if (download.active) ({ onCancel(download.relPath) }) else null,
                onDismiss = if (download.error != null) ({ onDismissError(download.relPath) }) else null,
                modifier = Modifier.fillMaxWidth(),
            )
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
