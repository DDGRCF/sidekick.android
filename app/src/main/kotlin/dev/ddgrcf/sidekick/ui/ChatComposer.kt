package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.sidekick.core.ansi.AnsiLine
import dev.ddgrcf.sidekick.proto.v1.Key
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.MediaKind
import dev.ddgrcf.sidekick.vm.PendingAttachment
import dev.ddgrcf.sidekick.vm.QuotedMessage
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeRequestKindUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.SlashCommandSuggestion
import dev.ddgrcf.sidekick.vm.rpcSettingsCommands
import dev.ddgrcf.sidekick.vm.rpcPrompt
import dev.ddgrcf.sidekick.vm.WorkspaceFileSuggestion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionComposer(
    tool: String,
    draftKey: String = "",
    isRunning: Boolean = false,
    isCompacting: Boolean = false,
    interruptingTurn: Boolean = false,
    sessionConfig: SessionConfigUi? = null,
    pendingRuntimeRequests: List<RuntimeRequestUi> = emptyList(),
    expandRequestSignal: Int = 0,
    questionInTimeline: Boolean = false,
    workspaceContext: dev.ddgrcf.sidekick.vm.WorkspaceContextUi? = null,
    turnStartedMs: Long? = null,
    recoveredAnswer: String = "",
    onConsumeRecoveredAnswer: () -> Unit = {},
    pendingInsertSnippet: Pair<Int, String>? = null,
    dismissSignal: Int,
    pendingAttachments: List<PendingAttachment>,
    quotedMessage: QuotedMessage?,
    fileSuggestions: List<WorkspaceFileSuggestion>,
    slashCommands: List<SlashCommandSuggestion>,
    isRpcSession: Boolean = false,
    onRequestCommands: () -> Unit = {},
    onOpenDiff: () -> Unit = {},
    screenLines: List<AnsiLine>,
    onPopupVisibleChanged: (Boolean) -> Unit = {},
    onSearchFiles: (String) -> Unit,
    onClearQuote: () -> Unit,
    onAddAttachments: (List<PendingAttachment>) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSendInput: (String, Boolean) -> Unit,
    onSendAttachments: ((String) -> Unit)? = null,
    onQueueInput: ((String, Boolean) -> Unit)? = null,
    sendingFiles: Boolean = false,
    sentAttachmentText: String? = null,
    consumeAttachmentReceipt: () -> Unit = {},
    onSendKey: (Key) -> Unit,
    onInterruptTurn: () -> Unit = { onSendKey(Key.KEY_CTRL_C) },
    onToggleLivePtyStream: (Boolean) -> Unit = {},
    onOpenSettingsSheet: (String) -> Unit = {},
    onOpenBtw: (QuotedMessage?, String?) -> Unit = { _, _ -> },
    onCompactSession: (String) -> Unit = { instructions ->
        val cmd = if (instructions.isBlank()) "/compact" else "/compact ${instructions.trim()}"
        onSendInput(cmd, true)
    },
    onRespondApproval: (requestId: String, decision: String, feedback: String) -> Unit = { _, _, _ -> },
    onRespondUserInput: (requestId: String, answers: List<RuntimeAnswerInput>, cancelled: Boolean) -> Unit = { _, _, _ -> },
    onFocusChanged: (Boolean) -> Unit,
) {
    var fieldState by rememberSaveable(draftKey, stateSaver = TextFieldValue.Saver) {
        val initial = SessionDraftCache.get(draftKey)
        mutableStateOf(TextFieldValue(text = initial, selection = TextRange(initial.length)))
    }
    var autocompleteDismissed by rememberSaveable { mutableStateOf(false) }
    val text = fieldState.text
    val slashQuery = remember(text) { extractLeadingSlashQuery(text) }
    val atMatch = remember(text, slashQuery) {
        if (slashQuery == null) COMPOSER_AT_MENTION_REGEX.find(text) else null
    }
    val atQuery = atMatch?.groupValues?.getOrNull(1)

    fun updateText(newText: String) {
        autocompleteDismissed = false
        SessionDraftCache.put(draftKey, newText)
        fieldState = TextFieldValue(text = newText, selection = TextRange(newText.length))
    }

    var composerFocused by remember { mutableStateOf(false) }
    var showMediaSheet by rememberSaveable { mutableStateOf(false) }
    var showChatFileExplorer by rememberSaveable { mutableStateOf(false) }
    var livePtySlashMode by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val notifyUser = rememberSessionNotice()
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val extras = SidekickThemeExtras.colors
    val focusManager = LocalFocusManager.current
    val composerFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val avatarController = LocalAgentAvatarController.current

    var lastFocusedQuote by remember { mutableStateOf(quotedMessage) }
    LaunchedEffect(quotedMessage) {
        if (quotedMessage != null && quotedMessage != lastFocusedQuote) {
            lastFocusedQuote = quotedMessage
            runCatching { composerFocusRequester.requestFocus() }
            keyboardController?.show()
        } else if (quotedMessage == null) {
            lastFocusedQuote = null
        }
    }

    fun hideKeyboard() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    // Clearing a live IME composition is not the same as clearing text: the keyboard
    // re-commits the old composition a frame later and the sent prompt reappears in the
    // field. Drop focus first, then reset the value with an explicit empty composition.
    fun clearComposer() {
        hideKeyboard()
        autocompleteDismissed = false
        SessionDraftCache.put(draftKey, "")
        fieldState = TextFieldValue(text = "", selection = TextRange(0), composition = null)
    }

    LaunchedEffect(pendingInsertSnippet?.first) {
        val snippet = pendingInsertSnippet?.second
        if (!snippet.isNullOrBlank()) {
            val next = if (fieldState.text.isBlank()) snippet else "${fieldState.text.trimEnd()}\n$snippet"
            updateText(next)
        }
    }

    LaunchedEffect(dismissSignal) {
        if (dismissSignal > 0) {
            livePtySlashMode = false
            autocompleteDismissed = true
        }
    }
    LaunchedEffect(atQuery) {
        if (atQuery != null) {
            onSearchFiles(atQuery)
        }
    }
    LaunchedEffect(slashQuery != null, isRpcSession) {
        if (isRpcSession && slashQuery != null) onRequestCommands()
    }
    LaunchedEffect(slashQuery) {
        if (slashQuery == null && livePtySlashMode) {
            livePtySlashMode = false
        }
    }

    val filteredCommands = remember(slashCommands, slashQuery) {
        if (slashQuery == null) {
            emptyList()
        } else {
            val q = slashQuery.trim().lowercase()
            if (q.isEmpty()) {
                slashCommands
            } else {
                val prefix = slashCommands.filter { it.name.lowercase().startsWith(q) }
                val rest = slashCommands.filter {
                    !it.name.lowercase().startsWith(q) &&
                        (it.name.lowercase().contains(q) || it.description.lowercase().contains(q))
                }
                prefix + rest
            }
        }
    }

    val visualIntents = remember(context) { mutableMapOf<MediaKind, Deferred<Intent>>() }
    fun prepareVisual(kind: MediaKind) = visualIntents.getOrPut(kind) {
        scope.async(Dispatchers.IO) { visualPickerIntent(context.applicationContext, kind) }
    }
    LaunchedEffect(showMediaSheet) {
        if (showMediaSheet) {
            prepareVisual(MediaKind.IMAGE)
            prepareVisual(MediaKind.VIDEO)
        }
    }
    var picker by rememberSaveable(draftKey) { mutableStateOf<MediaKind?>(null) }
    // Only an external activity already launched can deliver a result after recreation.
    var preparing by remember { mutableStateOf<MediaKind?>(null) }
    var resolving by remember { mutableStateOf(false) }
    val busyPicker = preparing ?: picker
    var pickerHint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(busyPicker, resolving) {
        pickerHint = null
        val hint = if (resolving) tr(R.string.docklet_reading_attachments) else busyPicker?.let { tr(R.string.docklet_opening_picker, it.label) }
        if (hint != null) {
            kotlinx.coroutines.delay(250L)
            pickerHint = hint
        }
    }
    val pickerLauncher = rememberLauncherForActivityResult(remember { ActivityResultContracts.StartActivityForResult() }) { result ->
        val kind = picker ?: return@rememberLauncherForActivityResult
        val uris = ActivityResultContracts.OpenMultipleDocuments().parseResult(result.resultCode, result.data)
        picker = null
        if (uris.isNotEmpty()) {
            resolving = true
            scope.launch {
                try {
                    val picked = withContext(Dispatchers.IO) {
                        uris.distinct().map { uri ->
                            resolvePendingAttachment(context, uri, kind.takeUnless { it == MediaKind.FILE },
                                if (kind == MediaKind.FILE) "application/octet-stream" else kind.pickerMime)
                        }
                    }
                    onAddAttachments(picked)
                } finally {
                    resolving = false
                }
            }
        }
    }

    fun openPicker(kind: MediaKind) {
        if (picker != null || preparing != null || resolving) return
        preparing = kind
        fun launch(intent: Intent): Boolean = try {
            pickerLauncher.launch(intent)
            true
        } catch (_: android.content.ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
        // Start in the tap callback. A very early tap can join an unfinished lookup
        // without blocking the UI or unexpectedly opening the file manager for photos.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val visual = kind == MediaKind.IMAGE || kind == MediaKind.VIDEO
            val prepared = if (visual) prepareVisual(kind).await() else null
            preparing = null
            if (visual && !showMediaSheet) return@launch
            picker = kind
            val launched = (prepared != null && launch(Intent(prepared))) || launch(documentPickerIntent(kind))
            if (launched) {
                showMediaSheet = false
                showChatFileExplorer = false
            } else {
                picker = null
                visualIntents.remove(kind)
                notifyUser(tr(R.string.docklet_could_not_open_picker_check_your))
            }
        }
    }

    LaunchedEffect(sentAttachmentText) {
        val sent = sentAttachmentText ?: return@LaunchedEffect
        if (sent == formatMessageWithQuote(quotedMessage, fieldState.text)) {
            onClearQuote()
            clearComposer()
        }
        consumeAttachmentReceipt()
    }

    fun opensSettings(name: String): Boolean = if (isRpcSession) {
        name in rpcSettingsCommands
    } else {
        sessionConfig != null && name in setOf("model", "models", "thinking", "settings", "config", "context")
    }

    fun dispatchSend(queue: Boolean = false) {
        if (resolving || busyPicker != null || sendingFiles || pendingAttachments.any { it.uploadPercent != null }) return
        // A second tap can arrive before Compose replaces the previous click
        // handler. Read the live field so a cleared draft cannot be sent twice.
        val currentText = fieldState.text
        if (currentText.isBlank() && pendingAttachments.isEmpty() && (quotedMessage == null || text.isNotEmpty())) return
        val trimmedRaw = currentText.trim()
        val lowerRaw = trimmedRaw.lowercase()
        if (lowerRaw == "/btw" || lowerRaw.startsWith("/btw ")) {
            val q = trimmedRaw.drop(4).trim()
            val quote = quotedMessage
            livePtySlashMode = false
            onClearQuote()
            clearComposer()
            onOpenBtw(quote, q.ifBlank { null })
            return
        }
        val payload = formatMessageWithQuote(quotedMessage, currentText)
        val pendingApproval = pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.APPROVAL }
        val pendingUserInput = if (pendingApproval == null) {
            pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.USER_INPUT && it.blocking }
        } else {
            null
        }
        val trimmedCmd = payload.trim().lowercase()
        val isSettingsSlashCmd = pendingApproval == null &&
            pendingUserInput == null &&
            pendingAttachments.isEmpty() &&
            quotedMessage == null &&
            trimmedCmd.startsWith("/") && opensSettings(trimmedCmd.drop(1))
        val isCompactSlashCmd = pendingApproval == null &&
            pendingUserInput == null &&
            pendingAttachments.isEmpty() &&
            quotedMessage == null &&
            (trimmedCmd == "/compact" || trimmedCmd.startsWith("/compact "))
        when {
            isRpcSession && trimmedCmd == "/diff" && pendingApproval == null && pendingUserInput == null &&
                pendingAttachments.isEmpty() && quotedMessage == null -> {
                clearComposer()
                hideKeyboard()
                onOpenDiff()
            }
            isSettingsSlashCmd -> {
                livePtySlashMode = false
                clearComposer()
                onOpenSettingsSheet(trimmedCmd.drop(1))
            }
            isCompactSlashCmd -> {
                val focus = trimmedRaw.drop(8).trim()
                livePtySlashMode = false
                clearComposer()
                onCompactSession(focus)
            }
            payload.isNotEmpty() && pendingApproval != null -> {
                onRespondApproval(pendingApproval.requestId, "decline", payload)
                livePtySlashMode = false
                onClearQuote()
                clearComposer()
            }
            payload.isNotEmpty() && pendingUserInput != null -> {
                val answers = pendingUserInput.withComposerText(payload)
                if (answers == null || !pendingUserInput.validAnswers(answers)) {
                    notifyUser(tr(R.string.docklet_complete_your_selection_in_the_card))
                    return
                }
                if (pendingUserInput.deadlineMs?.let { it <= System.currentTimeMillis() } == true) {
                    notifyUser(tr(R.string.docklet_question_ended_text_remains_in_the))
                    return
                }
                onRespondUserInput(pendingUserInput.requestId, answers, false)
                livePtySlashMode = false
                onClearQuote()
                clearComposer()
            }
            pendingAttachments.isNotEmpty() && onSendAttachments != null -> {
                avatarController?.onSend(if (isRpcSession) currentText else "")
                livePtySlashMode = false
                if (queue) onQueueInput?.invoke(payload, true) else onSendAttachments(payload)
            }
            payload.isNotEmpty() || pendingAttachments.isNotEmpty() -> {
                avatarController?.onSend(if (isRpcSession) currentText else "")
                val prompt = if (isRpcSession) rpcPrompt(tool, payload, slashCommands) else payload
                if (queue) onQueueInput?.invoke(prompt, false) else onSendInput(prompt, true)
                livePtySlashMode = false
                onClearQuote()
                clearComposer()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val topApproval = pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.APPROVAL }
        val topUserInput = if (topApproval == null) {
            pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.USER_INPUT }
        } else {
            null
        }
        if (recoveredAnswer.isNotBlank() && pendingRuntimeRequests.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.docklet_unsent_answer), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = onConsumeRecoveredAnswer) { Text(tr(R.string.docklet_discard)) }
                TextButton(onClick = {
                    updateText(listOf(fieldState.text, recoveredAnswer).filter { it.isNotBlank() }.joinToString("\n"))
                    onConsumeRecoveredAnswer()
                }) { Text(tr(R.string.docklet_restore_draft)) }
            }
        }
        if (topApproval != null) {
            DockedApprovalCard(
                request = topApproval,
                onDecision = { dec ->
                    onRespondApproval(topApproval.requestId, dec, "")
                },
                onOpenBtw = {
                    val excerpt = listOf(topApproval.title, topApproval.detail)
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                        .take(240)
                    val author = tr(R.string.docklet_awaiting_approval_3, topApproval.toolName.ifBlank { tr(R.string.docklet_tool) })
                    onOpenBtw(QuotedMessage(author, excerpt), null)
                },
            )
        } else if (topUserInput != null && !questionInTimeline) {
            DockedUserInputCard(
                request = topUserInput,
                expandSignal = expandRequestSignal,
                onSubmit = { answers, cancelled ->
                    onRespondUserInput(topUserInput.requestId, answers, cancelled)
                    hideKeyboard()
                },
                onOpenBtw = {
                    val excerpt = topUserInput.questions
                        .joinToString("\n") { it.question }
                        .take(240)
                    onOpenBtw(QuotedMessage(tr(R.string.docklet_agent_question), excerpt), null)
                },
            )
        }

        val showSlashPopup = !autocompleteDismissed && (slashQuery != null || livePtySlashMode)
        val showAtPopup = !autocompleteDismissed && slashQuery == null && !livePtySlashMode && atQuery != null && fileSuggestions.isNotEmpty()
        LaunchedEffect(showSlashPopup || showAtPopup) {
            onPopupVisibleChanged(showSlashPopup || showAtPopup)
        }

        AnimatedVisibility(visible = showSlashPopup) {
            SlashCommandAutocompleteSheet(
                tool = tool,
                commands = filteredCommands,
                allowPty = !isRpcSession,
                livePtyMode = livePtySlashMode,
                screenLines = screenLines,
                onToggleLivePty = {
                    val next = !livePtySlashMode
                    livePtySlashMode = next
                    onToggleLivePtyStream(next)
                    if (next) {
                        onSendInput("/", false)
                    } else {
                        onSendKey(Key.KEY_ESCAPE)
                    }
                },
                onSelectCommand = { cmd ->
                    livePtySlashMode = false
                    val lower = cmd.name.lowercase()
                    val isSettingsCmd = opensSettings(lower)
                    if (lower == "btw") {
                        val quote = quotedMessage
                        onClearQuote()
                        clearComposer()
                        onOpenBtw(quote, null)
                    } else if (isRpcSession && lower == "diff") {
                        clearComposer()
                        hideKeyboard()
                        onOpenDiff()
                    } else if (isSettingsCmd) {
                        SidekickHaptics.tick(view)
                        updateText("")
                        hideKeyboard()
                        onOpenSettingsSheet(lower)
                    } else if (!isRpcSession && cmd.argsHint.isBlank() && lower in setOf(
                            "model", "models", "thinking", "settings", "config", "theme", "resume", "tree",
                        )
                    ) {
                        SidekickHaptics.tick(view)
                        updateText("")
                        onSendInput("/${cmd.name}", true)
                        hideKeyboard()
                    } else {
                        updateText(if (cmd.argsHint.isNotBlank()) "/${cmd.name} " else "/${cmd.name}")
                    }
                },
                onSendKey = onSendKey,
            )
        }

        AnimatedVisibility(visible = showAtPopup) {
            FileMentionAutocompleteSheet(
                files = fileSuggestions,
                onSelectFile = { file ->
                    val range = atMatch?.range
                    if (range != null) {
                        val leadingSpace = if (text.substring(range).startsWith(" ")) " " else ""
                        updateText(text.replaceRange(range, "$leadingSpace@${file.relPath} "))
                    } else {
                        updateText("$text@${file.relPath} ")
                    }
                },
            )
        }

        var highContextNudgeDismissed by rememberSaveable(draftKey) { mutableStateOf(false) }
        val highCtxPercent = sessionConfig?.contextUsage?.percent ?: -1
        AnimatedVisibility(visible = highCtxPercent >= 85 && !highContextNudgeDismissed && !isRunning && !isCompacting) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("high_context_nudge_banner"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = tr(R.string.docklet_of_context_used_compact_to_free, highCtxPercent),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            SidekickHaptics.click(view)
                            highContextNudgeDismissed = true
                            onCompactSession("")
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(tr(R.string.docklet_compact), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    IconButton(
                        onClick = { highContextNudgeDismissed = true },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = tr(R.string.docklet_dismiss),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        if (draftKey.isNotBlank() && busyPicker == null && !resolving && !sendingFiles &&
            !showSlashPopup && !showAtPopup && !showChatFileExplorer && !showMediaSheet &&
            pendingRuntimeRequests.isEmpty() && pendingAttachments.isEmpty()
        ) {
            key(draftKey) {
                RecentPasteHint(
                    draft = text,
                    focused = composerFocused,
                    onText = { value ->
                        fieldState = fieldState.insertPaste(value)
                        SessionDraftCache.put(draftKey, fieldState.text)
                        autocompleteDismissed = true
                    },
                    onImage = { uri ->
                        resolving = true
                        scope.launch {
                            try {
                                val file = withContext(Dispatchers.IO) {
                                    val resolver = context.contentResolver
                                    require(resolver.getType(uri)?.startsWith("image/") == true)
                                    resolver.openAssetFileDescriptor(uri, "r").use { requireNotNull(it) }
                                    resolvePendingAttachment(context, uri, MediaKind.IMAGE, "image/*")
                                }
                                onAddAttachments(listOf(file))
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                notifyUser(tr(R.string.docklet_image_expired_or_access_denied_select))
                            } finally {
                                resolving = false
                            }
                        }
                    },
                    onUnavailable = { notifyUser(tr(R.string.docklet_clipboard_content_changed_or_is_unavailable)) },
                )
            }
        }

        if (quotedMessage != null || pendingAttachments.isNotEmpty()) {
            val stripState = rememberLazyListState()
            LaunchedEffect(quotedMessage) {
                if (quotedMessage != null) stripState.scrollToItem(0)
            }
            LazyRow(
                state = stripState,
                modifier = Modifier.fillMaxWidth().testTag("composer_pending_strip"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (quotedMessage != null) item(key = "quote") {
                    PendingQuoteChip(
                        quote = quotedMessage,
                        onClear = onClearQuote,
                        modifier = Modifier.fillParentMaxWidth(if (pendingAttachments.isEmpty()) 1f else 0.68f),
                    )
                }
                if (pendingAttachments.size > 1) item(key = "summary") {
                    Column(Modifier.padding(6.dp)) {
                        Text(quantity(R.plurals.docklet_attachments, pendingAttachments.size), style = MaterialTheme.typography.labelMedium)
                        Text(formatByteSize(pendingAttachments.sumOf { it.sizeBytes.coerceAtLeast(0L) }),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                items(pendingAttachments, key = { "file-${it.id}" }) { att ->
                    PendingAttachmentChip(att = att, onRemove = { onRemoveAttachment(att.id) })
                }
            }
        }

        // Composer: one line when idle (field + send), and a bottom action row once the user is
        // typing. The send affordance always sits on the last row so a prompt that grew to four
        // lines can never lift it into the air.
        val composerExpanded = composerFocused || text.isNotEmpty() ||
            pendingAttachments.isNotEmpty() || quotedMessage != null
        val composerBorder by animateColorAsState(
            if (composerFocused) MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f) else extras.hairline,
            tween(SidekickMotion.Control), label = "composerFocus",
        )
        val attachmentButton: @Composable () -> Unit = {
            IconButton(enabled = busyPicker == null && !resolving, onClick = {
                SidekickHaptics.click(view)
                keyboardController?.hide()
                showMediaSheet = true
            }) {
                val hint = pickerHint
                if (hint != null) {
                    CircularProgressIndicator(
                        Modifier.size(20.dp).semantics { contentDescription = hint },
                        strokeWidth = 2.dp,
                    )
                } else Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = tr(R.string.docklet_add_attachment),
                    tint = if (busyPicker == null && !resolving) MaterialTheme.colorScheme.secondary
                        else androidx.compose.material3.LocalContentColor.current,
                )
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, composerBorder),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val queueEnabled = isRpcSession && onQueueInput != null && !isCompacting && !interruptingTurn &&
                    !text.trimStart().startsWith("/") && pendingRuntimeRequests.none {
                        it.kind == RuntimeRequestKindUi.APPROVAL || (it.kind == RuntimeRequestKindUi.USER_INPUT && it.blocking)
                    }
                val queueOnly = dev.ddgrcf.sidekick.vm.isSerialFollowup(tool, isRunning) && sessionConfig?.supportsSteer != true
                val hasPayloadNow = !resolving && busyPicker == null && (text.isNotBlank() || quotedMessage != null || pendingAttachments.isNotEmpty())
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!composerExpanded) attachmentButton()
                    TextField(
                        value = fieldState,
                        onValueChange = { next ->
                            val delta = next.text.length - fieldState.text.length
                            avatarController?.onType(delta, next.text, next.selection.end)
                            autocompleteDismissed = false
                            SessionDraftCache.put(draftKey, next.text)
                            fieldState = next
                            val nextSlash = extractLeadingSlashQuery(next.text)
                            val nextAt = if (nextSlash == null) {
                                COMPOSER_AT_MENTION_REGEX.find(next.text)?.groupValues?.getOrNull(1)
                            } else {
                                null
                            }
                            if (nextAt != null && nextAt != atQuery) {
                                onSearchFiles(nextAt)
                            }
                        },
                        placeholder = {
                            val pendingApprovalNow = pendingRuntimeRequests.any { it.kind == RuntimeRequestKindUi.APPROVAL }
                            val pendingInputNow = topUserInput?.blocking == true
                            Text(
                                text = when {
                                    pendingApprovalNow -> tr(R.string.docklet_enter_feedback_to_reject_and_guide)
                                    pendingInputNow && topUserInput.composerQuestion() == null -> tr(R.string.docklet_answer_in_the_card)
                                    pendingInputNow -> tr(R.string.docklet_type_a_direct_answer_to_the)
                                    isRunning -> tr(R.string.docklet_add_more_instructions)
                                    else -> tr(R.string.docklet_enter_a_prompt)
                                },
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
                                maxLines = if (composerExpanded) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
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
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                        keyboardActions = KeyboardActions.Default,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp, max = 112.dp)
                            .padding(horizontal = if (composerExpanded) 4.dp else 0.dp)
                            .focusRequester(composerFocusRequester)
                            .onFocusChanged {
                                if (it.isFocused) autocompleteDismissed = false
                                composerFocused = it.isFocused
                                onFocusChanged(it.isFocused)
                            },
                    )
                    // Idle: the send affordance rides the field's own row and the action row is gone.
                    if (!composerExpanded) {
                        ComposerTrailingControls(
                            isRunning = isRunning,
                            interrupting = interruptingTurn,
                            hasPayload = hasPayloadNow,
                            onSend = { dispatchSend() },
                            onQueue = if (queueEnabled) ({ dispatchSend(queue = true) }) else null,
                            queueOnly = queueOnly,
                            onInterrupt = onInterruptTurn,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = composerExpanded,
                    enter = expandVertically(animationSpec = tween(SidekickMotion.Swap, easing = FastOutSlowInEasing)) +
                        fadeIn(animationSpec = tween(160)),
                    exit = shrinkVertically(animationSpec = tween(SidekickMotion.Control, easing = FastOutSlowInEasing)) +
                        fadeOut(animationSpec = tween(120)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        attachmentButton()
                        if (sessionConfig != null) {
                            ComposerConfigIcon(
                                config = sessionConfig,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpenSettingsSheet("") },
                            )
                        } else Spacer(Modifier.weight(1f))
                        if (sendingFiles) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp).semantics { contentDescription = tr(R.string.docklet_sending_attachments) },
                                    strokeWidth = 2.dp,
                                )
                            }
                        } else ComposerTrailingControls(
                            isRunning = isRunning,
                            interrupting = interruptingTurn,
                            hasPayload = hasPayloadNow,
                            onSend = { dispatchSend() },
                            onQueue = if (queueEnabled) ({ dispatchSend(queue = true) }) else null,
                            queueOnly = queueOnly,
                            onInterrupt = onInterruptTurn,
                        )
                    }
                }
            }
        }
    }

    if (showMediaSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMediaSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(pickerHint ?: tr(R.string.docklet_add_to, ToolVisuals.label(tool)),
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge)
                    Surface(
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
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = tr(R.string.docklet_end_to_end_encrypted_16_mib),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    listOf(
                        Triple(AttachmentIcons.Image, tr(R.string.docklet_image)) { openPicker(MediaKind.IMAGE) },
                        Triple(AttachmentIcons.Video, tr(R.string.docklet_video)) { openPicker(MediaKind.VIDEO) },
                        Triple(AttachmentIcons.Audio, tr(R.string.docklet_audio)) { openPicker(MediaKind.AUDIO) },
                        Triple(AttachmentIcons.Clipboard, tr(R.string.docklet_clipboard)) {
                            showMediaSheet = false
                            val clip = clipboard.getText()?.text
                            if (!clip.isNullOrEmpty()) {
                                fieldState = fieldState.insertPaste(clip)
                                SessionDraftCache.put(draftKey, fieldState.text)
                            }
                        },
                    ).forEach { (icon, label, action) ->
                        Surface(
                            onClick = {
                                SidekickHaptics.tick(view)
                                action()
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.5.dp, extras.hairline),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 68.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                HairlineDivider()
                MediaPickerTile(
                    icon = OpenFolderIcon,
                    title = tr(R.string.docklet_chat_app_files),
                    subtitle = tr(R.string.docklet_wechat_qq_feishu),
                    onClick = {
                        SidekickHaptics.tick(view)
                        showMediaSheet = false
                        showChatFileExplorer = true
                    },
                )
                HairlineDivider(Modifier.padding(start = 34.dp))
                MediaPickerTile(
                    icon = DocumentIcon,
                    title = tr(R.string.docklet_local_files),
                    subtitle = tr(R.string.docklet_pdf_documents_code_archives),
                    onClick = {
                        SidekickHaptics.tick(view)
                        openPicker(MediaKind.FILE)
                    },
                )
            }
        }
    }

    if (showChatFileExplorer) {
        ChatAppFileExplorerSheet(
            onDismiss = { showChatFileExplorer = false },
            onSelectFiles = { files ->
                onAddAttachments(files)
                showChatFileExplorer = false
            },
            onOpenSystemPicker = { openPicker(MediaKind.FILE) },
        )
    }
}

