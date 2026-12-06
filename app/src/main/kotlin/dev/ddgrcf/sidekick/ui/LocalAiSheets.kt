package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import android.widget.Toast
import java.net.URLDecoder
import java.net.URLEncoder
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

private const val SESSION_REF_SCHEME = "sidekick://session/"
private const val SESSION_REF_LABEL_QUERY = "?label="

/** The title the briefing text, the citations and the jump buttons show for a session. */
private fun sessionLabel(s: SessionEntity, aiTitlesByKey: Map<String, String>): String =
    s.convId?.let { aiTitlesByKey[it] }
        ?: aiTitlesByKey[s.sid]
        ?: s.title?.takeIf { it.isNotBlank() }
        ?: s.sid

/** What a `sidekick://session/…` citation asks for: a session id, a title, or both. */
private data class SessionRef(val sid: String, val label: String)

private fun parseSessionRef(url: String): SessionRef? {
    if (!url.startsWith(SESSION_REF_SCHEME)) return null
    val rest = url.removePrefix(SESSION_REF_SCHEME)
    val q = rest.indexOf(SESSION_REF_LABEL_QUERY)
    if (q < 0) return SessionRef(rest, "")
    return SessionRef(
        sid = rest.substring(0, q),
        label = runCatching {
            URLDecoder.decode(rest.substring(q + SESSION_REF_LABEL_QUERY.length), "UTF-8")
        }.getOrDefault(""),
    )
}

/**
 * Resolves a citation against the session list as it is *now*, not as it was when the text was
 * rendered: a sid that no longer exists falls back to the title, and a title that fits several
 * sessions returns all of them so the caller can ask instead of guessing.
 */
private fun resolveSessionRef(
    ref: SessionRef,
    sessions: List<SessionEntity>,
    aiTitlesByKey: Map<String, String>,
): List<SessionEntity> {
    if (ref.sid.isNotBlank()) {
        sessions.firstOrNull { it.sid == ref.sid || it.convId == ref.sid }?.let { return listOf(it) }
    }
    if (ref.label.isBlank()) return emptyList()
    val want = ref.label.trim().lowercase()
    val exact = sessions.filter { sessionLabel(it, aiTitlesByKey).lowercase() == want }
    if (exact.isNotEmpty()) return exact
    return sessions.filter {
        val label = sessionLabel(it, aiTitlesByKey).lowercase()
        label.contains(want) || want.contains(label)
    }
}

/**
 * Turns every citation the model can plausibly write into a link that opens the session.
 *
 * The model writes the title with or without brackets, in half-width or full-width brackets,
 * copies a sid, or cites the `[n]` row number of the briefing snapshot, so all of those are
 * recognised here instead of trusting the prompt. A title shared by two sessions becomes a
 * label-only link: the tap resolves against the live list and asks which one, because a jump to
 * the wrong session would land the user, and a queued message, in the wrong conversation.
 *
 * [ordered] is the briefing's own row order, which is what `[n]` refers to.
 */
