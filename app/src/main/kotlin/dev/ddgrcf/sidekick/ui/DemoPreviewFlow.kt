package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalContext
import dev.ddgrcf.sidekick.core.ansi.AnsiLine
import dev.ddgrcf.sidekick.core.ansi.AnsiParser
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.RelayDevice
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.vm.MediaKind
import dev.ddgrcf.sidekick.vm.PendingAttachment
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import dev.ddgrcf.sidekick.core.relay.QrPairingPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.PI
import kotlin.math.sin

@Serializable
private sealed interface DemoPage {
    @Serializable
    data object Home : DemoPage

    @Serializable
    data class Bridge(val name: String) : DemoPage

    @Serializable
    data object Pair : DemoPage

    @Serializable
    data class Session(
        val sid: String,
        val tool: String,
        val title: String,
        val structured: Boolean,
    ) : DemoPage

    @Serializable
    data object Settings : DemoPage
}

@Serializable
private data class SavedDemoMessage(
    val bridgeId: String,
    val convId: String,
    val seq: Long,
    val role: String,
    val partsJson: String,
    val createdMs: Long,
    val model: String? = null,
)

@Serializable
private data class SavedDemoAttachment(
    val id: String,
    val uri: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kindName: String,
    val durationMs: Long = 0L,
)