@Composable
internal fun ComposerTrailingControls(
    isRunning: Boolean,
    interrupting: Boolean = false,
    hasPayload: Boolean,
    onSend: () -> Unit,
    onInterrupt: () -> Unit,
    onQueue: (() -> Unit)? = null,
    queueOnly: Boolean = false,
    actionDescription: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val labelHeight = MaterialTheme.typography.labelLarge.lineHeight
    val faceSize = maxOf(36.dp, with(LocalDensity.current) { labelHeight.toDp() } + 8.dp)
    if (isRunning) {
        Box(contentAlignment = Alignment.Center) {
            if (interrupting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(faceSize + 6.dp).testTag("composer_stop_progress"),
                    strokeWidth = 2.dp,
                    color = colors.error,
                )
            }
            ComposerAction(
                tag = "composer_stop", description = actionDescription ?: tr(R.string.docklet_stop_generating), faceSize = faceSize,
                background = SessionStopStyle.background, heavy = true, onClick = onInterrupt,
            ) {
                Icon(SessionStopStyle.icon, null, Modifier.size(20.dp), tint = SessionStopStyle.foreground)
            }
        }
        AnimatedVisibility(
            visible = hasPayload,
            enter = expandHorizontally(tween(SidekickMotion.Control)) + fadeIn(tween(SidekickMotion.Control)),
            exit = shrinkHorizontally(tween(120)) + fadeOut(tween(100)),
        ) {
            val label = tr(if (queueOnly) R.string.docklet_queue_message else R.string.docklet_send_now)
            if (onQueue != null && hasPayload) {
                HoldSendButton(faceSize, label, onSend, onQueue, queueOnly)
            } else ComposerAction(
                tag = "composer_steer", description = if (queueOnly) label else tr(R.string.docklet_send_out_of_turn), faceSize = faceSize,
                enabled = hasPayload, background = colors.secondary, onClick = onSend,
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = label, maxLines = 1, softWrap = false,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSecondary,
                    )
                    Icon(Icons.Rounded.ArrowUpward, null, Modifier.size(20.dp), tint = colors.onSecondary)
                }
            }
        }
    } else {
        ComposerAction(
            tag = "composer_send", description = actionDescription ?: tr(R.string.docklet_send), faceSize = faceSize,
            enabled = hasPayload, onClick = onSend,
            background = colors.sendButtonBackground(hasPayload),
        ) {
            Icon(Icons.Rounded.ArrowUpward, null, Modifier.size(20.dp),
                tint = colors.sendButtonForeground(hasPayload))
        }
    }
}

