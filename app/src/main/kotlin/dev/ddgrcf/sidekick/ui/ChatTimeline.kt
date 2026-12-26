package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.SideEffect
import dev.ddgrcf.sidekick.util.ChatTrace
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
import kotlinx.coroutines.flow.first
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

    // 仅标记位置，草稿正文变化不重建列表。
    data object Live : ChatItem {
        override val key = "streaming-assistant-draft"
        override val contentType = "streaming_turn"
    }

    data class Optimistic(val message: OptimisticUserMessage) : ChatItem {
        override val key: String get() = "opt-${message.id}"
        override val contentType: String get() = "opt_user_turn"
    }
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat get() = DateTimeFormatter.ofPattern(tr(R.string.docklet_mmm_d_hh_mm))
private val yearFormat get() = DateTimeFormatter.ofPattern(tr(R.string.docklet_mmm_d_yyyy_hh_mm))

internal fun chatTimeLabel(previousMs: Long?, currentMs: Long, zone: ZoneId, today: LocalDate): String? {
    if (currentMs <= 0) return null
    val current = Instant.ofEpochMilli(currentMs).atZone(zone)
    val date = current.toLocalDate()
    if (previousMs != null && previousMs > 0) {
        if (currentMs <= previousMs) return null
        if (currentMs - previousMs < 30 * 60_000L &&
            Instant.ofEpochMilli(previousMs).atZone(zone).toLocalDate() == date
        ) return null
    }
    return when {
        date == today -> current.format(clockFormat)
        date == today.minusDays(1) -> tr(R.string.docklet_yesterday) + current.format(clockFormat)
        date.year == today.year -> current.format(dateFormat)
        else -> current.format(yearFormat)
    }
}

// 只查询当前可见项。助手回合可能包含很多条工具消息，间隔从最后一条算起。
private fun ChatItem.timeMs(messages: List<MessageEntity>, end: Boolean): Long = when (this) {
    ChatItem.Live -> 0L
    is ChatItem.Optimistic -> message.createdMs
    is ChatItem.Turn -> {
        val seq = if (end) turn.lastSeq else turn.seq
        messages.getOrNull(messages.binarySearchBy(seq) { it.seq })?.createdMs ?: 0L
    }
}

/**
 * Merges committed turns with prompts that have not reached the bridge yet.
 *
 * A growing assistant turn cannot move a new prompt above already visible work.
 * Only the beginning of a distinct turn can carry it below the pending prompt.
 */
internal fun buildChatItems(
    turns: List<ChatTurn>,
    optimistic: List<OptimisticUserMessage>,
    standalone: Boolean = false,
): List<ChatItem> {
    val out = ArrayList<ChatItem>(turns.size + optimistic.size + if (standalone) 1 else 0)
    var oi = 0
    // 后发的插话仍属于当前轮，显式排队的消息始终排在当前草稿之后。
    val ordered = optimistic.sortedBy { it.queued }
    val queuedStart = ordered.indexOfFirst { it.queued }.let { if (it < 0) optimistic.size else it }
    for (turn in turns) {
        // afterSeq == 0 means "nothing cached yet when this was queued" — the anchor is unknown, so
        // it stays at the tail instead of jumping above a transcript that loaded afterwards.
        while (oi < queuedStart && ordered[oi].afterSeq in 1 until turn.seq) {
            out += ChatItem.Optimistic(ordered[oi])
            oi++
        }
        out += ChatItem.Turn(turn)
    }
    while (oi < queuedStart) out += ChatItem.Optimistic(ordered[oi++])
    if (standalone) out += ChatItem.Live
    while (oi < optimistic.size) {
        out += ChatItem.Optimistic(ordered[oi])
        oi++
    }
    return out
}

