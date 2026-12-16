package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import kotlinx.coroutines.delay

/**
 * Interleaved assistant turn: prose, reasoning and tool activity rendered strictly in the order
 * the agent produced them.
 *
 * Why a timeline instead of one collapsible card: aggregating every tool call into a single block
 * above all prose (the previous layout) erased the relationship between what the agent said and
 * what it ran, so a reader could not tell whether a sentence summarised the command above it or
 * introduced the one below. Claude, ChatGPT, Cursor and Devin all render this as a timeline for
 * the same reason. The seven tool kinds come from `classifyToolKind`, which already normalises
 * every agent's tool names, so this file never needs to know which agent it is drawing.
 */

/** Output taller than head+tail is trimmed, and the reader is told exactly how many lines went. */
private const val OUTPUT_HEAD_LINES = 3
private const val OUTPUT_TAIL_LINES = 4
private const val OUTPUT_EXPANDED_CHARS = 24_000

/** A silent running step past this window is surfaced as stalled rather than "still working". */
private const val STALL_WARN_MS = 75_000L

// A live edit may emit a large diff just before completion. Keep the summary
// in place and let explicit disclosure persist across status changes.
private val TranslatedToolActivity.autoExpandDetails: Boolean
    get() = isRunning && kind != ToolActivityKind.EDIT