// The target is at least 48 dp. Draw the ripple, background and press animation on the face only.
@Composable
private fun ComposerAction(
    tag: String,
    description: String,
    faceSize: androidx.compose.ui.unit.Dp,
    background: Color,
    enabled: Boolean = true,
    heavy: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var hapticFired by remember { mutableStateOf(false) }
    fun feedback() {
        if (heavy) SidekickHaptics.heavy(view) else SidekickHaptics.click(view)
    }
    LaunchedEffect(pressed, enabled) {
        if (pressed && enabled) {
            feedback()
            hapticFired = true
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = tween(SidekickMotion.Press),
        label = tag + "_scale",
    )
    Box(
        modifier = Modifier
            .height(faceSize + 12.dp)
            .testTag(tag + "_button")
            .semantics { contentDescription = description }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    if (!hapticFired) feedback()
                    hapticFired = false
                    onClick()
                },
            )
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.height(faceSize).widthIn(min = faceSize)
                .testTag(tag + "_face")
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(background)
                .indication(interaction, ripple(bounded = true)),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

@Composable
internal fun PendingAttachmentChip(
    att: PendingAttachment,
    onRemove: () -> Unit,
    enabled: Boolean = true,
    onPreview: (() -> Unit)? = null,
) {
    val notifyUser = rememberSessionNotice()
    val previewContext = androidx.compose.ui.platform.LocalContext.current
    val icon = att.kind.icon
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp).clickable {
                if (onPreview != null) onPreview()
                else openWithFallback(previewContext, android.net.Uri.parse(att.uri), att.mimeType)?.let(notifyUser)
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = att.kind.label,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(16.dp),
            )
            Column(
                modifier = Modifier
                    .widthIn(max = 140.dp)
                    .padding(vertical = 6.dp),
            ) {
                Text(
                    text = att.name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        if (att.sizeBytes > 0) append(formatByteSize(att.sizeBytes)).append(" · ")
                        append(when {
                            att.uploadFailed -> tr(R.string.docklet_failed_send_again_to_retry)
                            att.uploadedRelPath != null -> tr(R.string.docklet_uploaded)
                            att.uploadPercent != null -> tr(R.string.docklet_uploading, att.uploadPercent)
                            else -> att.kind.label
                        })
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (att.uploadFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRemove, enabled = enabled && att.uploadPercent == null) {
                Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_remove_attachment), modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun MediaPickerTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun KeycapChip(
    label: String,
    danger: Boolean,
    onClick: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "keycap_scale",
    )

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Button,
                onClick = {
                    if (!hapticFiredOnPress) {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                    hapticFiredOnPress = false
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (danger) extras.keycapDangerBg else extras.keycapBg,
            border = BorderStroke(
                width = if (pressed) 1.5.dp else 1.dp,
                color = when {
                    danger -> MaterialTheme.colorScheme.error.copy(alpha = if (pressed) 0.85f else 0.45f)
                    pressed -> MaterialTheme.colorScheme.primary
                    else -> extras.keycapBorder
                },
            ),
            modifier = Modifier.graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 30.dp)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = if (danger) extras.keycapDangerText else extras.keycapText,
                )
            }
        }
    }
}