@Composable
fun DemoPreviewFlow(
    themeModeKey: String,
    onSetThemeMode: (String) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val json = remember { Json { ignoreUnknownKeys = true } }
    var page by rememberSaveable(
        stateSaver = Saver<DemoPage, String>(
            save = { json.encodeToString(DemoPage.serializer(), it) },
            restore = { raw ->
                runCatching { json.decodeFromString(DemoPage.serializer(), raw) }
                    .getOrDefault(DemoPage.Home)
            },
        ),
    ) { mutableStateOf(DemoPage.Home) }
    val messages = rememberSaveable(
        saver = listSaver<SnapshotStateList<MessageEntity>, String>(
            save = { list ->
                list.drop(DemoSampleData.initialMessages.size).map { m ->
                    json.encodeToString(
                        SavedDemoMessage(
                            bridgeId = m.bridgeId,
                            convId = m.convId,
                            seq = m.seq,
                            role = m.role,
                            partsJson = m.partsJson,
                            createdMs = m.createdMs,
                            model = m.model,
                        ),
                    )
                }
            },
            restore = { saved ->
                mutableStateListOf<MessageEntity>().apply {
                    addAll(DemoSampleData.initialMessages)
                    saved.forEach { raw ->
                        runCatching { json.decodeFromString<SavedDemoMessage>(raw) }.getOrNull()?.let { sm ->
                            add(
                                MessageEntity(
                                    bridgeId = sm.bridgeId,
                                    convId = sm.convId,
                                    seq = sm.seq,
                                    role = sm.role,
                                    partsJson = sm.partsJson,
                                    createdMs = sm.createdMs,
                                    model = sm.model,
                                ),
                            )
                        }
                    }
                }
            },
        ),
    ) {
        mutableStateListOf<MessageEntity>().apply { addAll(DemoSampleData.initialMessages) }
    }
    val pendingAttachments = rememberSaveable(
        saver = listSaver<SnapshotStateList<PendingAttachment>, String>(
            save = { list ->
                list.map { a ->
                    json.encodeToString(
                        SavedDemoAttachment(
                            id = a.id,
                            uri = a.uri,
                            name = a.name,
                            mimeType = a.mimeType,
                            sizeBytes = a.sizeBytes,
                            kindName = a.kind.name,
                            durationMs = a.durationMs,
                        ),
                    )
                }
            },
            restore = { saved ->
                mutableStateListOf<PendingAttachment>().apply {
                    saved.forEach { raw ->
                        runCatching { json.decodeFromString<SavedDemoAttachment>(raw) }.getOrNull()?.let { sa ->
                            add(
                                PendingAttachment(
                                    id = sa.id,
                                    uri = sa.uri,
                                    name = sa.name,
                                    mimeType = sa.mimeType,
                                    sizeBytes = sa.sizeBytes,
                                    kind = runCatching { MediaKind.valueOf(sa.kindName) }.getOrDefault(MediaKind.IMAGE),
                                    durationMs = sa.durationMs,
                                ),
                            )
                        }
                    }
                }
            },
        ),
    ) { mutableStateListOf<PendingAttachment>() }
    val appendedTerminalLines = rememberSaveable(
        saver = listSaver<SnapshotStateList<String>, String>(
            save = { it.toList() },
            restore = { mutableStateListOf<String>().apply { addAll(it) } },
        ),
    ) { mutableStateListOf<String>() }
    val screenLines = remember(appendedTerminalLines.size) {
        if (appendedTerminalLines.isEmpty()) {
            DemoSampleData.terminalLines
        } else {
            DemoSampleData.terminalLines + appendedTerminalLines.flatMap { AnsiParser.parse(it) }
        }
    }
    var screenRevision by rememberSaveable { mutableLongStateOf(1L) }
    var fileQuery by remember { mutableStateOf("") }
    var demoToast by remember { mutableStateOf<String?>(null) }
    var pairStatus by rememberSaveable { mutableStateOf<String?>(null) }
    var pairIsError by rememberSaveable { mutableStateOf(false) }
    val filteredDemoFiles = remember(fileQuery) {
        val q = fileQuery.trim().lowercase()
        if (q.isEmpty()) DemoSampleData.sampleFiles
        else DemoSampleData.sampleFiles.filter { it.relPath.lowercase().contains(q) }
    }

    val demoBridges = remember {
        mutableStateListOf<RelayDevice>().apply { addAll(DemoSampleData.bridges) }
    }
    val demoFetchedMediaPaths = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(context) {
        val wavFile = withContext(Dispatchers.IO) { ensureDemoAudioWavFile(context) }
        if (wavFile != null) {
            demoFetchedMediaPaths["m-aud-1"] = wavFile.absolutePath
        }
    }

    BackHandler(enabled = page != DemoPage.Home) {
        page = when (val cur = page) {
            DemoPage.Home -> DemoPage.Home
            is DemoPage.Bridge -> DemoPage.Home
            DemoPage.Pair -> DemoPage.Home
            is DemoPage.Session -> DemoPage.Bridge(DemoSampleData.bridges.first().name)
            DemoPage.Settings -> DemoPage.Home
        }
    }

    when (val cur = page) {
        DemoPage.Home -> {
            HomeContent(
                connectionState = ConnectionState.CONNECTED,
                bridges = demoBridges,
                refreshing = false,
                error = null,
                isDemo = true,
                onRefresh = {},
                onOpenBridge = { dev -> page = DemoPage.Bridge(dev.name) },
                onOpenPair = {
                    pairStatus = null
                    pairIsError = false
                    page = DemoPage.Pair
                },
                onOpenSettings = { page = DemoPage.Settings },
                onDeleteBridge = { dev -> demoBridges.removeAll { it.id == dev.id } },
            )
        }
        DemoPage.Pair -> {
            PairContent(
                status = pairStatus,
                isError = pairIsError,
                busy = false,
                paired = false,
                isDemo = true,
                onBack = { page = DemoPage.Home },
                onPairQrJson = { raw ->
                    val qr = runCatching { json.decodeFromString<QrPairingPayload>(raw) }.getOrNull()
                    if (qr == null || qr.v != 1 || qr.eid.isBlank() || qr.psk.isBlank()) {
                        pairIsError = true
                        pairStatus = tr(R.string.docklet_the_scanned_code_is_not_a)
                    } else {
                        pairIsError = false
                        pairStatus = tr(R.string.docklet_pairing_qr_code_recognized_eid_connect, qr.eid)
                    }
                },
                onPairManualCode = { userCode, psk ->
                    if (psk.isBlank()) {
                        pairIsError = true
                        pairStatus = tr(R.string.docklet_missing_one_time_psk_handshake_without)
                    } else {
                        pairIsError = false
                        pairStatus = tr(R.string.docklet_demo_verification_passed_pairing_code, userCode.trim())
                    }
                },
            )
        }
        is DemoPage.Bridge -> {
            BridgeContent(
                bridgeName = cur.name,
                sessions = DemoSampleData.sessions,
                history = DemoSampleData.history,
                tools = DemoSampleData.tools,
                workspaces = DemoSampleData.workspaces,
                error = null,
                isDemo = true,
                onBack = { page = DemoPage.Home },
                onRefresh = {},
                onClickSession = { s ->
                    page = DemoPage.Session(
                        sid = s.sid,
                        tool = s.tool,
                        title = s.title ?: s.sid,
                        structured = DemoSampleData.tools.firstOrNull { it.name == s.tool }?.structured_history ?: true,
                    )
                },
                onClickHistory = { h ->
                    page = DemoPage.Session(
                        sid = h.liveSid ?: h.convId,
                        tool = h.tool,
                        title = h.title ?: h.convId,
                        structured = DemoSampleData.tools.firstOrNull { it.name == h.tool }?.structured_history ?: true,
                    )
                },
                onStartNew = { tool, cwd, onStarted ->
                    onStarted("$tool-demo", null)
                    page = DemoPage.Session(
                        sid = "$tool-demo",
                        tool = tool,
                        title = "$tool · ${cwd.substringAfterLast('/')}",
                        structured = DemoSampleData.tools.firstOrNull { it.name == tool }?.structured_history ?: true,
                    )
                },
            )
        }
        is DemoPage.Session -> {
            key(cur.sid) {
            val scope = rememberCoroutineScope()
            var demoStreamingDraft by remember { mutableStateOf(StreamingMessageState()) }
            var demoStreamJob by remember { mutableStateOf<Job?>(null) }
            SessionContent(
                sessionId = cur.sid,
                title = cur.title,
                tool = cur.tool,
                structuredHistory = cur.structured,
                connectionState = ConnectionState.CONNECTED,
                messages = messages.toList(),
                streamingDraft = demoStreamingDraft,
                decodeParts = DemoSampleData::decode,
                screenLines = screenLines,
                screenRevision = screenRevision,
                isDemo = true,
                pendingAttachments = pendingAttachments.toList(),
                fetchedMediaPaths = demoFetchedMediaPaths.toMap(),
                fileSuggestions = filteredDemoFiles,
                slashCommands = remember(cur.tool) { DemoSampleData.sampleCommands(cur.tool) },
                availableTools = DemoSampleData.tools,
                otherSessions = remember(cur.sid) { DemoSampleData.sessions.filter { it.sid != cur.sid } },
                onSearchFiles = { fileQuery = it },
                toast = demoToast,
                onClearToast = { demoToast = null },
                onBack = { page = DemoPage.Bridge(DemoSampleData.bridges.first().name) },
                onAddAttachments = { att -> pendingAttachments += att },
                onRemoveAttachment = { id -> pendingAttachments.removeAll { it.id == id } },
                onSendInput = { text, _ ->
                    val atts = pendingAttachments.toList()
                    if (atts.isNotEmpty()) {
                        pendingAttachments.clear()
                    }
                    if (text.isNotBlank() || atts.isNotEmpty()) {
                        val nextSeq = (messages.lastOrNull()?.seq ?: 0L) + 1L
                        val parts = buildList<UiPart> {
                            if (text.isNotBlank()) add(UiPart.Text(text))
                            atts.forEach { a ->
                                val thumb = if (a.kind == MediaKind.IMAGE) {
                                    readDemoImageThumbB64(context, a.uri)
                                } else {
                                    null
                                }
                                add(
                                    UiPart.Media(
                                        mediaId = a.id,
                                        kind = a.kind.name.lowercase(),
                                        mimeType = a.mimeType,
                                        name = a.name,
                                        sizeBytes = a.sizeBytes,
                                        durationMs = a.durationMs,
                                        localUri = a.uri,
                                        thumbnailB64 = thumb,
                                    ),
                                )
                            }
                        }
                        messages += MessageEntity(
                            bridgeId = DemoSampleData.bridges.first().id,
                            convId = "conv-codex-1",
                            seq = nextSeq,
                            role = "ROLE_USER",
                            partsJson = json.encodeToString(parts),
                            createdMs = System.currentTimeMillis(),
                            model = null,
                        )
                        if (text.isNotBlank()) {
                            screenRevision++
                            appendedTerminalLines += "\u001B[32m> $text\u001B[0m"
                            if (cur.structured) {
                                demoStreamJob?.cancel()
                                val speakerModel = when (cur.tool) {
                                    "codex" -> "gpt-5.1-codex"
                                    "claude" -> "claude-sonnet-4"
                                    "antigravity" -> "gemini-2.5-pro"
                                    else -> cur.tool
                                }
                                demoStreamingDraft = StreamingMessageState(
                                    active = true,
                                    text = "",
                                    model = speakerModel,
                                )
                                demoStreamJob = scope.launch {
                                    delay(160L)
                                    val fullReply = tr(R.string.docklet_received_analysis_is_streaming_in_chat, text.trim())
                                    val chunkSize = 5
                                    var pos = 0
                                    while (pos < fullReply.length) {
                                        pos = (pos + chunkSize).coerceAtMost(fullReply.length)
                                        demoStreamingDraft = demoStreamingDraft.copy(
                                            active = true,
                                            text = fullReply.substring(0, pos),
                                        )
                                        delay(28L)
                                    }
                                    delay(100L)
                                    val replySeq = (messages.lastOrNull()?.seq ?: 0L) + 1L
                                    messages += MessageEntity(
                                        bridgeId = DemoSampleData.bridges.first().id,
                                        convId = "conv-codex-1",
                                        seq = replySeq,
                                        role = "ROLE_ASSISTANT",
                                        partsJson = json.encodeToString(listOf<UiPart>(UiPart.Text(fullReply))),
                                        createdMs = System.currentTimeMillis(),
                                        model = speakerModel,
                                    )
                                    demoStreamingDraft = StreamingMessageState()
                                }
                            }
                        }
                        if (atts.isNotEmpty()) {
                            val tier = if (atts.any { it.usesBlobTier }) tr(R.string.docklet_encrypted_blob_2_mib) else tr(R.string.docklet_noise_direct_transfer_2_mib)
                            demoToast = quantity(R.plurals.docklet_demo_sending_media_attachments, atts.size, tier)
                        }
                    }
                },
                onSendKey = { key -> demoToast = tr(R.string.docklet_demo_key, key.name) },
                onFocusChanged = {},
                onHandoverSession = { targetTool, targetSid, note, includeCtx ->
                    val existing = targetSid?.let { tid -> DemoSampleData.sessions.firstOrNull { it.sid == tid } }
                    val nextSid = existing?.sid ?: "$targetTool-handover-${messages.size + 1}"
                    val nextTitle = existing?.title ?: tr(R.string.docklet_hand_off_work, ToolVisuals.label(targetTool))
                    val nextStructured = DemoSampleData.tools
                        .firstOrNull { it.name.equals(targetTool, ignoreCase = true) }
                        ?.structured_history ?: true
                    val handoverText = buildString {
                        appendLine("[Sidekick Handover]")
                        appendLine("source_agent: ${ToolVisuals.label(cur.tool)}")
                        appendLine("source_session_id: ${cur.sid}")
                        appendLine("target_agent: ${ToolVisuals.label(targetTool)}")
                        append("target_session_id: $nextSid")
                        if (note.isNotBlank()) {
                            append("\n\n")
                            append(note)
                        }
                        if (includeCtx) {
                            append(tr(R.string.docklet_n_recent_conversation_context_included))
                        }
                    }
                    val nextSeq = (messages.lastOrNull()?.seq ?: 0L) + 1L
                    messages += MessageEntity(
                        bridgeId = DemoSampleData.bridges.first().id,
                        convId = "conv-codex-1",
                        seq = nextSeq,
                        role = "ROLE_USER",
                        partsJson = json.encodeToString(listOf<UiPart>(UiPart.Text(handoverText))),
                        createdMs = System.currentTimeMillis(),
                        model = null,
                    )
                    screenRevision++
                    appendedTerminalLines += "\u001B[36m[Handover -> $targetTool] ${note.ifBlank { tr(R.string.docklet_hand_off_with_context) }}\u001B[0m"
                    page = DemoPage.Session(
                        sid = nextSid,
                        tool = targetTool,
                        title = nextTitle,
                        structured = nextStructured,
                    )
                    demoToast = tr(R.string.docklet_work_handed_off_to, ToolVisuals.label(targetTool))
                },
            )
            }
        }
        DemoPage.Settings -> {
            SettingsContent(
                themeModeKey = themeModeKey,
                relayUrl = "http://127.0.0.1:8080 (Demo)",
                deviceId = "demo-phone-device",
                devices = DemoSampleData.allDevices,
                otpauthUri = null,
                recoveryCodes = emptyList(),
                message = null,
                onBack = { page = DemoPage.Home },
                onSetThemeMode = onSetThemeMode,
                onEnrollTotp = {},
                onConfirmTotp = {},
                onDismissRecoveryCodes = {},
                onRevokeDevice = {},
                onLogout = onExit,
            )
        }
    }
}