@Composable
internal fun AssistantTimeline(
    attachmentTargets: Map<String, String> = emptyMap(),
    steps: List<TurnWorkStep>,
    liveDraft: StreamingMessageState?,
    lastEventMs: Long,
    collapseAllSignal: Int,
    turnWorkLogCommand: Pair<Int, Boolean>? = null,
    onChainCollapsedChange: (Boolean) -> Unit = {},
    onCopyText: (String, String) -> Unit,
    onLongPress: (expanded: Boolean, chainCollapsed: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    answeredByDock: Boolean = false,
    renderUnansweredQuestion: (@Composable (ChatQuestionPrompt) -> Unit)? = null,
    renderMedia: (@Composable (UiPart.Media) -> Unit)? = null,
) {
    // Two independent disclosure sets: reasoning and commands each remember their own expanded
    // rows, so collapsing the work log never silently opens a thinking block (and vice versa).
    // Nothing starts expanded; a running step shows its own live state without the reader having
    // to expand anything.
    val thinkingExpanded = remember { mutableStateMapOf<String, Boolean>() }
    val activityExpanded = remember { mutableStateMapOf<String, Boolean>() }
    val questionExpanded = remember { mutableStateMapOf<String, Boolean>() }
    var chainCollapsed by remember { mutableStateOf(false) }
    var lastCommandSeq by remember { mutableIntStateOf(0) }

    fun isCollapsibleWorkStep(step: TurnWorkStep): Boolean =
        step is TurnWorkStep.Thinking ||
            step is TurnWorkStep.Activity ||
            (step is TurnWorkStep.Question && step.prompt.answered)

    fun collapseAllRows() {
        thinkingExpanded.clear()
        questionExpanded.clear()
        // Explicitly store `false` so running activities do not fall back to `?: activity.isRunning`.
        steps.forEach { step ->
            if (step is TurnWorkStep.Activity) {
                activityExpanded[step.activity.callId] = false
            }
        }
        if (steps.any(::isCollapsibleWorkStep)) {
            chainCollapsed = true
            onChainCollapsedChange(true)
        }
    }

    fun expandAllRows() {
        chainCollapsed = false
        onChainCollapsedChange(false)
        steps.forEach { step ->
            if (step is TurnWorkStep.Activity) {
                activityExpanded[step.activity.callId] = true
            }
        }
    }

    LaunchedEffect(collapseAllSignal) {
        if (collapseAllSignal > 0) {
            collapseAllRows()
        }
    }
    LaunchedEffect(turnWorkLogCommand) {
        val cmd = turnWorkLogCommand ?: return@LaunchedEffect
        if (cmd.first != lastCommandSeq) {
            lastCommandSeq = cmd.first
            if (cmd.second) expandAllRows() else collapseAllRows()
        }
    }

    val anyActivityExpanded = steps.any {
        it is TurnWorkStep.Activity && (activityExpanded[it.activity.callId] ?: it.activity.autoExpandDetails)
    }
    val firstCollapsibleIdx = remember(steps) { steps.indexOfFirst(::isCollapsibleWorkStep) }
    val collapsedSummary = remember(steps) {
        val thinkingCount = steps.count { it is TurnWorkStep.Thinking }
        val activities = steps.mapNotNull { (it as? TurnWorkStep.Activity)?.activity }
        summarizeTurnWorkLog(thinkingCount, activities)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        steps.forEachIndexed { index, step ->
            if (chainCollapsed && isCollapsibleWorkStep(step)) {
                if (index == firstCollapsibleIdx) {
                    CollapsedWorkChainSummaryRow(
                        summary = collapsedSummary,
                        onExpand = {
                            chainCollapsed = false
                            onChainCollapsedChange(false)
                        },
                        onLongPress = { onLongPress(false, true) },
                    )
                }
                return@forEachIndexed
            }
            when (step) {
                is TurnWorkStep.Prose -> MarkdownContent(
                    md = step.text,
                    attachmentTargets = attachmentTargets,
                    textColor = MaterialTheme.colorScheme.onBackground,
                    onCopyCode = { code -> onCopyText(code, "代码") },
                )
                is TurnWorkStep.Note -> Text(
                    text = step.text,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is TurnWorkStep.Thinking -> ThinkingRow(
                    text = step.text,
                    isStreaming = false,
                    expanded = thinkingExpanded["think-$index"] == true,
                    onToggleExpanded = {
                        thinkingExpanded["think-$index"] = thinkingExpanded["think-$index"] != true
                    },
                    onLongPress = { onLongPress(anyActivityExpanded, false) },
                )
                is TurnWorkStep.Activity -> ToolActivityRow(
                    activity = step.activity,
                    expandedOverride = activityExpanded[step.activity.callId],
                    onToggleExpanded = { next ->
                        activityExpanded[step.activity.callId] = next
                    },
                    lastEventMs = lastEventMs,
                    onCopyText = onCopyText,
                    onLongPress = {
                        // Report live timeline expansion state so the menu matches what is visible.
                        onLongPress(anyActivityExpanded, false)
                    },
                )
                is TurnWorkStep.Question -> {
                    val prompt = step.prompt
                    when {
                        !prompt.answered && answeredByDock -> Unit
                        prompt.answered -> AnsweredQuestionRow(
                            prompt = prompt,
                            expanded = questionExpanded["q-$index"] == true,
                            onCopyText = onCopyText,
                            onToggleExpanded = {
                                questionExpanded["q-$index"] = questionExpanded["q-$index"] != true
                            },
                        )
                        else -> renderUnansweredQuestion?.invoke(prompt)
                    }
                }
                is TurnWorkStep.Media -> renderMedia?.invoke(step.media)
            }
        }
        // Live reasoning and live prose belong to the same timeline, appended after the steps
        // already committed, so a turn in progress never renders as an empty header.
        val liveThinking = liveDraft?.thinking?.trim().orEmpty()
        if (liveThinking.isNotEmpty()) {
            ThinkingRow(
                text = liveThinking,
                isStreaming = liveDraft?.active == true,
                expanded = thinkingExpanded["think-live"] == true,
                onToggleExpanded = {
                    thinkingExpanded["think-live"] = thinkingExpanded["think-live"] != true
                },
                onLongPress = { onLongPress(anyActivityExpanded, false) },
            )
        }
        val hasRunningStep = steps.any { it is TurnWorkStep.Activity && it.activity.isRunning }
        val liveStatusLabel = liveDraft?.status?.trim().orEmpty()
        if (liveDraft?.active == true && liveThinking.isEmpty() && (liveStatusLabel.isNotBlank() || !hasRunningStep || chainCollapsed)) {
            LiveTurnStatusRow(label = liveStatusLabel.ifEmpty { "正在处理…" })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CollapsedWorkChainSummaryRow(
    summary: String,
    onExpand: () -> Unit,
    onLongPress: () -> Unit,
) {
    val view = LocalView.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timeline_collapsed_summary")
            .combinedClickable(
                onClick = {
                    SidekickHaptics.tick(view)
                    onExpand()
                },
                onLongClick = {
                    SidekickHaptics.heavy(view)
                    onLongPress()
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LiveTurnStatusRow(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag("timeline_live_status_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(12.dp),
            strokeWidth = 1.6.dp,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * One tool step: verb, target, diff stat and duration on a single line, with output hanging
 * beneath it behind a gutter. Output is never silently truncated.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToolActivityRow(
    activity: TranslatedToolActivity,
    expandedOverride: Boolean?,
    onToggleExpanded: (Boolean) -> Unit,
    lastEventMs: Long,
    onCopyText: (String, String) -> Unit,
    onLongPress: (expanded: Boolean) -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    // Collapsed by default (B): one line per step until the reader opens it. A running step keeps
    // its command line visible so the live command is legible without an extra tap.
    val rowExpanded = expandedOverride ?: activity.autoExpandDetails
    var outputExpanded by remember(activity.callId, rowExpanded) { mutableStateOf(rowExpanded) }
    var diffExpanded by remember(activity.callId, rowExpanded) { mutableStateOf(rowExpanded) }
    var pulseNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activity.isRunning, activity.startedMs) {
        if (activity.isRunning) {
            while (true) {
                pulseNowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }
    val durationText = when {
        activity.isRunning && activity.startedMs > 0 ->
            formatPulseDuration(pulseNowMs - activity.startedMs)
        !activity.isRunning && activity.startedMs > 0 && activity.endedMs > activity.startedMs ->
            (activity.endedMs - activity.startedMs).takeIf { it >= 1000 }?.let(::formatPulseDuration)
        else -> null
    }
    val silentMs = if (activity.isRunning && lastEventMs > 0) pulseNowMs - lastEventMs else 0L
    val stalled = silentMs > STALL_WARN_MS

    val canDisclose = activity.detailOutput.isNotBlank() || activity.detailDiff.isNotBlank()
    Column(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .testTag("timeline_tool_row")
                .combinedClickable(
                    onClick = {
                        if (canDisclose) {
                            SidekickHaptics.tick(view)
                            onToggleExpanded(!rowExpanded)
                        }
                    },
                    onLongClick = {
                        SidekickHaptics.heavy(view)
                        onLongPress(rowExpanded)
                    },
                )
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                activity.isRunning -> CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 1.8.dp,
                    color = if (stalled) extras.warning else MaterialTheme.colorScheme.primary,
                )
                activity.isError -> Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(13.dp),
                )
                else -> Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = extras.success,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = activity.verb,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (activity.isError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                maxLines = 1,
            )
            if (activity.target.isNotBlank()) {
                Text(
                    text = activity.target,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            DiffStatText(added = activity.addedLines, removed = activity.removedLines)
            if (canDisclose) {
                Icon(
                    imageVector = if (rowExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (rowExpanded) "收起命令输出" else "展开命令输出",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp),
                )
            }
            if (durationText != null) {
                Text(
                    text = durationText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                    ),
                    color = if (activity.isRunning) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    },
                    maxLines = 1,
                )
            }
        }

        if (rowExpanded && activity.detailOutput.isNotBlank()) {
            GutteredOutput(
                output = activity.detailOutput,
                isError = activity.isError,
                expanded = outputExpanded,
                onToggleExpanded = { outputExpanded = !outputExpanded },
                modifier = Modifier.padding(start = 21.dp, top = 3.dp),
            )
        }

        if (rowExpanded && activity.detailDiff.isNotBlank()) {
            DiffDisclosure(
                diff = activity.detailDiff,
                expanded = diffExpanded,
                onToggleExpanded = { diffExpanded = !diffExpanded },
                onCopyText = onCopyText,
                modifier = Modifier.padding(start = 21.dp, top = 3.dp),
            )
        }

        if (rowExpanded && activity.detailInput.isNotBlank() && activity.detailDiff.isBlank() && !outputExpanded) {
            // Commands that produced no output still need their invocation visible, otherwise a
            // failed run shows a verb and a target with no explanation of what it actually ran.
            SelectionContainer(modifier = Modifier.padding(start = 21.dp, top = 3.dp)) {
                Text(
                    text = if (activity.kind == ToolActivityKind.COMMAND) {
                        "$ ${activity.detailInput.take(240)}"
                    } else {
                        activity.detailInput.take(240)
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Tool output behind a left gutter. Head+tail by default so the failing line or the summary stays
 * visible, plus an explicit count of what was withheld instead of a silent cut.
 */
@Composable
private fun GutteredOutput(
    output: String,
    isError: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lines = remember(output) { output.lines().filter { it.isNotBlank() } }
    if (lines.isEmpty()) return

    val collapsible = lines.size > OUTPUT_HEAD_LINES + OUTPUT_TAIL_LINES + 1
    val hiddenCount = if (collapsible && !expanded) {
        lines.size - OUTPUT_HEAD_LINES - OUTPUT_TAIL_LINES
    } else {
        0
    }
    val body = when {
        expanded -> output.take(OUTPUT_EXPANDED_CHARS)
        collapsible -> (lines.take(OUTPUT_HEAD_LINES) + lines.takeLast(OUTPUT_TAIL_LINES)).joinToString("\n")
        else -> lines.joinToString("\n")
    }

    Row(modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(1.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            SelectionContainer(modifier = Modifier.testTag("timeline_tool_output")) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    ),
                    color = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            if (collapsible || expanded) {
                val view = LocalView.current
                Text(
                    text = if (expanded) "收起输出" else "… 还有 $hiddenCount 行",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontStyle = FontStyle.Italic,
                        fontSize = 11.5.sp,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clickable {
                            SidekickHaptics.tick(view)
                            onToggleExpanded()
                        },
                )
            }
        }
    }
}

@Composable
private fun DiffDisclosure(
    diff: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onCopyText: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Column(modifier = modifier) {
        Text(
            text = if (expanded) "收起 diff" else "查看 diff",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clickable {
                    SidekickHaptics.tick(view)
                    onToggleExpanded()
                }
                .padding(vertical = 2.dp),
        )
        if (expanded) {
            val parsed = remember(diff) { parseSinglePatchSnippet(diff) }
            DiffCodeBlock(
                lines = parsed,
                maxLines = 80,
                framed = false,
                onCopyDiff = { onCopyText(diff, "Diff") },
                onOpenFullscreen = null,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThinkingRow(
    text: String,
    isStreaming: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onLongPress: () -> Unit,
) {
    val view = LocalView.current
    val clean = remember(text) { text.trim() }
    if (clean.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .testTag("timeline_thinking_row")
                .combinedClickable(
                    onClick = {
                        SidekickHaptics.tick(view)
                        onToggleExpanded()
                    },
                    onLongClick = {
                        SidekickHaptics.heavy(view)
                        onLongPress()
                    },
                )
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isStreaming) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.6.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                            RoundedCornerShape(3.dp),
                        ),
                )
            }
            Text(
                text = if (isStreaming) "正在思考" else "思考过程",
                style = MaterialTheme.typography.labelMedium,
                color = if (isStreaming) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0f),
                modifier = Modifier.size(0.dp),
            )
        }
        if (expanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .testTag("timeline_thinking_body")
                    .padding(start = 2.dp, top = 2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(1.dp)),
                )
                Spacer(Modifier.width(10.dp))
                SelectionContainer {
                    Text(
                        text = if (clean.length > 4000) clean.takeLast(4000) else clean,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnsweredQuestionRow(
    prompt: ChatQuestionPrompt,
    expanded: Boolean,
    onCopyText: (String, String) -> Unit,
    onToggleExpanded: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    val topic = prompt.header.ifBlank { prompt.question }
    fun picked(label: String) = prompt.selectedAnswers?.contains(label)
        ?: (!prompt.cancelled && prompt.answerSummary.contains(label, ignoreCase = true))
    val compactSummary = remember(prompt.answerSummary) {
        prompt.answerSummary
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("answered_question_row"),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        SidekickHaptics.tick(view)
                        onToggleExpanded()
                    }
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = extras.success,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = buildString {
                        append(if (prompt.cancelled) "已取消" else "已回答")
                        if (topic.isNotBlank()) append(" · ").append(topic)
                        if (!prompt.cancelled && compactSummary.isNotBlank()) append(" → ").append(compactSummary)
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起问题详情" else "展开问题详情",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (expanded) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (prompt.question.isNotBlank()) {
                        MarkdownContent(
                            md = prompt.question,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = { code -> onCopyText(code, "代码") },
                        )
                    }
                    prompt.options.forEach { opt ->
                        val picked = picked(opt.label)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (picked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = if (picked) 1.dp else 0.5.dp,
                                color = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = opt.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (picked) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                if (picked) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = extras.success,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (!prompt.cancelled && prompt.answerSummary.isNotBlank() &&
                        prompt.options.none { picked(it.label) }
                    ) {
                        Text(
                            text = "回答：${prompt.answerSummary}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