internal fun extractLeadingSlashQuery(text: String): String? {
    if (text.contains('\n') || !text.startsWith("/")) return null
    val rest = text.removePrefix("/")
    return if (rest.none { it.isWhitespace() }) rest else null
}

private fun QuotedMessage.displayExcerpt(): String =
    excerpt.ifBlank { if (mediaThumbnailB64.isNullOrBlank()) tr(R.string.docklet_quote_message) else tr(R.string.docklet_image_2) }

internal fun formatMessageWithQuote(quote: QuotedMessage?, text: String): String {
    val body = text.trim()
    if (quote == null) return text
    val line = "> [${quote.author}]: ${quote.displayExcerpt().replace('\n', ' ').trim()}"
    return if (body.isEmpty()) line else "$line\n\n$text"
}

@Composable
private fun PendingQuoteChip(
    quote: QuotedMessage,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var preview by remember(quote) { mutableStateOf(false) }
    val thumb = quote.mediaThumbnailB64
    val bitmap = if (thumb.isNullOrBlank()) null else androidx.compose.runtime.key(thumb) {
        produceState<ImageBitmap?>(null) {
            value = withContext(Dispatchers.Default) {
                decodeMediaBitmap(null, null, thumb, maxDim = 256)
            }
        }.value
    }
    val excerpt = quote.displayExcerpt()
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f)
                    .clickable(onClickLabel = tr(R.string.docklet_view_quote)) { preview = true }
                    .heightIn(min = 48.dp).padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (bitmap != null) {
                    Image(bitmap, tr(R.string.docklet_image_in_quote), Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)),
                        contentScale = ContentScale.Crop)
                } else {
                    Icon(ActionIcons.Quote, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
                }
                Column(Modifier.weight(1f)) {
                    Text(tr(R.string.docklet_quote_2, quote.author), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(excerpt, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = onClear) {
                Icon(Icons.Rounded.Close, tr(R.string.docklet_remove_quote), Modifier.size(16.dp))
            }
        }
    }
    if (preview) QuotePreviewDialog(quote.author, excerpt, bitmap) { preview = false }
}