private fun readDemoImageThumbB64(context: Context, uriStr: String): String? = runCatching {
    val uri = Uri.parse(uriStr)
    val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
    val maxDim = 720
    val scale = maxOf(decoded.width, decoded.height)
    val scaled = if (scale > maxDim) {
        val w = (decoded.width * maxDim / scale).coerceAtLeast(1)
        val h = (decoded.height * maxDim / scale).coerceAtLeast(1)
        Bitmap.createScaledBitmap(decoded, w, h, true)
    } else {
        decoded
    }
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
    Base64.getEncoder().encodeToString(out.toByteArray())
}.getOrNull()

private fun ensureDemoAudioWavFile(context: Context): File? = runCatching {
    val dir = File(context.cacheDir, "sidekick_media").apply { mkdirs() }
    val outFile = File(dir, "demo_voice_note.wav")
    if (outFile.exists() && outFile.length() > 1024L) {
        return@runCatching outFile
    }
    val sampleRate = 16_000
    val durationSec = 3.0
    val numSamples = (sampleRate * durationSec).toInt()
    val dataBytes = numSamples * 2
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray(Charsets.US_ASCII))
        putInt(36 + dataBytes)
        put("WAVE".toByteArray(Charsets.US_ASCII))
        put("fmt ".toByteArray(Charsets.US_ASCII))
        putInt(16) // PCM chunk size
        putShort(1) // PCM format
        putShort(1) // mono
        putInt(sampleRate)
        putInt(sampleRate * 2) // byte rate
        putShort(2) // block align
        putShort(16) // bits per sample
        put("data".toByteArray(Charsets.US_ASCII))
        putInt(dataBytes)
    }
    val pcm = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until numSamples) {
        val t = i.toDouble() / sampleRate
        val freq = when {
            t < 0.9 -> 440.0
            t < 1.8 -> 554.37
            else -> 659.25
        }
        val localT = (t % 0.9) / 0.9
        val envelope = sin(PI * localT).coerceAtLeast(0.0)
        val sample = (sin(2.0 * PI * freq * t) * 0.25 * envelope * Short.MAX_VALUE).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        pcm.putShort(sample.toShort())
    }
    FileOutputStream(outFile).use { fos ->
        fos.write(header.array())
        fos.write(pcm.array())
        fos.flush()
    }
    outFile
}.getOrNull()