internal fun linkifySessionRefs(
    md: String,
    sessions: List<SessionEntity>,
    aiTitlesByKey: Map<String, String>,
    ordered: List<SessionEntity> = emptyList(),
): String {
    if (sessions.isEmpty()) return md
    // A short sid would match ordinary words and numbers in the prose, and a one-character title
    // would match half of it. Inside brackets either is unambiguous, so both are allowed there.
    val linkable = sessions.filter { it.sid.length >= 6 }
    val labels = sessions
        .map { sessionLabel(it, aiTitlesByKey) }
        .filter { it.length >= 4 }
        .distinct()
        .sortedByDescending { it.length }
    val byLabel = sessions.groupBy { sessionLabel(it, aiTitlesByKey).lowercase() }
    val bySid = linkable.associateBy { it.sid }
    val byAnySid = sessions.associateBy { it.sid }
    val byNumber = ordered.mapIndexed { i, s -> (i + 1).toString() to s }.toMap()

    // Links are parked behind placeholders so a later pass cannot rewrite a link it just made.
    val links = ArrayList<String>()
    fun link(sess: SessionEntity?, label: String): String {
        if (label.any { it == '[' || it == ']' || it == ')' || it == '(' }) return label
        val url = if (sess != null) {
            "$SESSION_REF_SCHEME${sess.sid}"
        } else {
            // java.net, not android.net.Uri: this runs in plain JVM unit tests too.
            "$SESSION_REF_SCHEME$SESSION_REF_LABEL_QUERY${URLEncoder.encode(label, "UTF-8")}"
        }
        links += "[$label]($url)"
        return "\u0000${links.size - 1}\u0000"
    }

    val sidAlternatives = linkable.joinToString("|") { Regex.escape(it.sid) }
    val citation = if (sidAlternatives.isEmpty()) {
        Regex("[\\[【「《]([^\\[\\]】」》\\n]{1,60})[\\]】」》]")
    } else {
        Regex("[\\[【「《]([^\\[\\]】」》\\n]{1,60})[\\]】」》]|($sidAlternatives)")
    }
    var out = citation.replace(md) { m ->
        val bracketed = m.groupValues[1].trim()
        val sess = when {
            m.groupValues.size > 2 && m.groupValues[2].isNotEmpty() -> bySid[m.groupValues[2]]
            // A bracketed sid is the model quoting the session id instead of its title.
            byAnySid[bracketed] != null -> byAnySid[bracketed]
            // "[n]" is the row number of the briefing snapshot.
            byNumber[bracketed] != null -> byNumber[bracketed]
            else -> byLabel[bracketed.lowercase()]?.singleOrNull()
        }
        if (sess != null) {
            link(sess, sessionLabel(sess, aiTitlesByKey))
        } else {
            // Ambiguous or unknown: keep the text, but make it tappable so the tap can ask.
            val matches = byLabel[bracketed.lowercase()]
            if (matches != null && matches.size > 1) link(null, bracketed) else m.value
        }
    }
    if (labels.isNotEmpty()) {
        out = Regex("(" + labels.joinToString("|") { Regex.escape(it) } + ")").replace(out) { m ->
            val matches = byLabel[m.groupValues[1].lowercase()].orEmpty()
            when (matches.size) {
                1 -> link(matches[0], m.groupValues[1])
                0 -> m.value
                else -> link(null, m.groupValues[1])
            }
        }
    }
    return Regex("\u0000(\\d+)\u0000").replace(out) { m -> links[m.groupValues[1].toInt()] }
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

    // Citations resolve against the bridge's own session list, not the briefing state: the state
    // carries a different list on every emission while a briefing streams, and a citation that
    // flips between link and plain text on each repaint is worse than no link.
    val refSessions = allSessions.ifEmpty { state.sessions }
    val context = LocalContext.current
    val linkHandler = LocalMarkdownLinkHandler.current ?: DefaultMarkdownLinkHandler
    var pendingChoice by remember { mutableStateOf<List<SessionEntity>>(emptyList()) }

    // A citation in the briefing text or in a follow-up answer opens the session it names. The
    // lookup happens on the tap, against the list as it is now, and anything that is not a session
    // citation is handed to the system: the link listener overrides the default for every link, so
    // swallowing http(s) here would make ordinary links in the briefing dead.
    val openSessionRef: (String) -> Unit = { url ->
        val ref = parseSessionRef(url)
        if (ref == null) {
            // `file://` and other non-browsable schemes must not reach Compose's default handler:
            // it builds a raw system Intent and a `file://` target throws FileUriExposedException.
            linkHandler.open(context, url)
        } else {
            val matches = resolveSessionRef(ref, refSessions, aiTitlesByKey)
            when {
                matches.size == 1 -> {
                    onDismiss()
                    onOpenSession(matches[0])
                }
                matches.isEmpty() -> Toast.makeText(context, "未找到会话 ${ref.label.ifBlank { ref.sid }}", Toast.LENGTH_SHORT).show()
                else -> pendingChoice = matches
            }
        }
    }
    val briefingMarkdown = remember(state.markdown, refSessions, aiTitlesByKey, state.sessions) {
        linkifySessionRefs(state.markdown, refSessions, aiTitlesByKey, ordered = state.sessions)
    }

    if (pendingChoice.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingChoice = emptyList() },
            title = { Text("选择会话") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    pendingChoice.take(6).forEach { sess ->
                        TextButton(
                            onClick = {
                                pendingChoice = emptyList()
                                onDismiss()
                                onOpenSession(sess)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = sessionLabel(sess, aiTitlesByKey),
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingChoice = emptyList() }) { Text("取消") }
            },
        )
    }

    // Follow the stream only while the user has not taken over. Any drag stops following, so a
    // scroll gesture is never yanked back to the end.
    var followStream by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) followStream = false
        }
    }
    // Control comes back only when the stream ends. Recovering on "reached the end" fought the
    // growing text: a short drag flipped between the user's position and the bottom.
    LaunchedEffect(state.streaming, newestTurn?.running) {
        if (!state.streaming && newestTurn?.running != true) followStream = true
    }

    // The growing block is one list item, so scrolling to the anchor item after it is what keeps
    // the newest words in view.
    LaunchedEffect(state.markdown.length, newestTurn?.answerMarkdown?.length, newestTurn?.toolLogs?.size) {
        if (!state.streaming && newestTurn?.running != true) return@LaunchedEffect
        if (!followStream) return@LaunchedEffect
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
                        if (state.workingCount > 0) add("${state.workingCount} 工作中")
                        if (state.idleCount > 0) add("${state.idleCount} 空闲")
                        if (state.backendUsed.isNotBlank()) add(state.backendUsed.uppercase())
                        if (state.speedCharsPerSec > 0f) add("${state.speedCharsPerSec.toInt()} 字/s")
                    }.joinToString(" · ")
                    if (counts.isNotBlank()) {
                        Text(
                            text = counts,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (state.approvalCount + state.inputCount > 0) {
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
                if (state.loadingModel || state.updatingIncremental || (state.streaming && state.markdown.isBlank())) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Text(
                                text = when {
                                    state.loadingModel -> "正在加载端侧模型并汇总 ${state.sessionCount} 个会话…"
                                    state.updatingIncremental -> "正在基于历史简报增量更新…"
                                    else -> "模型已就绪，正在读取工作站上下文等待首字…"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (state.cachedUsed && !state.streaming) {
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
                                    text = if (state.hasPendingUpdates) {
                                        "已载入历史简报$timeSuffix · 检测到工作站变动"
                                    } else {
                                        "已载入历史简报$timeSuffix · 暂无新变动"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                if (state.hasPendingUpdates) {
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
                            md = briefingMarkdown,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = { code -> clipboard.setText(AnnotatedString(code)) },
                            selectionEnabled = !state.streaming,
                            onLinkClick = openSessionRef,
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
                                            onDismiss()
                                            onOpenSession(sess)
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        ToolIcon(tool = sess.tool, size = 14.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            // The briefing text still numbers its rows so the
                                            // model can cite "[n]"; the jump buttons stay clean
                                            // and keep the same order.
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
                                md = remember(turn.answerMarkdown, refSessions, aiTitlesByKey, state.sessions) {
                                    linkifySessionRefs(turn.answerMarkdown, refSessions, aiTitlesByKey, ordered = state.sessions)
                                },
                                textColor = MaterialTheme.colorScheme.onSurface,
                                onCopyCode = { code -> clipboard.setText(AnnotatedString(code)) },
                                selectionEnabled = !turn.running,
                                onLinkClick = openSessionRef,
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
                onClick = { onAskFollowUp(chipLabel) },
                label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = queryText,
            onValueChange = { queryText = it },
            placeholder = { Text("追问细节（如：哪个会话报错 / 改了哪些文件）", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(
                onSend = {
                    val q = queryText.trim()
                    if (q.isNotEmpty() && !anyBusy) {
                        queryText = ""
                        onAskFollowUp(q)
                    }
                },
            ),
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = {
                val q = queryText.trim()
                if (q.isNotEmpty() && !anyBusy) {
                    queryText = ""
                    onAskFollowUp(q)
                }
            },
            enabled = queryText.isNotBlank() && !anyBusy,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送追问")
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
                    onClick = { onDismissSend(req.id) },
                    enabled = sendingPendingId != req.id,
                ) {
                    Text("取消")
                }
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = { onConfirmSend(req.id) },
                    enabled = sendingPendingId != req.id,
                ) {
                    Text(if (sendingPendingId == req.id) "发送中…" else "发送")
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
                text = "支持在手机离线运行 ${LocalModelCatalog.specs.joinToString("、") { it.displayName }}，请前往设置直接从 HuggingFace（或 HF-Mirror 镜像）断点续传下载。",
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