private data class ChatLayout(
    val index: Int,
    val offset: Int,
    val scrolling: Boolean,
    val count: Int,
    val viewport: Int,
    val last: Int,
    val height: Int,
    val gap: Int,
)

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
    val pulseAlpha = rememberSkeletonPulseAlpha()
    val barColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val subtleColor = MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(pulseAlpha)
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
                AgentIconOrAvatar(tool = tool, defaultSize = 18.dp, avatarSize = 26.dp, phase = "thinking")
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
    workspaceCwd: String = "",
    onCopyText: (String, String) -> Unit,
    canReply: Boolean = true,
    onQuoteMessage: (String, String, String?) -> Unit,
    onBtwQuoteMessage: (String, String, String?) -> Unit = { author, excerpt, thumb -> onQuoteMessage(author, excerpt, thumb) },
    onReeditMessage: (String) -> Unit = {},
    onAutoFetchMedia: (UiPart.Media) -> Unit,
    onOpenImage: (UiPart.Media) -> Unit,
    onOpenVideo: (UiPart.Media) -> Unit,
    onOpenFile: (UiPart.Media) -> Unit = {},
    onCancelFileDownload: (String) -> Unit = {},
    onSelectQuestionOption: ((optionIndex: Int, optionLabel: String, isSingleSelect: Boolean) -> Unit)? = null,
    pendingForm: (@Composable (Modifier) -> Unit)? = null,
    answeredByDock: Boolean = false,
    loadingOlder: Boolean = false,
    onLoadOlder: () -> Unit = {},
    onExpandTranscript: () -> Boolean = { false },
    modifier: Modifier = Modifier,
    scrollToBottomSignal: Int = 0,
    precomputedTurns: List<ChatTurn>? = null,
    searchTarget: String? = null,
    jumpToAttachmentRequest: Triple<Int, Int, String>? = null,
    streamingDraftFlow: StateFlow<StreamingMessageState>? = null,
    lastEventMsFlow: StateFlow<Long>? = null,
    turnStartedMs: Long? = null,
    showCompactionProgress: Boolean = false,
) {
    val turns = precomputedTurns ?: remember(messages, decodeParts) {
        groupMessagesIntoChatTurns(messages, decodeParts)
    }

    // The draft can clear before Room emits the committed turn. Removing a tall
    // tail even for one frame makes LazyColumn clamp the reader's scroll offset.
    // Keep just the last visible snapshot while paused, scoped to this transcript tail.
    val incomingDraft = streamingDraftFlow?.collectAsStateWithLifecycle()?.value ?: streamingDraft
    val tail = turns.lastOrNull()
    val record = if (turns.isEmpty()) null else messages.firstOrNull()
    var pausedDraft by remember(record?.bridgeId, record?.convId, tail?.lastSeq, optimisticUserMessages.lastOrNull { !it.queued }?.id) {
        mutableStateOf<StreamingMessageState?>(null)
    }
    val hasLiveBody = incomingDraft.active && (incomingDraft.text.isNotBlank() || incomingDraft.thinking.isNotBlank())
    val handoff = if (hasLiveBody) null else pausedDraft
    if (handoff != null) {
        LaunchedEffect(handoff) {
            // A cancelled or failed stream may never produce a committed message.
            delay(1000)
            pausedDraft = null
        }
    }
    val resolvedDraft = handoff ?: incomingDraft
    val draftHasContent = resolvedDraft.text.isNotBlank() || resolvedDraft.thinking.isNotBlank()
    // A turn that has emitted nothing but a status must not paint a model header over an empty body:
    // that read as a frozen bubble. A status on its own still counts as the agent telling us what it
    // is doing though, so it renders as the timeline's live status row instead of a header.
    val hasAgentStatus = resolvedDraft.status.isNotBlank()
    val liveStreaming = resolvedDraft.active && (draftHasContent || hasAgentStatus)

    if (pendingForm == null && turns.isEmpty() && optimisticUserMessages.isEmpty() && !resolvedDraft.active) {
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
                        AgentIconOrAvatar(tool = tool, defaultSize = 36.dp, avatarSize = 52.dp, phase = "dispatch")
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tr(R.string.docklet_connecting_to_session, LocalAgentIdentities.current?.getOrNull(LocalSessionAvatarKey.current, tool, LocalSessionAvatarFallbackKey.current)?.name ?: ToolVisuals.label(tool)),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = tr(R.string.docklet_conversation_will_sync_automatically_after_the),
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
                        text = tr(R.string.docklet_syncing_conversation),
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
                        AgentIconOrAvatar(tool = tool, defaultSize = 36.dp, avatarSize = 52.dp, phase = "wave")
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tr(R.string.docklet_connected_to_session, LocalAgentIdentities.current?.getOrNull(LocalSessionAvatarKey.current, tool, LocalSessionAvatarFallbackKey.current)?.name ?: ToolVisuals.label(tool)),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isRpcSession) {
                                tr(R.string.docklet_send_a_prompt_to_start_a)
                            } else {
                                tr(R.string.docklet_send_a_prompt_to_start_a_2)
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
        optimisticUserMessages.all { it.queued } &&
        tail is ChatTurn.Assistant && resolvedDraft.ownerSeq <= tail.lastSeq
    // Rendering a standalone turn needs real content. A status-only draft belongs to the merged
    // timeline row; painting it as its own header is exactly the empty bubble this avoids.
    val showStandaloneStreaming = resolvedDraft.active && draftHasContent && !mergeStreamingIntoLastTurn
    // Nothing but a status is available and no existing turn can host it, so the wait would render
    // as literally nothing. This line is the only thing on screen until the first token arrives.
    val isWaitingForFirstToken = resolvedDraft.active && !draftHasContent && !mergeStreamingIntoLastTurn
    val showAwaitingLine = pendingForm == null && isWaitingForFirstToken && !showStandaloneStreaming
    // One ordered list for turns and optimistic prompts. They used to be two separate `items()`
    // blocks, so anything the bridge committed while the prompt was still bouncing through the
    // relay landed above the bubble the user just sent. Optimistic prompts anchor on the seq they
    // were queued after instead, which keeps them at the bottom of the transcript.
    val standalone = showStandaloneStreaming || showAwaitingLine
    val chatItems = remember(turns, optimisticUserMessages, standalone) {
        buildChatItems(turns, optimisticUserMessages, standalone)
    }
    val totalItems = chatItems.size + if (pendingForm != null) 1 else 0

    // Restore before measurement. A saved LazyColumn index would point at another turn
    // after history was prepended or optimistic bubbles were replaced.
    val context = LocalContext.current
    val readingKey = remember(record?.bridgeId, record?.convId) {
        record?.let { chatReadingKey(it.bridgeId, it.convId) }
    }
    val start = remember(readingKey) {
        chatStart(chatItems, totalItems, readingKey?.let { context.chatReadingPositions().getString(it, null) })
    }
    val listState = remember(readingKey) { LazyListState(start.index, start.offset) }
    val scope = rememberCoroutineScope()
    var followBottom by remember(listState) { mutableStateOf(start.follow) }
    val retainBody = !followBottom && hasLiveBody
    if (retainBody || followBottom) {
        SideEffect { pausedDraft = if (retainBody) incomingDraft else null }
    }
    SaveChatPosition(readingKey, listState) { followBottom }
    // A single sample after a burst. Do not log on every draft token or scroll.
    val receivedSeq = messages.lastOrNull()?.seq
    LaunchedEffect(listState, receivedSeq, tail?.lastSeq, optimisticUserMessages.size, resolvedDraft.active) {
        delay(300)
        val assistant = tail as? ChatTurn.Assistant
        ChatTrace.i(
            "ui.timeline",
            "conv=${record?.convId} received=$receivedSeq grouped=${tail?.lastSeq} " +
                "texts=${assistant?.textBlocks?.size ?: 0} tools=${assistant?.activities?.size ?: 0} " +
                "pending=${optimisticUserMessages.size} active=${resolvedDraft.active} follow=$followBottom " +
                "visible=${listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index} items=${listState.layoutInfo.totalItemsCount}",
        )
    }
    val showJumpToBottom by remember(listState) {
        derivedStateOf { !followBottom && listState.canScrollForward }
    }
    var programmaticScrolling by remember(listState) { mutableStateOf(false) }
    var programmaticScrollJob by remember(listState) { mutableStateOf<Job?>(null) }
    var allowBackfill by remember(listState) { mutableStateOf(false) }

    // Use measured bounds as the single source of truth. Draft text, image decode, keyboard
    // and header changes all affect the viewport without necessarily changing the turn list.
    LaunchedEffect(listState) {
        var previous: ChatLayout? = null
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            val gap = when {
                last == null -> 0
                last.index != info.totalItemsCount - 1 -> Int.MAX_VALUE
                else -> last.offset + last.size + info.afterContentPadding - info.viewportEndOffset
            }
            ChatLayout(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress, info.totalItemsCount, info.viewportEndOffset,
                last?.index ?: -1, last?.size ?: 0, gap)
        }.collect { now ->
            val prev = previous
            previous = now
            if (now.last < 0 || programmaticScrolling) return@collect
            // Accessibility scroll-to-index can start and finish in the same frame.
            val movedUp = prev != null && now.count == prev.count && now.viewport == prev.viewport &&
                (now.last < prev.last || (now.last == prev.last && now.height == prev.height)) &&
                (now.index < prev.index || (now.index == prev.index && now.offset < prev.offset))
            if (now.scrolling || prev?.scrolling == true || movedUp) {
                allowBackfill = true
                followBottom = now.gap <= 2
            }
            if (followBottom && !now.scrolling && now.gap > 1) {
                if (now.last != now.count - 1) {
                    listState.requestScrollToItem(now.count - 1, CHAT_END_OFFSET)
                } else {
                    listState.scrollBy(now.gap.toFloat())
                }
            }
        }
    }

    // Only local submissions should override a saved reading position. A history refresh
    // can end in a user turn too, including one sent from a different device.
    var previousSignal by remember(listState) { mutableIntStateOf(scrollToBottomSignal) }
    LaunchedEffect(listState, scrollToBottomSignal) {
        if (previousSignal == scrollToBottomSignal) return@LaunchedEffect
        previousSignal = scrollToBottomSignal
        if (!followBottom && totalItems > 0) {
            programmaticScrollJob?.cancel()
            followBottom = true
            listState.requestScrollToItem(totalItems - 1, CHAT_END_OFFSET)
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
                allowBackfill && !programmaticScrolling && !followBottom,
                currentLoadingOlder,
            )
        }.collect { (first, canTriggerBackfill, isLoading) ->
            if (canTriggerBackfill && first <= 1 && !isLoading) {
                currentOnLoadOlder()
            }
        }
    }

    var highlightedMediaId by remember { mutableStateOf<String?>(null) }
    var highlightedTurnKey by remember { mutableStateOf<String?>(null) }
    var jumpToQuotedTurnSeq by remember { mutableIntStateOf(0) }
    var jumpToQuotedTurnRequest by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var mediaLinkJumpMediaId by remember { mutableStateOf<String?>(null) }

    var pendingQuote by remember(readingKey) { mutableStateOf<Pair<String, ParsedQuotedPrompt>?>(null) }
    var fallbackQuote by remember(readingKey) { mutableStateOf<ParsedQuotedPrompt?>(null) }
    val latestItems by rememberUpdatedState(chatItems)
    LaunchedEffect(pendingQuote) {
        val (key, quote) = pendingQuote ?: return@LaunchedEffect
        val source = kotlinx.coroutines.withTimeoutOrNull(2_000L) {
            snapshotFlow { latestItems }.first { items ->
                val i = items.indexOfFirst { it.key == key }
                findQuotedSourceIndex(items, i, quote) != null
            }
        }
        if (source == null) fallbackQuote = quote else {
            val i = source.indexOfFirst { it.key == key }
            findQuotedSourceIndex(source, i, quote)?.let {
                jumpToQuotedTurnRequest = ++jumpToQuotedTurnSeq to source[it].key
            }
        }
        pendingQuote = null
    }
    fallbackQuote?.let { QuotePreviewDialog(it.author, it.excerpt) { fallbackQuote = null } }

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
    // Progress updates change the byte count, not the source of the download.
    val downloadsByTurnKey = rememberTurnDownloads(chatItems, fileDownloads, workspaceCwd)

    LaunchedEffect(searchTarget) {
        if (searchTarget != null) jumpToQuotedTurnRequest = ++jumpToQuotedTurnSeq to searchTarget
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
    val workLogs = remember(listState) { mutableStateMapOf<String, WorkLogDisclosure>() }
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
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // Account for both list insets and the actual space left by the IME/composer.
            val formHeight = (maxHeight - 28.dp).coerceAtLeast(196.dp)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("chat_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                itemsIndexed(
                    chatItems,
                    key = { _, item -> item.key },
                    contentType = { _, item -> item.contentType },
                ) { itemIndex, item ->
                    if (item === ChatItem.Live) {
                        if (showStandaloneStreaming) {
                            TraceOutputFrame(resolvedDraft)
                            StreamingAssistantTurn(tool = tool, activeDraft = resolvedDraft, onCopyText = onCopyText)
                        } else {
                            AwaitingModelLine(startedMs = turnStartedMs ?: 0L, status = resolvedDraft.status)
                        }
                        return@itemsIndexed
                    }
                    val isTurnHighlighted = highlightedTurnKey == item.key || searchTarget == item.key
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
                        } else if (onExpandTranscript()) {
                            pendingQuote = item.key to quote
                            true
                        } else {
                            false
                        }
                    }
                    // Only locally sent prompts enter. Never animate a history page or a draft revision.
                    val arrival = remember(item.key) {
                        if (item is ChatItem.Optimistic && followBottom &&
                            System.currentTimeMillis() - item.message.createdMs in 0L..300L
                        ) Animatable(0f) else null
                    }
                    if (arrival != null) LaunchedEffect(arrival) { arrival.animateTo(1f, tween(150)) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (arrival == null) Modifier else Modifier.graphicsLayer {
                                alpha = arrival.value
                                translationY = (1f - arrival.value) * 6.dp.toPx()
                            })
                            .then(
                                if (highlightColor.alpha > 0f) {
                                    Modifier.background(highlightColor, RoundedCornerShape(18.dp))
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        val previous = chatItems.getOrNull(itemIndex - 1)
                        val previousMs = (if (previous === ChatItem.Live) chatItems.getOrNull(itemIndex - 2) else previous)
                            ?.timeMs(messages, end = true)
                        val currentMs = item.timeMs(messages, end = false)
                        val zone = ZoneId.systemDefault()
                        val today = LocalDate.now(zone)
                        val label = remember(previousMs, currentMs, zone, today) {
                            chatTimeLabel(previousMs, currentMs, zone, today)
                        }
                        if (label != null) {
                            Text(
                                label,
                                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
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
                                        if (attachLiveFlows) TraceOutputFrame(resolvedDraft)
                                        ModernAssistantTurn(
                                            tool = tool,
                                            turn = turn,
                                            liveDraft = if (attachLiveFlows) resolvedDraft else null,
                                            lastEventMs = if (attachLiveFlows && lastEventMsFlow == null) lastEventMs else 0L,
                                            lastEventMsFlow = if (attachLiveFlows) lastEventMsFlow else null,
                                            disclosure = workLogs[turn.key] ?: WorkLogDisclosure(),
                                            onDisclosureChange = { value ->
                                                if (value == WorkLogDisclosure()) workLogs.remove(turn.key)
                                                else workLogs[turn.key] = value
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
                                            highlightedMediaId = highlightedMediaId,
                                            onCopyText = onCopyText,
                                            onQuote = if (canReply) onQuoteMessage else null,
                                            onAutoFetchMedia = onAutoFetchMedia,
                                            onOpenImage = onOpenImage,
                                            onOpenVideo = onOpenVideo,
                                            onOpenFile = onOpenFile,
                                            onCancelFileDownload = onCancelFileDownload,
                                            onSelectQuestionOption = onSelectQuestionOption,
                                            answeredByDock = answeredByDock,
                                        )
                                    }
                                    is ChatTurn.SystemEvent -> SystemEventDividerRow(turn, showCompactionProgress)
                                }
                            }
                            ChatItem.Live -> Unit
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
                                if (item.message.queued) {
                                    Text(
                                        tr(R.string.docklet_queued),
                                        modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        DownloadProgressUnderTurn(
                            downloads = downloadsByTurnKey[item.key].orEmpty(),
                            onCancel = onCancelWorkspaceDownload,
                        )
                    }
                }
                if (pendingForm != null) {
                    item(key = "pending-form", contentType = "pending-form") {
                        pendingForm(Modifier.heightIn(max = formHeight))
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showJumpToBottom && totalItems > 0,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.85f, animationSpec = tween(180)),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.85f, animationSpec = tween(160)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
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
        val actions = buildList<Triple<ImageVector, String, () -> Unit>> {
            add(Triple(ActionIcons.Copy, tr(R.string.docklet_copy_message)) {
                bubbleMenuText = null
                onCopyText(targetText, tr(R.string.docklet_message))
            })
            if (!canReply) return@buildList
            add(Triple(ActionIcons.Quote, tr(R.string.docklet_quote_reply)) {
                bubbleMenuText = null
                onQuoteMessage(tr(R.string.docklet_you_author), summarizeExcerpt(targetText), targetThumb)
            })
            add(Triple(Icons.Rounded.Edit, tr(R.string.docklet_edit_in_input)) {
                bubbleMenuText = null
                onReeditMessage(targetText)
            })
            add(Triple(ActionIcons.Aside, tr(R.string.docklet_aside_follow_up)) {
                bubbleMenuText = null
                onBtwQuoteMessage(tr(R.string.docklet_you_author), summarizeExcerpt(targetText), targetThumb)
            })
        }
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
                        Triple(Icons.Rounded.UnfoldMore, tr(R.string.docklet_expand_current_call_chain)) {
                            assistantMenuTarget = null
                            val turn = turns.firstOrNull { it.key == target.turnKey } as? ChatTurn.Assistant
                            val ids = turn?.activities?.mapTo(mutableSetOf()) { it.callId }.orEmpty()
                            workLogs[target.turnKey] = WorkLogDisclosure(openCalls = ids)
                        },
                    )
                }
                if (target.workLogExpanded || !target.chainCollapsed) {
                    add(
                        Triple(Icons.Rounded.UnfoldLess, tr(R.string.docklet_collapse_current_call_chain)) {
                            assistantMenuTarget = null
                            workLogs[target.turnKey] = WorkLogDisclosure(collapsed = true)
                        },
                    )
                }
            }
            if (anyAssistantHasWorkLog) {
                add(
                    Triple(Icons.Rounded.ExpandLess, tr(R.string.docklet_collapse_all_call_chains)) {
                        assistantMenuTarget = null
                        turns.filterIsInstance<ChatTurn.Assistant>().forEach { t ->
                            workLogs[t.key] = WorkLogDisclosure(collapsed = true)
                        }
                    },
                )
            }
            if (target.plainText.isNotBlank()) {
                add(
                    Triple(ActionIcons.Copy, tr(R.string.docklet_copy_response)) {
                        assistantMenuTarget = null
                        onCopyText(target.plainText, tr(R.string.docklet_response))
                    },
                )
                if (!canReply) return@buildList
                add(
                    Triple(ActionIcons.Quote, tr(R.string.docklet_quote_reply)) {
                        assistantMenuTarget = null
                        onQuoteMessage(target.authorLabel, summarizeExcerpt(target.plainText), target.mediaThumbnailB64)
                    },
                )
                add(
                    Triple(ActionIcons.Aside, tr(R.string.docklet_aside_follow_up)) {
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
    lastEventMsFlow: StateFlow<Long>? = null,
    disclosure: WorkLogDisclosure,
    onDisclosureChange: (WorkLogDisclosure) -> Unit,
    onLongPressTurn: (AssistantTurnMenuTarget) -> Unit = {},
    fetchedMediaPaths: Map<String, String>,
    mediaDownloadProgress: Map<String, Pair<Long, Long>> = emptyMap(),
    mediaDownloadErrors: Map<String, String> = emptyMap(),
    mediaDownloadSpeed: Map<String, Long> = emptyMap(),
    onDismissMediaDownloadError: (String) -> Unit = {},
    onMediaSavedToPublic: (String, String, String) -> Unit = { _, _, _ -> },
    workspaceCwd: String = "",
    onLinkClick: ((String) -> Unit)? = null,
    highlightedMediaId: String? = null,
    onCopyText: (String, String) -> Unit,
    onQuote: ((String, String, String?) -> Unit)?,
    onAutoFetchMedia: (UiPart.Media) -> Unit,
    onOpenImage: (UiPart.Media) -> Unit,
    onOpenVideo: (UiPart.Media) -> Unit,
    onOpenFile: (UiPart.Media) -> Unit = {},
    onCancelFileDownload: (String) -> Unit = {},
    onSelectQuestionOption: ((optionIndex: Int, optionLabel: String, isSingleSelect: Boolean) -> Unit)? = null,
    answeredByDock: Boolean = false,
) {
    val activeDraft = liveDraft
    val effectiveLastEventMs = lastEventMsFlow?.collectAsStateWithLifecycle()?.value ?: lastEventMs
    val haptic = LocalHapticFeedback.current
    val plainText = remember(turn.textBlocks) { turn.textBlocks.joinToString("\n\n") }
    val authorLabel = turn.model?.takeIf { it.isNotBlank() }
        ?: activeDraft?.model?.takeIf { it.isNotBlank() }
        ?: ToolVisuals.label(tool)
    val liveText = remember(activeDraft?.text, turn.questions) {
        val text = sanitizeStreamingDraftText(activeDraft?.text.orEmpty())
        if (turn.questions.isEmpty()) text else stripQuestionEcho(text, turn.questions)
    }
    // Prose now lives inside `timeline` (TurnWorkStep.Prose), so the work-log card no longer
    // needs to be told about it separately — see ChatTurnTranslator.flushAssistant.
    val steps = remember(turn.timeline, turn.questions, tool, onSelectQuestionOption == null) {
        val timeline = if (turn.questions.isNotEmpty() && turn.timeline.none { it is TurnWorkStep.Question }) {
            turn.timeline + turn.questions.map { TurnWorkStep.Question(it) }
        } else turn.timeline
        if (onSelectQuestionOption == null && (tool.equals("pi", true) || tool.equals("omp", true))) {
            withoutPiQuestionEchoes(timeline)
        } else timeline
    }
    val hasVisibleQuestions = turn.questions.any { it.answered || !answeredByDock }
    val hasTimelineMedia = turn.timeline.any { it is TurnWorkStep.Media }
    val hasWorkLog = turn.timeline.any { it !is TurnWorkStep.Prose && it !is TurnWorkStep.Question } ||
        hasVisibleQuestions ||
        turn.thinkingBlocks.isNotEmpty() ||
        turn.activities.isNotEmpty() ||
        !activeDraft?.thinking.isNullOrBlank()
    val triggerLongPress: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onLongPressTurn(
            AssistantTurnMenuTarget(
                turnKey = turn.key,
                authorLabel = authorLabel,
                plainText = plainText,
                hasWorkLog = hasWorkLog,
                workLogExpanded = disclosure.openCalls.isNotEmpty(),
                chainCollapsed = disclosure.collapsed,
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
            AgentIconOrAvatar(
                tool = tool,
                defaultSize = 22.dp,
                avatarSize = 30.dp,
                phase = if (activeDraft?.active == true) "working" else "still",
            )
            Text(
                text = authorLabel,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (activeDraft?.active == true) AssistantHeaderProgress()
        }

        if (hasWorkLog) {
            AssistantTimeline(
                steps = steps,
                liveDraft = activeDraft,
                lastEventMs = effectiveLastEventMs,
                disclosure = disclosure,
                onDisclosureChange = onDisclosureChange,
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
                renderUnansweredQuestion = if (onSelectQuestionOption == null) null else { prompt ->
                    InteractiveQuestionCard(
                        prompt = prompt,
                        canSelect = true,
                        onSelectOption = { idx, opt ->
                            onSelectQuestionOption(idx, opt.label, turn.questions.size == 1 && !prompt.multiSelect)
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
                    onCopyCode = { code -> onCopyText(code, tr(R.string.docklet_code)) },
                )
            } else {
                MarkdownContent(
                    md = mergedMd,
                    textColor = MaterialTheme.colorScheme.onBackground,
                    onCopyCode = { code -> onCopyText(code, tr(R.string.docklet_code)) },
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
                onCopyCode = { code -> onCopyText(code, tr(R.string.docklet_code)) },
                workspaceCwd = workspaceCwd,
                onLinkClick = onLinkClick,
            )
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
                shareText = plainText,
                copyContentDescription = tr(R.string.docklet_copy_response),
                quoteContentDescription = tr(R.string.docklet_quote_reply),
                onCopy = { onCopyText(plainText, tr(R.string.docklet_response)) },
                onQuote = onQuote?.let { quote ->
                    { quote(authorLabel, summarizeExcerpt(plainText), turn.mediaParts.firstOrNull { !it.thumbnailB64.isNullOrBlank() }?.thumbnailB64) }
                },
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
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.hairline),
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
                Icon(
                    if (locked) Icons.Rounded.Check else Icons.Rounded.QuestionAnswer,
                    contentDescription = null,
                    tint = extras.success,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = prompt.header.ifBlank { tr(R.string.docklet_please_answer) },
                    style = MaterialTheme.typography.titleSmall,
                    color = extras.success,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (locked || canConfirm) {
                    Text(
                        if (locked) tr(R.string.docklet_answered) else tr(R.string.docklet_awaiting_confirmation),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                        color = if (isPicked) extras.successContainer else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f),
                        border = BorderStroke(
                            width = if (isPicked) 1.dp else 0.5.dp,
                            color = if (isPicked) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else extras.hairline,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (isPicked) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isPicked) {
                                    extras.onSuccessContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                },
                                modifier = Modifier.size(18.dp),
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
                                    color = if (isPicked) extras.onSuccessContainer else MaterialTheme.colorScheme.onSurface,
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
                    text = tr(R.string.docklet_long_press_an_option_or_question),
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
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("interactive_question_option_custom")
                        .clickable {
                            pickedCustom = true
                            selectedIdx = -1
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = if (customActive) extras.successContainer else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f),
                    border = BorderStroke(
                        width = if (customActive) 1.dp else 0.5.dp,
                        color = if (customActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else extras.hairline,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(17.dp), tint = extras.success)
                        Text(
                            text = tr(R.string.docklet_other_enter_your_own),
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
                                text = tr(R.string.docklet_enter_your_answer),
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
                            text = tr(R.string.docklet_submit_answer),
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
                stalled -> tr(R.string.docklet_the_model_is_responding_slowly_still)
                status.isNotBlank() -> status
                else -> tr(R.string.docklet_connecting_to_model)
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
private fun AssistantHeaderProgress() {
    CircularProgressIndicator(
        modifier = Modifier.size(14.dp).testTag("assistant_header_progress"),
        strokeWidth = 1.8.dp,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun StreamingAssistantTurn(
    tool: String,
    activeDraft: StreamingMessageState,
    onCopyText: (String, String) -> Unit,
) {
    val authorLabel = activeDraft.model?.takeIf { it.isNotBlank() }
        ?: LocalAgentIdentities.current?.getOrNull(LocalSessionAvatarKey.current, tool, LocalSessionAvatarFallbackKey.current)?.name
        ?: ToolVisuals.label(tool)
    // Render live tokens directly and immediately with ZERO artificial typewriter delay.
    val visibleText = remember(activeDraft.text) { sanitizeStreamingDraftText(activeDraft.text) }
    val liveThinking = remember(activeDraft.thinking) { activeDraft.thinking.trim() }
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
            AgentIconOrAvatar(tool = tool, defaultSize = 22.dp, avatarSize = 30.dp, phase = "working")
            Text(
                text = authorLabel,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )
            AssistantHeaderProgress()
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
                onCopyCode = { code -> onCopyText(code, tr(R.string.docklet_code)) },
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
        "model", "thinking" -> ActionIcons.ModelSettings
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
                        text = dialog.title.ifBlank { tr(R.string.docklet_interactive_selection) },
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
                        contentDescription = tr(R.string.docklet_close_dialog),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (dialog.searchable) {
                SidekickSearchField(
                    value = localQuery,
                    onValueChange = {
                        localQuery = it
                        onSearchChanged(it)
                    },
                    placeholder = tr(R.string.docklet_search_options),
                    clearContentDescription = tr(R.string.docklet_clear_search_2),
                    fieldTestTag = "interactive_dialog_search",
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
                        text = tr(R.string.docklet_no_matching_options_try_changing_or),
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
                            MaterialTheme.colorScheme.primaryContainer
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
                                                text = tr(R.string.docklet_current),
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
                    Text(tr(R.string.docklet_cancel_esc))
                }
                OutlinedButton(
                    onClick = onConfirmEnter,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(tr(R.string.docklet_press_enter_to_confirm))
                }
            }
        }
    }
}

internal data class UploadedPrompt(val body: String, val paths: List<String> = emptyList())

private val uploadReference = Regex("""@\.docklet/attachments/(?:[0-9a-fA-F]{12}|[0-9a-fA-F]{24})_[^/\\\p{Cntrl}]+""")

// Only the final paragraph generated by the composer is attachment metadata.
internal fun splitUploadedPrompt(raw: String): UploadedPrompt {
    if ("@.docklet/attachments/" !in raw) return UploadedPrompt(raw)
    val text = raw.replace("\r\n", "\n").trimEnd()
    val block = text.substringAfterLast("\n\n")
    val paths = block.lines().map { line ->
        if (!uploadReference.matches(line)) return UploadedPrompt(raw)
        line.drop(1)
    }
    return UploadedPrompt(text.dropLast(block.length).trimEnd(), paths.distinct())
}

@Composable
private fun UploadedFileRow(path: String) {
    val name = path.substringAfterLast('/').substringAfter('_')
    val image = inferMediaMime(name, "").startsWith("image/")
    val handler = LocalMarkdownLinkHandler.current ?: DefaultMarkdownLinkHandler
    val context = LocalContext.current
    Surface(
        modifier = Modifier.widthIn(max = 280.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.userBubbleBorder),
    ) {
        Row(
            Modifier.clickable(onClickLabel = tr(R.string.docklet_open_attachment)) {
                handler.open(context, android.net.Uri.encode(path, "/"))
            }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(if (image) AttachmentIcons.Image else DocumentIcon, null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (image) tr(R.string.docklet_image) else tr(R.string.docklet_attachment), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp))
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
    val upload = remember(rawUserText) { splitUploadedPrompt(quotedPrompt?.body ?: rawUserText) }
    val userPlainText = upload.body

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        mediaParts.forEach { media ->
            val original = upload.paths.firstOrNull { media.path == it || media.path.endsWith("/$it") }
            if (original != null && media.mediaId in mediaDownloadErrors && media.mediaId !in fetchedMediaPaths) {
                UploadedFileRow(original)
                return@forEach
            }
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
        upload.paths.forEach { path ->
            if (mediaParts.none { it.path == path || it.path.endsWith("/$path") }) UploadedFileRow(path)
        }
        if (quotedPrompt != null || userPlainText.isNotEmpty()) {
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
                    val visibleText = userPlainText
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
    shareText: String,
    copyContentDescription: String,
    quoteContentDescription: String,
    onCopy: () -> Unit,
    onQuote: (() -> Unit)?,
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
            icon = if (copiedRecently) Icons.Rounded.Check else ActionIcons.Copy,
            label = if (copiedRecently) tr(R.string.docklet_copied) else tr(R.string.docklet_copy),
            contentDescription = copyContentDescription,
            highlighted = copiedRecently,
            onClick = {
                onCopy()
                copiedRecently = true
            },
        )
        if (onQuote != null) MessageActionItem(
            icon = ActionIcons.Quote,
            label = tr(R.string.docklet_quote_3),
            contentDescription = quoteContentDescription,
            highlighted = false,
            onClick = onQuote,
        )
        val context = androidx.compose.ui.platform.LocalContext.current
        val notifyUser = rememberSessionNotice()
        MessageActionItem(
            icon = ActionIcons.Share, label = tr(R.string.docklet_share), contentDescription = tr(R.string.docklet_share_response), highlighted = false,
            onClick = {
                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, shareText)
                }
                runCatching { context.startActivity(android.content.Intent.createChooser(intent, tr(R.string.docklet_share_response))) }
                    .onFailure { notifyUser(tr(R.string.docklet_could_not_share_copy_and_send)) }
            },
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
    var preview by remember(quote) { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = tr(R.string.docklet_view_quoted_message)) {
                if (onJumpToSource?.invoke() != true) preview = true
            }
            .height(IntrinsicSize.Min)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(accent.copy(alpha = 0.7f), RoundedCornerShape(2.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(ActionIcons.Quote, null, Modifier.size(14.dp), tint = accent)
                Text(quote.author, style = MaterialTheme.typography.labelMedium, color = accent,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (quote.excerpt.isNotEmpty()) {
                Text(quote.excerpt, style = MaterialTheme.typography.bodySmall,
                    color = extras.onUserBubble.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (preview) QuotePreviewDialog(quote.author, quote.excerpt) { preview = false }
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
        ChatItem.Live -> emptyList()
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
        .replace(EXCERPT_CODE_BLOCK_REGEX, tr(R.string.docklet_code_block))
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
                text = if (isStreaming) tr(R.string.docklet_thinking) else tr(R.string.docklet_thinking_process),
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
    val quotePrefix = tr(R.string.docklet_aside_btw)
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
    val boldPrefix = tr(R.string.docklet_aside_btw_2)
    if (trimmed.startsWith(boldPrefix)) {
        return "" to trimmed.removePrefix(boldPrefix).trim()
    }
    val plainPrefix = tr(R.string.docklet_aside_btw_3)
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
                    imageVector = ActionIcons.Aside,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = tr(R.string.docklet_aside_btw_excluded_from_main_context),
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

private fun turnMediaIds(turn: ChatTurn): List<String> = when (turn) {
    is ChatTurn.User -> turn.mediaParts.map { it.mediaId }
    is ChatTurn.Assistant -> turn.mediaParts.map { it.mediaId }
    is ChatTurn.SystemEvent -> emptyList()
}

@Composable
private fun SystemEventDividerRow(turn: ChatTurn.SystemEvent, showCompactionProgress: Boolean) {
    if (turn.kind == "compact_started" && !showCompactionProgress) {
        Text(
            text = tr(R.string.docklet_compaction_result_not_confirmed),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        return
    }
    if (turn.isError) {
        val colors = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("system_event_row_${turn.kind}"),
            shape = RoundedCornerShape(12.dp),
            color = colors.errorContainer.copy(alpha = 0.32f),
            border = BorderStroke(0.5.dp, colors.error.copy(alpha = 0.4f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = colors.error)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(turn.title, style = MaterialTheme.typography.labelMedium, color = colors.error)
                    if (turn.detail.isNotBlank()) {
                        Text(turn.detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        return
    }
    val isPending = turn.kind == "compact_started"
    val borderColor = if (isPending) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        else SidekickThemeExtras.colors.hairline
    val contentColor = if (isPending) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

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
            color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                        color = MaterialTheme.colorScheme.onSurface,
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

@Composable
private fun TraceOutputFrame(draft: StreamingMessageState) {
    val timing = draft.timing ?: return
    LaunchedEffect(timing) {
        androidx.compose.runtime.withFrameNanos {
            timing.frameDelay(android.os.SystemClock.elapsedRealtime())?.let { delay ->
                ChatTrace.i("output.frame", "waitMs=${timing.waitMs} frameMs=$delay totalMs=${timing.waitMs + delay}")
            }
        }
    }
}
