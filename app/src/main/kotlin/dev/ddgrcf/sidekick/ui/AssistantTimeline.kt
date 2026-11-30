package dev.ddgrcf.sidekick.ui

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

@Composable
internal fun AssistantTimeline(
    steps: List<TurnWorkStep>,
    liveDraft: StreamingMessageState?,
    lastEventMs: Long,
    collapseAllSignal: Int,
    onCopyText: (String, String) -> Unit,
    onLongPress: (expanded: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val expandedOverrides = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(collapseAllSignal) {
        if (collapseAllSignal > 0) expandedOverrides.clear()
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        steps.forEachIndexed { index, step ->
            when (step) {
                is TurnWorkStep.Prose -> MarkdownContent(
                    md = step.text,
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
                    expanded = expandedOverrides["think-$index"] == true,
                    onToggleExpanded = { expandedOverrides["think-$index"] = expandedOverrides["think-$index"] != true },
                )
                is TurnWorkStep.Activity -> ToolActivityRow(
                    activity = step.activity,
                    expandedOverride = expandedOverrides[step.activity.callId],
                    onToggleExpanded = { next ->
                        expandedOverrides[step.activity.callId] = next
                    },
                    lastEventMs = lastEventMs,
                    onCopyText = onCopyText,
                    onLongPress = {
                        onLongPress(expandedOverrides.values.any { it })
                    },
                )
            }
        }
        // Live reasoning and live prose belong to the same timeline, appended after the steps
        // already committed, so a turn in progress never renders as an empty header.
        val liveThinking = liveDraft?.thinking?.trim().orEmpty()
        if (liveThinking.isNotEmpty()) {
            ThinkingRow(
                text = liveThinking,
                isStreaming = liveDraft?.active == true,
                expanded = expandedOverrides["think-live"] == true,
                onToggleExpanded = { expandedOverrides["think-live"] = expandedOverrides["think-live"] != true },
            )
        }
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
    var outputExpanded by remember { mutableStateOf(false) }
    var diffExpanded by remember(activity.callId) { mutableStateOf(false) }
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timeline_tool_row")
            .combinedClickable(onClick = {}, onLongClick = { onLongPress(expandedOverride == true) }),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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

        if (activity.detailOutput.isNotBlank()) {
            GutteredOutput(
                output = activity.detailOutput,
                isError = activity.isError,
                expanded = outputExpanded,
                onToggleExpanded = { outputExpanded = !outputExpanded },
                modifier = Modifier.padding(start = 21.dp, top = 3.dp),
            )
        }

        if (activity.detailDiff.isNotBlank()) {
            DiffDisclosure(
                diff = activity.detailDiff,
                expanded = diffExpanded,
                onToggleExpanded = { diffExpanded = !diffExpanded },
                onCopyText = onCopyText,
                modifier = Modifier.padding(start = 21.dp, top = 3.dp),
            )
        }

        if (activity.detailInput.isNotBlank() && activity.detailDiff.isBlank() && !outputExpanded) {
            // Commands that produced no output still need their invocation visible, otherwise a
            // failed run shows a verb and a target with no explanation of what it actually ran.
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
                modifier = Modifier.padding(start = 21.dp, top = 3.dp),
            )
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
            SelectionContainer {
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
                Text(
                    text = if (expanded) "收起输出" else "… 还有 $hiddenCount 行",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontStyle = FontStyle.Italic,
                        fontSize = 11.5.sp,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clickable(onClick = onToggleExpanded),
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
    Column(modifier = modifier) {
        Text(
            text = if (expanded) "收起 diff" else "查看 diff",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clickable(onClick = onToggleExpanded)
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

@Composable
private fun ThinkingRow(
    text: String,
    isStreaming: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    val clean = remember(text) { text.trim() }
    if (clean.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpanded)
                .testTag("timeline_thinking_row")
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