@Composable
internal fun QuotePreviewDialog(
    author: String,
    excerpt: String,
    bitmap: ImageBitmap? = null,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.docklet_quote_2, author), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bitmap != null) Image(bitmap, tr(R.string.docklet_image_in_quote), Modifier.heightIn(max = 160.dp))
                Text(excerpt)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.docklet_close)) } },
    )
}

@Composable
private fun SlashCommandAutocompleteSheet(
    tool: String,
    commands: List<SlashCommandSuggestion>,
    livePtyMode: Boolean,
    allowPty: Boolean,
    screenLines: List<AnsiLine>,
    onToggleLivePty: () -> Unit,
    onSelectCommand: (SlashCommandSuggestion) -> Unit,
    onSendKey: (Key) -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = TerminalIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (livePtyMode) tr(R.string.docklet_live_terminal_menu, ToolVisuals.label(tool))
                        else tr(R.string.docklet_command, ToolVisuals.label(tool)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (allowPty) TextButton(
                    onClick = onToggleLivePty,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = if (livePtyMode) tr(R.string.docklet_back_to_list) else tr(R.string.docklet_live_terminal),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            HairlineDivider()
            if (livePtyMode) {
                val tailLines = remember(screenLines) {
                    screenLines
                        .map { l -> l.spans.joinToString("") { it.text }.trimEnd() }
                        .filter { it.isNotBlank() }
                        .takeLast(8)
                }
                Surface(
                    color = extras.terminalBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (tailLines.isEmpty()) tr(R.string.docklet_sent_to_terminal_waiting_for_pty)
                        else tailLines.joinToString("\n"),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = extras.terminalFg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        "↑" to Key.KEY_UP,
                        "↓" to Key.KEY_DOWN,
                        "Tab" to Key.KEY_TAB,
                        "⏎" to Key.KEY_ENTER,
                        "Esc" to Key.KEY_ESCAPE,
                    ).forEach { (label, key) ->
                        KeycapChip(label = label, danger = false, onClick = { onSendKey(key) })
                    }
                }
            } else if (commands.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = tr(R.string.docklet_no_matching_commands),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        onClick = onToggleLivePty,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = tr(R.string.docklet_switch_to_terminal),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 150.dp),
                ) {
                    itemsIndexed(commands, key = { _, c -> "${c.source}_${c.name}" }) { idx, cmd ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onSelectCommand(cmd) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "/${cmd.name}",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (cmd.argsHint.isNotBlank()) {
                                        Text(
                                            text = cmd.argsHint,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                if (cmd.description.isNotBlank()) {
                                    Text(
                                        text = cmd.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Text(
                                text = cmd.source.tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (idx < commands.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileMentionAutocompleteSheet(
    files: List<WorkspaceFileSuggestion>,
    onSelectFile: (WorkspaceFileSuggestion) -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = tr(R.string.docklet_quote_workspace_file),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            HairlineDivider()
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 150.dp),
            ) {
                itemsIndexed(files, key = { _, f -> f.relPath }) { idx, file ->
                    val name = file.relPath.substringAfterLast('/')
                    val parent = file.relPath.substringBeforeLast('/', "")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onSelectFile(file) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = DocumentIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (parent.isNotBlank()) {
                                Text(
                                    text = parent,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (file.sizeBytes > 0L) {
                            Text(
                                text = formatByteSize(file.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (idx < files.lastIndex) {
                        HairlineDivider(Modifier.padding(start = 40.dp))
                    }
                }
            }
        }
    }
}

internal fun resolvePendingAttachment(
    context: Context,
    uri: Uri,
    kind: MediaKind?,
    defaultMime: String,
): PendingAttachment {
    var name = uri.lastPathSegment ?: "attachment"
    var size = 0L
    val rawMime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { if (it.isNotBlank()) name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
    }
    val mime = rawMime.ifBlank { inferMimeTypeFromName(name, defaultMime) }
    return PendingAttachment(
        id = UUID.randomUUID().toString(),
        uri = uri.toString(),
        name = name,
        mimeType = mime,
        sizeBytes = size,
        kind = kind ?: inferMediaKind(mime, name),
    )
}

internal fun formatByteSize(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KiB"
    else -> String.format(Locale.US, "%.1f MiB", bytes / (1024.0 * 1024.0))
}

internal fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
