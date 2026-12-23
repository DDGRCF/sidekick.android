package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Difference
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.NorthWest
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShortText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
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

@OptIn(ExperimentalMaterial3Api::class)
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
    val listState = rememberLazyListState()
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val listMaxHeight = (screenHeightDp * 0.72f).dp.coerceIn(260.dp, 680.dp)
    var showQuestions by remember(state.pendingQuote, state.isBusy) { mutableStateOf(false) }

    fun send(question: String) {
        showQuestions = false
        onSendQuestion(question)
    }

    LaunchedEffect(showQuestions, state.turns.size, state.turns.lastOrNull()?.isLoading, state.turns.lastOrNull()?.answer) {
        if (showQuestions) {
            listState.scrollToItem(state.turns.size)
        } else if (state.turns.isNotEmpty()) {
            listState.animateScrollToItem(state.turns.lastIndex)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = {
            Box(Modifier.padding(top = 9.dp, bottom = 4.dp).size(32.dp, 4.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f), CircleShape))
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 51.dp).padding(start = 19.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToolIcon(tool = tool, size = 23.dp, contentDescription = ToolVisuals.label(tool))
                Spacer(Modifier.width(9.dp))
                Text(tr(R.string.docklet_aside), style = MaterialTheme.typography.titleMedium,
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    tr(R.string.docklet_not_added_to_the_main_conversation),
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.turns.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            SidekickHaptics.tick(view)
                            showQuestions = false
                            onClearHistory()
                        },
                        enabled = !state.isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = tr(R.string.docklet_clear),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.isBusy) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = tr(R.string.docklet_close_aside),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (state.turns.isNotEmpty()) HairlineDivider()

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = listMaxHeight)
                    .testTag("btw_sheet_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (state.turns.isEmpty()) 0.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(state.turns, key = { it.id }) { turn ->
                    BtwTurnCard(
                        turn = turn,
                        onRetry = { onRetryTurn(turn.id) },
                        retryEnabled = !state.isBusy,
                        onCopyText = onCopyText,
                        onInsertToMainComposer = onInsertToMainComposer,
                    )
                }
                if (showQuestions) {
                    item {
                        BtwQuestions(quoted = state.pendingQuote != null, onSend = ::send)
                    }
                }
            }

            BtwComposerRow(
                isBusy = state.isBusy,
                pendingQuote = state.pendingQuote,
                onClearQuote = onClearQuote,
                showQuestions = showQuestions,
                onQuestionsChange = { showQuestions = it },
                onSend = ::send,
                onCancel = onCancelQuery,
            )
        }
    }
}

@Composable
private fun BtwQuestions(quoted: Boolean, onSend: (String) -> Unit) {
    val view = LocalView.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val questions = if (quoted) listOf(
        Icons.Outlined.Lightbulb to R.string.docklet_explain_this_content,
        Icons.Outlined.ErrorOutline to R.string.docklet_what_are_the_potential_risks_here,
        Icons.Outlined.ShortText to R.string.docklet_summarize_the_key_conclusions,
    ) else listOf(
        Icons.Outlined.Schedule to R.string.docklet_summarize_progress_so_far,
        Icons.Outlined.Difference to R.string.docklet_which_files_were_just_changed,
        Icons.Outlined.NearMe to R.string.docklet_what_should_i_consider_next,
    )
    Column {
        for ((icon, label) in questions) {
            val question = tr(label)
            Row(
                Modifier.fillMaxWidth().clickable {
                    SidekickHaptics.tick(view)
                    onSend(question)
                }.heightIn(min = 48.dp).padding(horizontal = 7.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                Icon(icon, null, Modifier.size(17.dp), tint = muted)
                Text(question, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Icon(Icons.Outlined.NorthWest, null, Modifier.size(15.dp), tint = muted.copy(alpha = 0.65f))
            }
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
    val primary = MaterialTheme.colorScheme.secondary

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
                BtwThinkingRow(turnId = turn.id)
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
                            Text(tr(R.string.docklet_retry), style = MaterialTheme.typography.labelMedium)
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
                            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(99.dp)),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MarkdownContent(
                            md = turn.answer,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = { code -> onCopyText(code, tr(R.string.docklet_code)) },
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
                                    onClick = { onCopyText(turn.answer, tr(R.string.docklet_aside_response)) },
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
                                            text = tr(R.string.docklet_copy),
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
                                                text = tr(R.string.docklet_insert_into_main_input),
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
private fun BtwThinkingRow(turnId: String) {
    var seconds by remember(turnId) { mutableLongStateOf(0L) }
    LaunchedEffect(turnId) {
        val started = android.os.SystemClock.elapsedRealtime()
        while (true) {
            delay(1000L)
            seconds = (android.os.SystemClock.elapsedRealtime() - started) / 1000L
        }
    }
    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.secondary)
        Text(tr(R.string.docklet_thinking_2), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (seconds > 0) Text(
            quantity(R.plurals.docklet_seconds, seconds),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BtwComposerRow(
    isBusy: Boolean,
    showQuestions: Boolean,
    onQuestionsChange: (Boolean) -> Unit,
    pendingQuote: QuotedMessage? = null,
    onClearQuote: () -> Unit = {},
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    var focused by remember { mutableStateOf(false) }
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
        shape = RoundedCornerShape(19.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (focused) MaterialTheme.colorScheme.secondary else extras.hairline,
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
                                        text = tr(R.string.docklet_quote, quote.author.ifBlank { tr(R.string.docklet_conversation) }),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (canToggleQuote) {
                                        Icon(
                                            imageVector = if (quoteExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = if (quoteExpanded) tr(R.string.docklet_collapse_quote_preview) else tr(R.string.docklet_expand_quote_preview),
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
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = tr(R.string.docklet_clear_aside_quote),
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
                Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        enabled = !isBusy,
                        onClick = {
                            SidekickHaptics.tick(view)
                            onQuestionsChange(!showQuestions)
                        },
                    ) {
                        Icon(
                            if (showQuestions) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.Bolt,
                            tr(if (showQuestions) R.string.docklet_hide_quick_questions else R.string.docklet_show_quick_questions),
                            Modifier.size(23.dp),
                            tint = if (isBusy) LocalContentColor.current else MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Box(Modifier.width(1.dp).height(16.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.13f)))
                }
                TextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        onQuestionsChange(false)
                    },
                    placeholder = {
                        Text(
                            text = if (isBusy) tr(R.string.docklet_responding) else if (pendingQuote != null) tr(R.string.docklet_ask_about_the_quote) else tr(R.string.docklet_enter_a_follow_up),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    singleLine = false,
                    maxLines = 4,
                    colors = TextFieldDefaults.colors(
                        cursorColor = MaterialTheme.colorScheme.secondary,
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
                        .onFocusChanged { focused = it.isFocused }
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
                                contentDescription = tr(R.string.docklet_stop_generating),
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
                                contentDescription = tr(R.string.docklet_send_aside),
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
