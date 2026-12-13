package dev.ddgrcf.sidekick.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
    workspaceContext: dev.ddgrcf.sidekick.vm.WorkspaceContextUi? = null,
    turnStartedMs: Long? = null,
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

    var cachedQuote by remember { mutableStateOf(quotedMessage) }
    var lastFocusedQuote by remember { mutableStateOf(quotedMessage) }
    if (quotedMessage != null && cachedQuote != quotedMessage) {
        cachedQuote = quotedMessage
    }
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
        val hint = if (resolving) "正在读取附件…" else busyPicker?.let { "正在打开${it.label}选择器…" }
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
                notifyUser("无法打开选择器，请检查系统文件应用")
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

    fun dispatchSend() {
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
            pendingRuntimeRequests.firstOrNull { it.kind == RuntimeRequestKindUi.USER_INPUT }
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
                val qid = pendingUserInput.questions.firstOrNull()?.id ?: pendingUserInput.requestId
                onRespondUserInput(
                    pendingUserInput.requestId,
                    listOf(RuntimeAnswerInput(questionId = qid, customText = payload.trim())),
                    false,
                )
                livePtySlashMode = false
                onClearQuote()
                clearComposer()
            }
            pendingAttachments.isNotEmpty() && onSendAttachments != null -> {
                livePtySlashMode = false
                onSendAttachments(payload)
            }
            payload.isNotEmpty() || pendingAttachments.isNotEmpty() -> {
                onSendInput(if (isRpcSession) rpcPrompt(tool, payload, slashCommands) else payload, true)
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
                    val author = "待审批 · ${topApproval.toolName.ifBlank { "工具" }}"
                    onOpenBtw(QuotedMessage(author, excerpt), null)
                },
            )
        } else if (topUserInput != null) {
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
                    onOpenBtw(QuotedMessage("Agent 提问", excerpt), null)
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
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "上下文已用 $highCtxPercent%，建议压缩释放空间",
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
                        Text("压缩", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                    IconButton(
                        onClick = { highContextNudgeDismissed = true },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "忽略提示",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = pendingAttachments.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (pendingAttachments.size > 1) item {
                    Column(Modifier.padding(6.dp)) {
                        Text("${pendingAttachments.size} 个附件", style = MaterialTheme.typography.labelMedium)
                        Text(formatByteSize(pendingAttachments.sumOf { it.sizeBytes.coerceAtLeast(0L) }),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                items(pendingAttachments, key = { it.id }) { att ->
                    PendingAttachmentChip(att = att, onRemove = { onRemoveAttachment(att.id) })
                }
            }
        }

        // Composer: one line when idle (field + send), and a bottom action row once the user is
        // typing. The send affordance always sits on the last row so a prompt that grew to four
        // lines can never lift it into the air.
        val composerExpanded = composerFocused || text.isNotEmpty() ||
            pendingAttachments.isNotEmpty() || quotedMessage != null
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, extras.hairline),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val renderedQuote = quotedMessage ?: cachedQuote
                AnimatedVisibility(
                    visible = quotedMessage != null,
                    enter = expandVertically(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                        fadeIn(animationSpec = tween(160)),
                    exit = shrinkVertically(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                        fadeOut(animationSpec = tween(120)),
                ) {
                    renderedQuote?.let { quote ->
                        QuotedMessageBanner(
                            quote = quote,
                            onClear = onClearQuote,
                        )
                    }
                }
                val hasPayloadNow = !resolving && busyPicker == null && (text.isNotEmpty() || quotedMessage != null || pendingAttachments.isNotEmpty())
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextField(
                        value = fieldState,
                        onValueChange = { next ->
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
                            val pendingInputNow = !pendingApprovalNow && pendingRuntimeRequests.any { it.kind == RuntimeRequestKindUi.USER_INPUT }
                            Text(
                                text = when {
                                    pendingApprovalNow -> "输入反馈以拒绝并引导 Agent…"
                                    pendingInputNow -> "输入文字直接回复当前提问…"
                                    isRunning -> "运行中，输入内容可插队引导…"
                                    else -> "输入指令…"
                                },
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp),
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
                            .padding(start = 8.dp, end = if (composerExpanded) 8.dp else 0.dp, top = 2.dp)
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
                            onInterrupt = onInterruptTurn,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = composerExpanded,
                    enter = expandVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                        fadeIn(animationSpec = tween(160)),
                    exit = shrinkVertically(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                        fadeOut(animationSpec = tween(120)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                                contentDescription = "添加附件",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (sessionConfig != null) {
                            ComposerConfigIcon(
                                config = sessionConfig,
                                onClick = { onOpenSettingsSheet("") },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (sendingFiles) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp).semantics { contentDescription = "正在发送附件" },
                                    strokeWidth = 2.dp,
                                )
                            }
                        } else ComposerTrailingControls(
                            isRunning = isRunning,
                            interrupting = interruptingTurn,
                            hasPayload = hasPayloadNow,
                            onSend = { dispatchSend() },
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
                    Text(pickerHint ?: "添加到 ${ToolVisuals.label(tool)}",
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
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "端到端加密 · ≤16 MiB",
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
                        Triple(Icons.Rounded.Image, "图片") { openPicker(MediaKind.IMAGE) },
                        Triple(Icons.Rounded.Videocam, "视频") { openPicker(MediaKind.VIDEO) },
                        Triple(Icons.Rounded.AudioFile, "音频") { openPicker(MediaKind.AUDIO) },
                        Triple(Icons.Rounded.ContentPaste, "剪贴板") {
                            showMediaSheet = false
                            val clip = clipboard.getText()?.text
                            if (!clip.isNullOrEmpty()) updateText(text + clip)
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
                                    tint = MaterialTheme.colorScheme.primary,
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
                    icon = Icons.Rounded.FolderOpen,
                    title = "聊天软件文件",
                    subtitle = "微信 · QQ · 飞书",
                    onClick = {
                        SidekickHaptics.tick(view)
                        showMediaSheet = false
                        showChatFileExplorer = true
                    },
                )
                HairlineDivider(Modifier.padding(start = 34.dp))
                MediaPickerTile(
                    icon = Icons.Rounded.Description,
                    title = "本地文件",
                    subtitle = "PDF · 文档 · 代码 · 压缩包",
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
private fun ComposerTrailingControls(
    isRunning: Boolean,
    interrupting: Boolean = false,
    hasPayload: Boolean,
    onSend: () -> Unit,
    onInterrupt: () -> Unit,
) {
    if (isRunning) {
        ComposerStopButton(interrupting = interrupting, onClick = onInterrupt)
        if (hasPayload) {
            Spacer(Modifier.width(4.dp))
            val view = LocalView.current
            val steerInteraction = remember { MutableInteractionSource() }
            val steerPressed by steerInteraction.collectIsPressedAsState()
            var steerHapticFired by remember { mutableStateOf(false) }
            LaunchedEffect(steerPressed) {
                if (steerPressed) {
                    SidekickHaptics.click(view)
                    steerHapticFired = true
                }
            }
            val steerScale by animateFloatAsState(
                targetValue = if (steerPressed) 0.92f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessHigh,
                ),
                label = "composer_steer_scale",
            )
            Surface(
                onClick = {
                    if (!steerHapticFired) {
                        SidekickHaptics.click(view)
                    }
                    steerHapticFired = false
                    onSend()
                },
                interactionSource = steerInteraction,
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .graphicsLayer {
                        scaleX = steerScale
                        scaleY = steerScale
                    }
                    .semantics { contentDescription = "插队发送" }
                    .testTag("composer_steer_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "插队",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    } else {
        ComposerSendButton(
            enabled = hasPayload,
            onClick = onSend,
            modifier = Modifier.testTag("composer_send_button"),
        )
    }
}

@Composable
private fun ComposerSendButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed, enabled) {
        if (pressed && enabled) {
            SidekickHaptics.click(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "composer_send_scale",
    )

    val bg = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                enabled = enabled,
                onClick = {
                    if (!hapticFiredOnPress && enabled) {
                        SidekickHaptics.click(view)
                    }
                    hapticFiredOnPress = false
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = bg,
            modifier = Modifier
                .size(36.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .alpha(if (enabled) 1f else 0.45f),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = "发送",
                    tint = fg,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun ComposerStopButton(
    interrupting: Boolean = false,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            SidekickHaptics.heavy(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "composer_stop_scale",
    )

    Box(
        modifier = Modifier.size(44.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (interrupting) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(42.dp)
                    .testTag("composer_stop_progress"),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .testTag("composer_stop_button")
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                    onClick = {
                        if (!hapticFiredOnPress) {
                            SidekickHaptics.heavy(view)
                        }
                        hapticFiredOnPress = false
                        onClick()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .size(36.dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "停止生成",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingAttachmentChip(
    att: PendingAttachment,
    onRemove: () -> Unit,
) {
    val notifyUser = rememberSessionNotice()
    val previewContext = androidx.compose.ui.platform.LocalContext.current
    val icon = when (att.kind) {
        MediaKind.IMAGE -> Icons.Rounded.Image
        MediaKind.VIDEO -> Icons.Rounded.Videocam
        MediaKind.AUDIO -> Icons.Rounded.AudioFile
        MediaKind.FILE -> Icons.Rounded.Description
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp).clickable {
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(android.net.Uri.parse(att.uri), att.mimeType)
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { previewContext.startActivity(intent) }
                    .onFailure { notifyUser("暂时无法预览该附件") }
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = att.kind.label,
                tint = MaterialTheme.colorScheme.primary,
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
                            att.uploadFailed -> "失败 · 重新发送可重试"
                            att.uploadedRelPath != null -> "已上传"
                            att.uploadPercent != null -> "上传 ${att.uploadPercent}%"
                            else -> att.kind.label
                        })
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (att.uploadFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRemove, enabled = att.uploadPercent == null) {
                Icon(Icons.Rounded.Close, contentDescription = "移除附件", modifier = Modifier.size(16.dp))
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
            tint = MaterialTheme.colorScheme.primary,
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
        targetValue = if (pressed) 0.92f else 1f,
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

internal fun formatMessageWithQuote(quote: QuotedMessage?, text: String): String {
    val body = text.trim()
    if (quote == null) return text
    val line = "> [${quote.author}]: ${quote.excerpt.replace('\n', ' ').trim()}"
    return if (body.isEmpty()) line else "$line\n\n$text"
}

@Composable
private fun QuotedMessageBanner(
    quote: QuotedMessage,
    onClear: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    var expanded by remember(quote.author, quote.excerpt) { mutableStateOf(false) }
    var isTruncated by remember(quote.author, quote.excerpt) { mutableStateOf(false) }
    val canToggle = isTruncated || expanded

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
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
            )
            Spacer(Modifier.width(10.dp))
            val quoteThumbB64 = quote.mediaThumbnailB64
            if (!quoteThumbB64.isNullOrBlank()) {
                val thumbBmp = remember(quoteThumbB64) {
                    decodeMediaBitmap(localPath = null, localUri = null, thumbnailB64 = quoteThumbB64, maxDim = 256)
                }
                if (thumbBmp != null) {
                    Image(
                        bitmap = thumbBmp,
                        contentDescription = "引用中的图片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (canToggle) {
                            Modifier.clickable { expanded = !expanded }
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
                        text = "引用 ${quote.author}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (canToggle) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "收起引用预览" else "展开引用预览",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                if (quote.excerpt.isNotBlank()) {
                    Text(
                        text = quote.excerpt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (!expanded) {
                                isTruncated = result.hasVisualOverflow
                            }
                        },
                    )
                }
            }
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "取消引用",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
    }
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
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (livePtyMode) "终端实时菜单 · ${ToolVisuals.label(tool)}"
                        else "命令 · ${ToolVisuals.label(tool)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (allowPty) TextButton(
                    onClick = onToggleLivePty,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = if (livePtyMode) "返回列表" else "终端实时 >_",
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
                        text = if (tailLines.isEmpty()) "已向终端输入 /，等待 PTY 补全菜单输出…"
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
                        text = "无匹配命令",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        onClick = onToggleLivePty,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = "切换到终端 >_",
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
                text = "引用工作区文件",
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
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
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

private fun resolvePendingAttachment(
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
