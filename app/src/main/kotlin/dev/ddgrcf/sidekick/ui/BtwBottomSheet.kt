package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.BtwSheetState
import dev.ddgrcf.sidekick.vm.BtwTurnUi
import dev.ddgrcf.sidekick.vm.QuotedMessage
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BtwBottomSheet(
    tool: String,
    state: BtwSheetState,
    onDismiss: () -> Unit,
    onSendQuestion: (String) -> Unit,
    onCancelQuery: () -> Unit,
    onRetryTurn: (String) -> Unit,
    onClearQuote: () -> Unit,
    onClearHistory: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onInsertToMainComposer: ((String) -> Unit)? = null,
) {
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extras = SidekickThemeExtras.colors
    val listState = rememberLazyListState()
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val listMaxHeight = (screenHeightDp * 0.72f).dp.coerceIn(260.dp, 680.dp)
    val toolLabel = remember(tool) { ToolVisuals.label(tool) }

    LaunchedEffect(state.turns.size, state.turns.lastOrNull()?.isLoading, state.turns.lastOrNull()?.answer) {
        if (state.turns.isNotEmpty()) {
            listState.animateScrollToItem(state.turns.lastIndex)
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
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(bottom = 12.dp),
        ) {
            // Compact single-row header: 旁白 · Tool [count]    清空  ✕
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "旁白",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (toolLabel.isNotBlank()) {
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Text(
                            text = toolLabel,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.turns.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.5.dp, extras.hairline),
                        ) {
                            Text(
                                text = state.turns.size.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                if (state.turns.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            SidekickHaptics.tick(view)
                            onClearHistory()
                        },
                        enabled = !state.isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "清空",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.isBusy) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭旁白",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            HairlineDivider()

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = listMaxHeight)
                    .testTag("btw_sheet_list"),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (state.turns.isEmpty()) {
                    item(key = "btw-empty") {
                        val suggestions = remember(state.pendingQuote != null) {
                            if (state.pendingQuote != null) {
                                listOf("解释这段内容", "这里有什么潜在风险？", "总结关键结论")
                            } else {
                                listOf("总结目前进展", "刚才改了哪些文件？", "下一步需要注意什么？")
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "不写入主上下文，适合随时查细节",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                suggestions.forEach { chip ->
                                    FilterChip(
                                        selected = false,
                                        enabled = !state.isBusy,
                                        onClick = {
                                            SidekickHaptics.tick(view)
                                            onSendQuestion(chip)
                                        },
                                        label = {
                                            Text(
                                                text = chip,
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(state.turns, key = { it.id }) { turn ->
                        BtwTurnCard(
                            turn = turn,
                            onRetry = { onRetryTurn(turn.id) },
                            retryEnabled = !state.isBusy,
                            onCopyText = onCopyText,
                            onInsertToMainComposer = onInsertToMainComposer,
                        )
                    }
                }
            }

            BtwComposerRow(
                isBusy = state.isBusy,
                pendingQuote = state.pendingQuote,
                onClearQuote = onClearQuote,
                onSend = onSendQuestion,
                onCancel = onCancelQuery,
            )
        }
    }
}

@Composable
private fun BtwTurnCard(
    turn: BtwTurnUi,
    onRetry: () -> Unit,
    retryEnabled: Boolean,
    onCopyText: (String, String) -> Unit,
    onInsertToMainComposer: ((String) -> Unit)?,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    val primary = MaterialTheme.colorScheme.primary
    val railBrush = remember(primary) {
        Brush.verticalGradient(
            colors = listOf(primary, primary.copy(alpha = 0.22f)),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("btw_turn_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Question bubble with optional embedded quote header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = 16.dp,
                    bottomEnd = 6.dp,
                ),
                color = extras.userBubble,
                border = BorderStroke(0.5.dp, extras.userBubbleBorder),
                modifier = Modifier.widthIn(max = 310.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (turn.quoteExcerpt.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .height(IntrinsicSize.Min)
                                .padding(bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(primary, RoundedCornerShape(99.dp)),
                            )
                            Text(
                                text = buildString {
                                    if (turn.quoteAuthor.isNotBlank()) {
                                        append(turn.quoteAuthor).append(" · ")
                                    }
                                    append(turn.quoteExcerpt.replace('\n', ' ').trim())
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.5.dp)
                                .background(extras.hairline),
                        )
                    }
                    Text(
                        text = turn.question,
                        style = MaterialTheme.typography.bodyMedium,
                        color = extras.onUserBubble,
                    )
                }
            }
        }

        // Answer / Loading / Error area
        when {
            turn.isLoading -> {
                BtwThinkingRow(turnId = turn.id, railBrush = railBrush)
            }
            turn.error != null -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.42f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.42f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = turn.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                SidekickHaptics.click(view)
                                onRetry()
                            },
                            enabled = retryEnabled,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("重试", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            else -> {
                // Frameless Markdown answer with left primary accent rail
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .fillMaxHeight()
                            .padding(vertical = 3.dp)
                            .background(railBrush, RoundedCornerShape(99.dp)),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MarkdownContent(
                            md = turn.answer,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = { code -> onCopyText(code, "代码") },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (turn.model.isNotBlank()) shortenModelLabel(turn.model) else "",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    onClick = { onCopyText(turn.answer, "旁白回答") },
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(0.5.dp, extras.hairline),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(12.dp),
                                        )
                                        Text(
                                            text = "复制",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (onInsertToMainComposer != null && turn.answer.isNotBlank()) {
                                    Surface(
                                        onClick = { onInsertToMainComposer(turn.answer) },
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                                        border = BorderStroke(0.5.dp, primary.copy(alpha = 0.32f)),
                                        modifier = Modifier.testTag("btw_insert_main_button"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SubdirectoryArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = "填入主框",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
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
    }
}

@Composable
private fun BtwThinkingRow(
    turnId: String,
    railBrush: Brush,
) {
    val transition = rememberInfiniteTransition(label = "btw_thinking_pulse")
    val dotAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "btw_dot_alpha",
    )
    var elapsedTenths by remember(turnId) { mutableLongStateOf(0L) }
    LaunchedEffect(turnId) {
        val started = System.currentTimeMillis()
        while (true) {
            delay(100L)
            elapsedTenths = ((System.currentTimeMillis() - started) / 100L).coerceAtLeast(0L)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .fillMaxHeight()
                .alpha(0.55f)
                .background(railBrush, RoundedCornerShape(99.dp)),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(dotAlpha)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
            Text(
                text = "正在思考…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (elapsedTenths > 0L) {
                Text(
                    text = "${elapsedTenths / 10}.${elapsedTenths % 10}s",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                )
            }
        }
    }
}

@Composable
private fun BtwComposerRow(
    isBusy: Boolean,
    pendingQuote: QuotedMessage? = null,
    onClearQuote: () -> Unit = {},
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    var draft by rememberSaveable { mutableStateOf("") }
    var cachedPendingQuote by remember { mutableStateOf(pendingQuote) }
    if (pendingQuote != null && cachedPendingQuote != pendingQuote) {
        cachedPendingQuote = pendingQuote
    }
    val renderedPendingQuote = pendingQuote ?: cachedPendingQuote
    val canSend = !isBusy && draft.trim().isNotEmpty()
    val sendInteraction = remember { MutableInteractionSource() }
    val sendPressed by sendInteraction.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(sendPressed, canSend, isBusy) {
        if (sendPressed && (canSend || isBusy)) {
            SidekickHaptics.click(view)
            hapticFiredOnPress = true
        }
    }

    val actionScale by animateFloatAsState(
        targetValue = if (sendPressed && (canSend || isBusy)) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "btw_action_scale",
    )

    fun submit() {
        val q = draft.trim()
        if (q.isEmpty() || isBusy) {
            hapticFiredOnPress = false
            return
        }
        if (!hapticFiredOnPress) {
            SidekickHaptics.click(view)
        }
        hapticFiredOnPress = false
        draft = ""
        onSend(q)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            0.5.dp,
            if (isBusy) MaterialTheme.colorScheme.error.copy(alpha = 0.35f) else extras.hairline,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = pendingQuote != null,
                enter = expandVertically(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                    fadeIn(animationSpec = tween(160)),
                exit = shrinkVertically(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                    fadeOut(animationSpec = tween(120)),
            ) {
                renderedPendingQuote?.let { quote ->
                    var quoteExpanded by remember(quote.author, quote.excerpt) { mutableStateOf(false) }
                    var quoteTruncated by remember(quote.author, quote.excerpt) { mutableStateOf(false) }
                    val canToggleQuote = quoteTruncated || quoteExpanded
                    val excerptText = quote.excerpt.replace('\n', ' ').trim()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .animateContentSize()
                                .padding(start = 14.dp, end = 6.dp, top = 9.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .fillMaxHeight()
                                    .padding(vertical = 2.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(99.dp)),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .then(
                                        if (canToggleQuote) {
                                            Modifier.clickable { quoteExpanded = !quoteExpanded }
                                        } else {
                                            Modifier
                                        },
                                    ),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FormatQuote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "引用 · ${quote.author.ifBlank { "对话" }}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (canToggleQuote) {
                                        Icon(
                                            imageVector = if (quoteExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = if (quoteExpanded) "收起引用预览" else "展开引用预览",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                if (excerptText.isNotEmpty()) {
                                    Text(
                                        text = excerptText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = if (quoteExpanded) Int.MAX_VALUE else 2,
                                        overflow = TextOverflow.Ellipsis,
                                        onTextLayout = { result ->
                                            if (!quoteExpanded) {
                                                quoteTruncated = result.hasVisualOverflow
                                            }
                                        },
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onClearQuote()
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清除旁白引用",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                TextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = {
                        Text(
                            text = if (isBusy) "正在生成，点击右侧可中止…" else "问点什么…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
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
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp, max = 104.dp)
                        .testTag("btw_input_field"),
                )
                if (isBusy) {
                    Surface(
                        onClick = {
                            if (!hapticFiredOnPress) {
                                SidekickHaptics.tick(view)
                            }
                            hapticFiredOnPress = false
                            onCancel()
                        },
                        interactionSource = sendInteraction,
                        shape = CircleShape,
                        color = extras.keycapDangerBg,
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .padding(bottom = 10.dp)
                            .size(36.dp)
                            .graphicsLayer {
                                scaleX = actionScale
                                scaleY = actionScale
                            }
                            .testTag("btw_stop_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "停止生成",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    Surface(
                        onClick = { submit() },
                        interactionSource = sendInteraction,
                        enabled = canSend,
                        shape = CircleShape,
                        color = if (canSend) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier
                            .padding(bottom = 10.dp)
                            .size(36.dp)
                            .graphicsLayer {
                                scaleX = actionScale
                                scaleY = actionScale
                            }
                            .testTag("btw_send_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = "发送旁白",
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
    }
}
