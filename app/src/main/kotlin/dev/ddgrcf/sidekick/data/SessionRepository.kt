package dev.ddgrcf.sidekick.data

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.PeerFrameEvent
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import dev.ddgrcf.sidekick.proto.v1.AgentDefault
import dev.ddgrcf.sidekick.proto.v1.MessageAnchor
import dev.ddgrcf.sidekick.proto.v1.ResetReason
import dev.ddgrcf.sidekick.proto.v1.RuntimeApproval
import dev.ddgrcf.sidekick.proto.v1.RuntimeAnswers
import dev.ddgrcf.sidekick.proto.v1.RuntimeCancel
import dev.ddgrcf.sidekick.proto.v1.NativeStart
import dev.ddgrcf.sidekick.proto.v1.AttachExisting
import dev.ddgrcf.sidekick.proto.v1.PtyStart
import dev.ddgrcf.sidekick.proto.v1.ClearAgentDefaultRequest
import dev.ddgrcf.sidekick.proto.v1.GetAgentDefaultRequest
import dev.ddgrcf.sidekick.proto.v1.SetAgentDefaultRequest
import dev.ddgrcf.sidekick.proto.v1.AddWorkspaceRequest
import dev.ddgrcf.sidekick.proto.v1.AddWorkspaceResponse
import dev.ddgrcf.sidekick.proto.v1.Backend
import dev.ddgrcf.sidekick.proto.v1.BrowseHostDirsRequest
import dev.ddgrcf.sidekick.proto.v1.BrowseHostDirsResponse
import dev.ddgrcf.sidekick.proto.v1.BtwMessage
import dev.ddgrcf.sidekick.proto.v1.BtwQueryRequest
import dev.ddgrcf.sidekick.proto.v1.BtwQueryResponse
import dev.ddgrcf.sidekick.proto.v1.CompactSessionRequest
import dev.ddgrcf.sidekick.proto.v1.CompactSessionResponse
import dev.ddgrcf.sidekick.proto.v1.FileEntry
import dev.ddgrcf.sidekick.proto.v1.Frame
import dev.ddgrcf.sidekick.proto.v1.GetMediaRequest
import dev.ddgrcf.sidekick.proto.v1.GetMessagesRequest
import dev.ddgrcf.sidekick.proto.v1.GetSessionConfigRequest
import dev.ddgrcf.sidekick.proto.v1.GetWorkspaceContextRequest
import dev.ddgrcf.sidekick.proto.v1.HandoverSessionRequest
import dev.ddgrcf.sidekick.proto.v1.Hello
import dev.ddgrcf.sidekick.proto.v1.HistoryEntry
import dev.ddgrcf.sidekick.proto.v1.InputRequest
import dev.ddgrcf.sidekick.proto.v1.InterruptTurnRequest
import dev.ddgrcf.sidekick.proto.v1.Key
import dev.ddgrcf.sidekick.proto.v1.KeysRequest
import dev.ddgrcf.sidekick.proto.v1.ListCommandsRequest
import dev.ddgrcf.sidekick.proto.v1.ListDirRequest
import dev.ddgrcf.sidekick.proto.v1.ListDirResponse
import dev.ddgrcf.sidekick.proto.v1.ListFilesRequest
import dev.ddgrcf.sidekick.proto.v1.ListHistoryRequest
import dev.ddgrcf.sidekick.proto.v1.ListSessionsRequest
import dev.ddgrcf.sidekick.proto.v1.MediaKind as ProtoMediaKind
import dev.ddgrcf.sidekick.proto.v1.Message
import dev.ddgrcf.sidekick.proto.v1.OpenInNvimRequest
import dev.ddgrcf.sidekick.proto.v1.OpenInNvimResponse
import dev.ddgrcf.sidekick.proto.v1.Presence
import dev.ddgrcf.sidekick.proto.v1.PresenceSource
import dev.ddgrcf.sidekick.proto.v1.PtyResizeRequest
import dev.ddgrcf.sidekick.proto.v1.PtyWriteRequest
import dev.ddgrcf.sidekick.proto.v1.QuotaInfo
import dev.ddgrcf.sidekick.proto.v1.ReadFileRequest
import dev.ddgrcf.sidekick.proto.v1.ReadFileResponse
import dev.ddgrcf.sidekick.proto.v1.RespondRuntimeRequest
import dev.ddgrcf.sidekick.proto.v1.RuntimeAnswer
import dev.ddgrcf.sidekick.proto.v1.RuntimeMode
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SessionConfig
import dev.ddgrcf.sidekick.proto.v1.SetSessionConfigRequest
import dev.ddgrcf.sidekick.proto.v1.SlashCommand
import dev.ddgrcf.sidekick.proto.v1.StartSessionRequest
import dev.ddgrcf.sidekick.proto.v1.StopSessionRequest
import dev.ddgrcf.sidekick.proto.v1.Stream
import dev.ddgrcf.sidekick.proto.v1.SubscribeRequest
import dev.ddgrcf.sidekick.proto.v1.SwitchToTerminalRequest
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.proto.v1.UnsubscribeRequest
import dev.ddgrcf.sidekick.proto.v1.UploadMediaRequest
import dev.ddgrcf.sidekick.proto.v1.Workspace
import dev.ddgrcf.sidekick.proto.v1.WorkspaceContext
import dev.ddgrcf.sidekick.service.AgentEventNotifier
import dev.ddgrcf.sidekick.util.ChatTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.toByteString
import okio.ByteString.Companion.toByteString
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
sealed interface UiPart {
    @Serializable
    data class Text(val text: String) : UiPart

    @Serializable
    data class Thinking(val text: String) : UiPart

    @Serializable
    data class ToolCall(val callId: String, val name: String, val inputJson: String, val status: String) : UiPart

    @Serializable
    data class ToolResult(val callId: String, val output: String, val isError: Boolean, val truncated: Boolean) : UiPart

    @Serializable
    data class SystemEvent(
        val kind: String,
        val title: String,
        val detail: String = "",
        val isError: Boolean = false,
    ) : UiPart

    @Serializable
    data class Media(
        val mediaId: String,
        val kind: String, // "image" | "video" | "audio"
        val mimeType: String,
        val name: String,
        val sizeBytes: Long = 0L,
        val width: Int = 0,
        val height: Int = 0,
        val durationMs: Long = 0L,
        val localUri: String? = null,
        val thumbnailB64: String? = null,
        val sha256Hex: String = "",
        /** Absolute path on the bridge host (empty from older bridges); enables path-exact link matching. */
        val path: String = "",
    ) : UiPart
}

/** Capability both ends must announce for chat identity fields to be mandatory. */
const val CHAT_IDENTITY_CAP = "chat_identity_v2"

/** Capability announced by bridge/phone when native live VT100 PTY streaming is supported. */
const val NATIVE_PTY_CAP = "native_pty_v1"

// A restarted runner can reuse a sequence for a different message, even
// when its new high-water mark is greater than the phone's cached maximum.
internal fun historyAnchorChanged(cached: MessageEntity, remote: MessageEntity): Boolean =
    cached.seq == remote.seq && (cached.role != remote.role ||
        (cached.createdMs > 0 && remote.createdMs > 0 && cached.createdMs != remote.createdMs))

@Singleton
class SessionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val socketManager: RelaySocketManager,
    private val db: SidekickDatabase,
    private val notifier: AgentEventNotifier,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val sessionBackends = java.util.concurrent.ConcurrentHashMap<String, Backend>()
    private val helloCache = java.util.concurrent.ConcurrentHashMap<String, Pair<List<ToolInfo>, List<Workspace>>>()
    private val bridgeCapsCache = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    private val _toolQuotasByBridge = MutableStateFlow<Map<String, Map<String, QuotaInfo>>>(emptyMap())
    private val uiPrefs by lazy { context.getSharedPreferences("sidekick_ui_prefs", Context.MODE_PRIVATE) }
    private val hiddenHistoryKeys by lazy {
        MutableStateFlow(uiPrefs.getStringSet("hidden_history_keys", emptySet())?.toSet() ?: emptySet())
    }

    private fun historyHideKey(bridgeId: String, convId: String): String = "$bridgeId::$convId"

    private fun saveHiddenHistoryKeys(next: Set<String>) {
        hiddenHistoryKeys.value = next
        uiPrefs.edit().putStringSet("hidden_history_keys", next).apply()
    }

    fun isRpcSession(bridgeId: String, sid: String): Boolean =
        sessionBackends["$bridgeId:$sid"] == Backend.BACKEND_RPC

    /**
     * Returns true/false when this session's backend has been observed from the server, or null
     * when unknown (e.g. cold cache) so an already-confirmed RPC state is not cleared by room ticks.
     */
    fun knownIsRpcSession(bridgeId: String, sid: String): Boolean? =
        sessionBackends["$bridgeId:$sid"]?.let { it == Backend.BACKEND_RPC }

    fun markRpcSession(bridgeId: String, sid: String) {
        if (bridgeId.isNotBlank() && sid.isNotBlank()) {
            sessionBackends["$bridgeId:$sid"] = Backend.BACKEND_RPC
        }
    }

    fun unmarkRpcSession(bridgeId: String, sid: String) {
        if (bridgeId.isNotBlank() && sid.isNotBlank()) {
            sessionBackends["$bridgeId:$sid"] = Backend.BACKEND_TMUX
        }
    }

    fun notifySessionOpened(bridgeId: String, sid: String) {
        notifier.onSessionOpened(bridgeId, sid)
    }

    private fun recordBackend(bridgeId: String, s: Session) {
        val k = "$bridgeId:${s.id}"
        if (s.backend != Backend.BACKEND_UNSPECIFIED) {
            sessionBackends[k] = s.backend
        }
    }

    val connectionState: StateFlow<ConnectionState> = socketManager.connectionState
    val events: SharedFlow<PeerFrameEvent> = socketManager.events

    fun observeSessions(bridgeId: String): Flow<List<SessionEntity>> =
        db.sessionDao().observeByBridge(bridgeId)

    fun observeHistory(bridgeId: String): Flow<List<HistoryEntity>> =
        db.historyDao().observeByBridge(bridgeId)

    fun observeMessages(bridgeId: String, convId: String): Flow<List<MessageEntity>> =
        db.messageDao().observeMessages(bridgeId, convId)

    fun decodeParts(partsJson: String): List<UiPart> =
        dev.ddgrcf.sidekick.ui.RenderCaches.getOrDecodeParts(partsJson) { raw ->
            runCatching { json.decodeFromString<List<UiPart>>(raw) }.getOrDefault(emptyList())
        }

    /** First cached user message of a session as one line of plain text ("" when unknown). */
    suspend fun firstUserText(bridgeId: String, convId: String, sid: String): String {
        val msg = db.messageDao().firstUserMessage(bridgeId, convId, sid) ?: return ""
        return decodeParts(msg.partsJson)
            .filterIsInstance<UiPart.Text>()
            .joinToString(" ") { it.text }
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun cachedTools(bridgeId: String): List<ToolInfo>? = helloCache[bridgeId]?.first

    fun cachedHello(bridgeId: String): Pair<List<ToolInfo>, List<Workspace>>? = helloCache[bridgeId]

    fun observeToolQuotas(bridgeId: String): Flow<Map<String, QuotaInfo>> =
        _toolQuotasByBridge.map { it[bridgeId].orEmpty() }

    internal fun mergeToolQuotas(bridgeId: String, incoming: Map<String, QuotaInfo>) {
        if (incoming.isEmpty()) return
        _toolQuotasByBridge.update { previous ->
            val cur = previous[bridgeId].orEmpty().toMutableMap()
            incoming.forEach { (k, v) ->
                val norm = k.trim().lowercase().let { if (it == "agy") "antigravity" else it }
                if (norm.isNotEmpty() && v.updated_unix_ms >= (cur[norm]?.updated_unix_ms ?: 0L)) cur[norm] = v
            }
            previous + (bridgeId to cur)
        }
    }

    suspend fun getCachedSession(bridgeId: String, sid: String): SessionEntity? =
        db.sessionDao().getOne(bridgeId, sid)

    suspend fun hello(bridgeId: String): Pair<List<ToolInfo>, List<Workspace>> {
        val resp = socketManager.hello(bridgeId)
        val h = resp.hello
            ?: throw IllegalStateException("桥未返回 Hello，无法确认协议能力")
        // No fallback: without chat identity (conversation id, turn id, draft
        // revision, event seq) a transcript silently mixes conversations, so an
        // older bridge is refused here instead of being served half-correctly.
        if (CHAT_IDENTITY_CAP !in h.capabilities) {
            ChatTrace.e(
                "hello",
                "bridge=${bridgeId.take(8)} does not announce $CHAT_IDENTITY_CAP " +
                    "(agent='${h.agent}' caps=${h.capabilities})",
            )
            throw IllegalStateException("桥版本过旧：不支持 $CHAT_IDENTITY_CAP，请升级 sidekick-bridge")
        }
        val result = (h.tools ?: emptyList()) to (h.workspaces ?: emptyList())
        helloCache[bridgeId] = result
        bridgeCapsCache[bridgeId] = h.capabilities.toSet()
        val helloQuotas = buildMap<String, QuotaInfo> {
            result.first.forEach { t ->
                t.quota?.let { q -> put(t.name, q) }
            }
        }
        mergeToolQuotas(bridgeId, helloQuotas)
        ChatTrace.i("hello", "bridge=${bridgeId.take(8)} agent='${h.agent}' caps=${h.capabilities}")
        return result
    }

    /**
     * Pulls provider quota snapshots only. Quota warmup on the bridge is asynchronous, so a client
     * that just entered a session re-asks without paying for a full session-list refresh.
     */
    suspend fun refreshToolQuotas(bridgeId: String) {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(id = id, list_sessions = ListSessionsRequest(quotas_only = true))
        }
        resp.sessions?.tool_quotas?.let { mergeToolQuotas(bridgeId, it) }
    }

    suspend fun refreshSessions(bridgeId: String): List<Session> {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(id = id, list_sessions = ListSessionsRequest())
        }
        resp.sessions?.tool_quotas?.let { mergeToolQuotas(bridgeId, it) }
        val list = resp.sessions?.sessions ?: emptyList()
        list.forEach { recordBackend(bridgeId, it) }
        notifier.seedFromSessions(bridgeId, list)
        val now = System.currentTimeMillis()
        db.sessionDao().replaceByBridge(bridgeId, list.map { s -> s.toEntity(bridgeId, now) })
        return list
    }

    suspend fun refreshHistory(bridgeId: String, tool: String = "", cwd: String = ""): List<HistoryEntry> {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(id = id, list_history = ListHistoryRequest(tool = tool, cwd = cwd, limit = 100))
        }
        val entries = resp.history?.entries ?: emptyList()
        val hidden = hiddenHistoryKeys.value
        db.historyDao().replaceByBridge(
            bridgeId,
            entries.mapNotNull { e ->
                val cid = e.conversation?.id ?: return@mapNotNull null
                if (historyHideKey(bridgeId, cid) in hidden) return@mapNotNull null
                HistoryEntity(
                    bridgeId = bridgeId,
                    convId = cid,
                    tool = e.tool,
                    cwd = e.cwd,
                    title = e.title.ifEmpty { null },
                    preview = e.preview.ifEmpty { null },
                    updatedMs = e.updated_unix_ms,
                    liveSid = e.session_id.ifEmpty { null },
                )
            },
        )
        return entries
    }

    fun observeMessagesBySid(bridgeId: String, sid: String): Flow<List<MessageEntity>> =
        db.messageDao().observeMessagesBySid(bridgeId, sid)

    /** Conversation ids currently holding rows for one session (>1 means an unfinished rebind). */
    suspend fun convIdsForSid(bridgeId: String, sid: String): List<String> =
        db.messageDao().convIdsForSid(bridgeId, sid)

    /** Session ids currently holding rows for one conversation (>1 means cross-talk or stale cache). */
    suspend fun sidsForConv(bridgeId: String, convId: String): List<String> =
        db.messageDao().sidsForConv(bridgeId, convId)

    /** Re-home cached rows after the provider conversation id becomes known. */
    suspend fun rebindConversation(bridgeId: String, sid: String, fromConvId: String, toConvId: String) {
        if (fromConvId.isBlank() || toConvId.isBlank() || fromConvId == toConvId) return
        val before = runCatching { db.messageDao().convIdsForSid(bridgeId, sid) }.getOrDefault(emptyList())
        db.messageDao().rebindConversation(bridgeId, sid, fromConvId, toConvId)
        // The title/digest row written while the conversation id was unknown belongs to the chat
        // that was running then, which is exactly what this rebind is moving away from. Keeping it
        // let the old text reappear as the new chat's title through any sid fallback.
        if (fromConvId.startsWith("_pending_")) {
            runCatching { db.sessionAiMetaDao().deleteByKey(bridgeId, fromConvId) }
            runCatching { db.sessionAiMetaDao().deleteByKey(bridgeId, sid) }
        }
        val after = runCatching { db.messageDao().convIdsForSid(bridgeId, sid) }.getOrDefault(emptyList())
        ChatTrace.i(
            "repo.rebind",
            "bridge=${bridgeId.take(8)} sid=$sid from=$fromConvId to=$toConvId convsBefore=$before convsAfter=$after",
        )
        if (after.size > 1) {
            ChatTrace.w(
                "repo.rebind",
                "sid=$sid still spans ${after.size} conversations after rebind: $after — rows under a " +
                    "conversation this session no longer owns will not be shown",
            )
        }
    }

    private val syncLocks = Array(64) { Mutex() }

    /**
     * Pulls the conversation tail.
     *
     * The first sync of a long transcript sends no cursor at all so the bridge answers with the
     * newest [FIRST_PAGE_LIMIT] messages; that is enough to paint the screen and costs a fraction
     * of downloading history nobody has scrolled to yet. Later syncs ask for everything after the
     * highest cached seq.
     */
    suspend fun fetchMessages(
        bridgeId: String,
        tool: String,
        convId: String,
        sid: String = "",
        forceTailRefresh: Boolean = false,
        replaceTail: Boolean = false,
    ): Boolean = syncLocks[(bridgeId.hashCode() * 31 + convId.hashCode()) and 63].withLock {
        fetchWindow(bridgeId, tool, convId, sid, forceTailRefresh, replaceTail)
    }

    private suspend fun fetchWindow(
        bridgeId: String, tool: String, convId: String, sid: String,
        forceTailRefresh: Boolean, replaceTail: Boolean,
    ): Boolean {
        val snapshot = db.messageDao().latestMessages(bridgeId, convId, 1).firstOrNull()
        val cachedMax = snapshot?.seq ?: 0L
        val tailPage = cachedMax == 0L || replaceTail
        // Overlap one record in the existing request. Zero would switch to a tail page.
        var after = if (tailPage) 0L else (cachedMax - 1L).coerceAtLeast(1L)
        var pendingCompactSeq: Long? = null
        if (!tailPage) {
            val gap = db.messageDao().firstTailGap(bridgeId, convId, cachedMax)
            if (gap != null) after = minOf(after, gap)
            if (forceTailRefresh) after = minOf(after, (cachedMax - 40L).coerceAtLeast(1L))
            // Re-fetch any trailing messages still marked RUNNING/PENDING locally, or any
            // unsettled compact_started system event (rewritten in place at the same seq by
            // the bridge on completion/failure), so stale spinners overwrite on re-entry.
            val recentTail = db.messageDao().latestMessages(bridgeId, convId, 40).asReversed()
            val earliestRunningSeq = recentTail.firstOrNull { entity ->
                entity.partsJson.contains("TOOL_CALL_STATUS_RUNNING") ||
                    entity.partsJson.contains("TOOL_CALL_STATUS_PENDING") ||
                    entity.partsJson.contains("compact_started")
            }?.seq
            if (earliestRunningSeq != null) {
                after = minOf(after, (earliestRunningSeq - 1L).coerceAtLeast(0L))
            }
            pendingCompactSeq = db.messageDao().earliestPendingCompactSeq(bridgeId, convId)
            if (pendingCompactSeq != null && cachedMax - pendingCompactSeq < FULL_PAGE_LIMIT) {
                after = minOf(after, (pendingCompactSeq - 1L).coerceAtLeast(0L))
            }
        }
        val dao = db.messageDao()
        var cursor = after
        var base = cachedMax
        var expectedTail = snapshot
        var replacing = replaceTail
        while (true) {
            val body = socketManager.request(bridgeId) { id ->
                Frame(id = id, get_messages = GetMessagesRequest(
                    tool = tool, conversation_id = convId,
                    after_seq = cursor.takeIf { it > 0 },
                    before_seq = 0L.takeIf { cursor == 0L },
                    anchor = expectedTail?.takeIf { !replacing && it.messageId.isNotBlank() }
                        ?.let { MessageAnchor(seq = it.seq, message_id = it.messageId) },
                    limit = if (tailPage || replacing) FIRST_PAGE_LIMIT else FULL_PAGE_LIMIT,
                ))
            }.messages ?: error("缺少消息历史响应")
            if (body.reset_reason != ResetReason.RESET_REASON_NONE) {
                ChatTrace.w("history.reset", "conv=$convId reason=server cached=$cachedMax cursor=$cursor")
                check(!replacing) { "主机历史正在重建" }
                replacing = true
                cursor = 0
                continue
            }
            val rows = withContext(Dispatchers.Default) {
                body.messages.map { it.toEntity(bridgeId, convId, sid) }
            }
            if (!replacing && snapshot != null && cursor in 1 until cachedMax) {
                val anchor = rows.firstOrNull { it.seq == cachedMax }
                if ((anchor != null && historyAnchorChanged(snapshot, anchor)) ||
                    (anchor == null && !body.has_more && pendingCompactSeq == null)
                ) {
                    ChatTrace.w("history.reset", "conv=$convId reason=anchor cached=$cachedMax cursor=$cursor remote=${rows.lastOrNull()?.seq}")
                    // Fetch a valid tail before replacing anything. mergeHistoryPage
                    // rejects this replacement if a live push won the race.
                    replacing = true
                    cursor = 0
                    continue
                }
            }
            val high = rows.maxOfOrNull { it.seq }
            val prune = when {
                replacing || tailPage || body.has_more -> null
                high != null && high < base && pendingCompactSeq != null && high < pendingCompactSeq -> high
                high == null && pendingCompactSeq != null && cursor < base -> cursor
                else -> null
            }
            val applied = dao.mergeHistoryPage(bridgeId, convId, base, rows, replacing, prune, expectedTail)
            if (replacing || !applied || rows.any { it.seq > base }) {
                ChatTrace.i("history.merge", "conv=$convId cursor=$cursor first=${rows.firstOrNull()?.seq} last=$high reset=$replacing applied=$applied")
            }
            check(!replacing || applied) { "新消息已到达，请重新同步历史" }
            ChatTrace.d("repo.fetch", "conv=$convId after=$cursor rows=${rows.size} reset=$replacing more=${body.has_more} applied=$applied")
            // after_seq=0 返回最新一页，has_more 指向更早历史。正向增量则必须追完后续页。
            if (cursor == 0L || !body.has_more || replacing) return applied && (replacing || prune != null)
            check(high != null && high > cursor) { "消息分页游标没有前进" }
            cursor = high
            if (high >= base) expectedTail = rows.last { it.seq == high }
            base = maxOf(base, high)
        }
    }

    /** Backfills one older page so scrolling up does not require the whole transcript up front. */
    suspend fun fetchOlderMessages(
        bridgeId: String,
        tool: String,
        convId: String,
        sid: String = "",
        limit: Int = FIRST_PAGE_LIMIT,
    ): Boolean {
        val oldest = db.messageDao().minSeq(bridgeId, convId)
        if (oldest == null || oldest <= 1L) return false
        val tail = db.messageDao().latestMessages(bridgeId, convId, 1).firstOrNull() ?: return false
        if (tail.messageId.isBlank()) return false
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                get_messages = GetMessagesRequest(
                    tool = tool,
                    conversation_id = convId,
                    before_seq = oldest,
                    anchor = MessageAnchor(seq = tail.seq, message_id = tail.messageId),
                    limit = limit,
                ),
            )
        }
        val body = resp.messages ?: return false
        if (body.reset_reason != ResetReason.RESET_REASON_NONE) {
            fetchMessages(bridgeId, tool, convId, sid, replaceTail = true)
            return false
        }
        if (body.messages.isEmpty()) {
            ChatTrace.d("repo.older", "conv=$convId before=$oldest: no older page")
            return false
        }
        db.messageDao().insertMissing(withContext(Dispatchers.Default) { body.messages.map { it.toEntity(bridgeId, convId, sid) } })
        ChatTrace.i(
            "repo.older",
            "conv=$convId before=$oldest added=${body.messages.size} " +
                "seqRange=${body.messages.minOf { it.seq }}..${body.messages.maxOf { it.seq }}",
        )
        return true
    }

    suspend fun saveIncomingMessages(bridgeId: String, convId: String, sid: String = "", msgs: List<Message>) {
        if (convId.isBlank() || msgs.isEmpty()) return
        val owners = runCatching { db.messageDao().sidsForConv(bridgeId, convId) }.getOrDefault(emptyList())
        if (owners.isNotEmpty() && sid.isNotBlank() && owners.any { it != sid }) {
            // Two sessions writing the same conversation id is the exact shape of chat cross-talk:
            // whichever screen is bound to this conv renders the other session's rows.
            ChatTrace.w(
                "repo.incoming",
                "conv=$convId written by sid=$sid but already owned by $owners — " +
                    "seqs=${msgs.map { it.seq }}",
            )
        }
        val rows = msgs.map { it.toEntity(bridgeId, convId, sid) }
        if (rows.size > 1 && owners.isNotEmpty()) db.messageDao().saveChanged(bridgeId, convId, rows)
        else db.messageDao().upsertAll(rows)
        ChatTrace.i(
            "repo.incoming",
            "bridge=${bridgeId.take(8)} sid=$sid conv=$convId n=${msgs.size} " +
                "seq=${msgs.first().seq}..${msgs.last().seq} users=${msgs.count { it.role.name == "ROLE_USER" }} " +
                "texts=${msgs.count { m -> m.parts.any { it.text != null } }} tools=${msgs.count { m -> m.parts.any { it.tool_call != null } }}",
        )
    }

    suspend fun resetMessages(bridgeId: String, convId: String) {
        if (convId.isBlank()) return
        ChatTrace.i("repo.reset", "bridge=${bridgeId.take(8)} conv=$convId")
        db.messageDao().resetMessages(bridgeId, convId)
    }

    suspend fun migratePendingConvMessages(bridgeId: String, fromConvId: String, toConvId: String) {
        if (fromConvId.isBlank() || toConvId.isBlank() || fromConvId == toConvId) return
        val existing = db.messageDao().observeMessages(bridgeId, fromConvId).first()
        ChatTrace.i(
            "repo.migrate",
            "bridge=${bridgeId.take(8)} from=$fromConvId to=$toConvId rows=${existing.size} " +
                "seqs=${existing.map { it.seq }}",
        )
        if (existing.isNotEmpty()) {
            db.messageDao().upsertAll(existing.map { it.copy(convId = toConvId) })
        }
        db.messageDao().resetMessages(bridgeId, fromConvId)
    }

    suspend fun markSessionClosed(bridgeId: String, sid: String) {
        db.sessionDao().markClosed(bridgeId, sid)
    }

    suspend fun updateSession(bridgeId: String, session: Session) {
        recordBackend(bridgeId, session)
        db.sessionDao().upsertAll(listOf(session.toEntity(bridgeId, System.currentTimeMillis())))
    }

    suspend fun maintainAgent(
        bridgeId: String,
        sid: String,
        conv: String,
        action: dev.ddgrcf.sidekick.proto.v1.AgentAction,
        target: String = "",
    ): dev.ddgrcf.sidekick.proto.v1.AgentMaintenanceResponse {
        val response = socketManager.request(bridgeId, timeoutMs = 120_000L) { id ->
            Frame(id = id, agent_maintenance = dev.ddgrcf.sidekick.proto.v1.AgentMaintenanceRequest(
                session_id = sid, conversation_id = conv, action = action, target_version = target,
            ))
        }.agent_maintenance_resp ?: error("工作站没有返回维护结果")
        response.session?.let {
            check(it.id == sid && it.conversation?.id == conv) { "返回的会话与原会话不一致" }
            updateSession(bridgeId, it)
        }
        return response
    }

    suspend fun getSessionConfig(bridgeId: String, sid: String): SessionConfig? {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(id = id, get_session_config = GetSessionConfigRequest(session_id = sid))
        }
        return resp.session_config
    }

    suspend fun setSessionConfig(
        bridgeId: String,
        sid: String,
        model: String = "",
        thinkingLevel: String = "",
        runtimeMode: RuntimeMode = RuntimeMode.RUNTIME_MODE_UNSPECIFIED,
    ): SessionConfig? {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                set_session_config = SetSessionConfigRequest(
                    session_id = sid,
                    model = model,
                    thinking_level = thinkingLevel,
                    runtime_mode = runtimeMode,
                ),
            )
        }
        return resp.session_config
    }

    suspend fun getAgentDefault(bridgeId: String, tool: String): AgentDefault? {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(id = id, get_agent_default = GetAgentDefaultRequest(tool = tool))
        }
        return resp.agent_default_resp?.default
    }

    suspend fun setAgentDefault(
        bridgeId: String,
        tool: String,
        model: String,
        thinkingLevel: String,
    ): AgentDefault? {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                set_agent_default = SetAgentDefaultRequest(
                    tool = tool,
                    model = model,
                    thinking_level = thinkingLevel,
                ),
            )
        }
        return resp.agent_default_resp?.default
    }

    suspend fun clearAgentDefault(bridgeId: String, tool: String): AgentDefault? {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(id = id, clear_agent_default = ClearAgentDefaultRequest(tool = tool))
        }
        return resp.agent_default_resp?.default
    }

    suspend fun respondRuntimeRequest(
        bridgeId: String,
        sid: String,
        requestId: String,
        decision: String = "",
        feedback: String = "",
        answers: List<RuntimeAnswer> = emptyList(),
        cancelled: Boolean = false,
    ) {
        socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                respond_runtime_request = RespondRuntimeRequest(
                    session_id = sid,
                    request_id = requestId,
                    approval = if (!cancelled && answers.isEmpty()) RuntimeApproval(decision = decision, feedback = feedback) else null,
                    answers = if (!cancelled && answers.isNotEmpty()) RuntimeAnswers(items = answers) else null,
                    cancel = if (cancelled) RuntimeCancel() else null,
                ),
            )
        }
    }

    suspend fun interruptTurn(bridgeId: String, sid: String) {
        socketManager.request(bridgeId) { id ->
            Frame(id = id, interrupt_turn = InterruptTurnRequest(session_id = sid))
        }
    }

    suspend fun getWorkspaceContext(
        bridgeId: String,
        sid: String,
        cwd: String = "",
        includeDiff: Boolean = false,
    ): WorkspaceContext? {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                get_workspace_context = GetWorkspaceContextRequest(
                    session_id = sid,
                    cwd = cwd,
                    include_diff = includeDiff,
                ),
            )
        }
        return resp.workspace_context
    }

    suspend fun openInNvim(
        bridgeId: String,
        sid: String,
        tool: String,
        cwd: String,
        convId: String,
        stopRemoteRpc: Boolean = true,
    ): OpenInNvimResponse? {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                open_in_nvim = OpenInNvimRequest(
                    session_id = sid,
                    tool = tool,
                    cwd = cwd,
                    conversation_id = convId,
                    stop_remote_rpc = stopRemoteRpc,
                ),
            )
        }
        return resp.open_in_nvim_resp
    }

    suspend fun sendInput(bridgeId: String, sid: String, text: String, submit: Boolean, optId: String? = null) {
        var requestId: Long? = null
        val start = System.nanoTime()
        try {
            socketManager.request(bridgeId) { id ->
                requestId = id
                if (submit) ChatTrace.i("input.request", "sid=$sid optId=$optId req=$id chars=${text.length}")
                Frame(id = id, input = InputRequest(session_id = sid, text = text, submit = submit))
            }
            if (submit) ChatTrace.i("input.ack", "sid=$sid req=$requestId elapsedMs=${(System.nanoTime() - start) / 1_000_000}")
        } catch (e: Exception) {
            ChatTrace.w("input.failed", "sid=$sid optId=$optId req=$requestId type=${e.javaClass.simpleName}")
            throw e
        }
    }

    suspend fun sendKeys(bridgeId: String, sid: String, keys: List<Key>) {
        socketManager.request(bridgeId) { id ->
            Frame(id = id, keys = KeysRequest(session_id = sid, keys = keys))
        }
    }

    suspend fun sendPresence(bridgeId: String, sid: String, typing: Boolean) {
        runCatching {
            socketManager.sendFrame(
                bridgeId,
                Frame(
                    presence = Presence(
                        session_id = sid,
                        source = PresenceSource.PRESENCE_SOURCE_REMOTE,
                        typing = typing,
                    ),
                ),
            )
        }
    }

    fun supportsNativePty(bridgeId: String): Boolean =
        bridgeCapsCache[bridgeId]?.contains(NATIVE_PTY_CAP) == true

    private val historyResumer = HistoryResumer()
    // 只保留最近一次新建结果，首屏消费后回到正常历史加载流程。
    private val freshSession = java.util.concurrent.atomic.AtomicReference<Pair<String, String>?>(null)

    internal fun consumeFreshSession(bridgeId: String, sid: String): Boolean {
        val entry = freshSession.get() ?: return false
        return entry.first == bridgeId && entry.second == sid && freshSession.compareAndSet(entry, null)
    }

    suspend fun resumeSession(
        bridgeId: String, tool: String, cwd: String, conversationId: String,
        onRestored: () -> Unit = {},
    ): Session {
        require(cwd.isNotBlank()) { "缺少会话工作目录" }
        return historyResumer.resume(
            bridgeId, tool, conversationId,
            attach = { startSession(bridgeId, tool, cwd, conversationId, attachExisting = true) ?: error("工作站未返回会话") },
            restore = { startSession(bridgeId, tool, cwd, conversationId) ?: error("工作站未返回恢复后的会话") },
            onRestored = onRestored,
        )
    }

    suspend fun startSession(
        bridgeId: String,
        tool: String,
        cwd: String,
        resumeConvId: String = "",
        attachExisting: Boolean = false,
        preferMux: Boolean = false,
        cols: Int = 0,
        rows: Int = 0,
        sourceTerminalId: String = "",
    ): Session? {
        if (sourceTerminalId.isNotEmpty()) {
            require(tool == "pi" && !attachExisting && !preferMux && resumeConvId.isEmpty())
            if (bridgeCapsCache[bridgeId] == null) hello(bridgeId)
            check(bridgeCapsCache[bridgeId]?.contains("pi_terminal_return_v1") == true) {
                "请先更新 Rust Bridge，当前终端已保留"
            }
        }
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                start_session = StartSessionRequest(
                    tool = tool,
                    cwd = cwd,
                    resume_conversation_id = resumeConvId,
                    attach_existing = if (attachExisting) AttachExisting() else null,
                    native = if (!attachExisting && !preferMux && tool != "shell") NativeStart(source_terminal_id = sourceTerminalId) else null,
                    pty = if (!attachExisting && (preferMux || tool == "shell")) PtyStart(
                        cols = cols.takeIf { it > 0 } ?: 80,
                        rows = rows.takeIf { it > 0 } ?: 24,
                    ) else null,
                ),
            )
        }
        val sess = resp.session_started?.session
        if (sess != null) {
            updateSession(bridgeId, sess)
            if (sess.backend == Backend.BACKEND_RPC && resumeConvId.isBlank() && sourceTerminalId.isBlank() && !attachExisting) {
                freshSession.set(bridgeId to sess.id)
            }
        }
        return sess
    }

    suspend fun ptyWrite(bridgeId: String, sid: String, data: ByteArray) {
        if (bridgeId.isBlank() || sid.isBlank() || data.isEmpty()) return
        socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                pty_write = PtyWriteRequest(
                    session_id = sid,
                    data_ = data.toByteString(),
                ),
            )
        }
    }

    suspend fun ptyResize(bridgeId: String, sid: String, cols: Int, rows: Int, force: Boolean = false) {
        if (bridgeId.isBlank() || sid.isBlank() || cols <= 0 || rows <= 0) return
        socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                pty_resize = PtyResizeRequest(
                    session_id = sid,
                    cols = cols,
                    rows = rows,
                    force = force,
                ),
            )
        }
    }

    suspend fun switchToTerminal(
        bridgeId: String,
        sid: String,
        cols: Int = 0,
        rows: Int = 0,
    ): Session? {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                switch_to_terminal = SwitchToTerminalRequest(
                    session_id = sid,
                    cols = cols.coerceAtLeast(0),
                    rows = rows.coerceAtLeast(0),
                ),
            )
        }
        val sess = resp.switch_to_terminal_resp?.session
        if (sess != null) {
            updateSession(bridgeId, sess)
        }
        return sess
    }

    suspend fun handoverSession(
        bridgeId: String,
        sourceSid: String,
        targetTool: String,
        targetSid: String? = null,
        handoverNote: String,
        includeContext: Boolean = true,
    ): Session? {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                handover_session = HandoverSessionRequest(
                    source_session_id = sourceSid,
                    target_tool = targetTool,
                    target_session_id = targetSid.orEmpty(),
                    handover_note = handoverNote,
                    include_context = includeContext,
                ),
            )
        }
        val target = resp.handover_session_resp?.target_session
        if (target != null) {
            updateSession(bridgeId, target)
        }
        return target
    }

    suspend fun stopSession(bridgeId: String, sid: String) {
        runCatching {
            socketManager.request(bridgeId) { id ->
                Frame(id = id, stop_session = StopSessionRequest(session_id = sid))
            }
        }.onFailure { err ->
            if (!err.message.orEmpty().contains("not found", ignoreCase = true)) {
                throw err
            }
        }
        sessionBackends.remove("$bridgeId:$sid")
        markSessionClosed(bridgeId, sid)
    }

    suspend fun removeSession(bridgeId: String, sid: String, live: Boolean) {
        if (live) {
            runCatching {
                socketManager.request(bridgeId) { id ->
                    Frame(id = id, stop_session = StopSessionRequest(session_id = sid))
                }
            }.onFailure { err ->
                if (!err.message.orEmpty().contains("not found", ignoreCase = true)) {
                    throw err
                }
            }
        }
        sessionBackends.remove("$bridgeId:$sid")
        db.sessionDao().deleteBySid(bridgeId, sid)
    }

    suspend fun hideHistory(bridgeId: String, convId: String) {
        if (convId.isBlank()) return
        saveHiddenHistoryKeys(hiddenHistoryKeys.value + historyHideKey(bridgeId, convId))
        db.historyDao().deleteByConvId(bridgeId, convId)
    }

    fun observeHiddenHistoryCount(bridgeId: String): Flow<Int> =
        hiddenHistoryKeys.map { set ->
            val prefix = "$bridgeId::"
            set.count { it.startsWith(prefix) }
        }

    suspend fun restoreHiddenHistory(bridgeId: String) {
        val prefix = "$bridgeId::"
        saveHiddenHistoryKeys(hiddenHistoryKeys.value.filterNot { it.startsWith(prefix) }.toSet())
        refreshHistory(bridgeId)
    }

    suspend fun listFiles(bridgeId: String, sid: String, query: String, limit: Int = 50): List<FileEntry> {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                list_files = ListFilesRequest(session_id = sid, query = query, limit = limit),
            )
        }
        return resp.files?.files ?: emptyList()
    }

    /**
     * Lists one directory of the session workspace. `relPath` is relative to the workspace root,
     * an empty string means the root itself. The bridge already sorts directories first and
     * omits symlinks that point outside the workspace.
     */
    suspend fun listDir(
        bridgeId: String,
        sid: String,
        relPath: String,
        cwd: String = "",
    ): ListDirResponse {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                list_dir = ListDirRequest(session_id = sid, cwd = cwd, rel_path = relPath),
            )
        }
        return resp.list_dir_resp ?: error("empty list_dir response")
    }

    /** Reads one chunk of a workspace file; `limit = 0` lets the bridge pick its default size. */
    suspend fun readFile(
        bridgeId: String,
        sid: String,
        relPath: String,
        offset: Long = 0L,
        limit: Int = 0,
        cwd: String = "",
    ): ReadFileResponse {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                read_file = ReadFileRequest(
                    session_id = sid,
                    cwd = cwd,
                    rel_path = relPath,
                    offset = offset,
                    limit = limit,
                ),
            )
        }
        return resp.read_file_resp ?: error("empty read_file response")
    }

    /**
     * Browses subdirectories under the bridge host's allowed roots (home directory and
     * allowlisted workspaces) for picking or creating a session workspace.
     */
    suspend fun browseHostDirs(
        bridgeId: String,
        path: String = "",
        includeHidden: Boolean = false,
    ): BrowseHostDirsResponse {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                browse_host_dirs = BrowseHostDirsRequest(
                    path = path,
                    include_hidden = includeHidden,
                ),
            )
        }
        return resp.browse_host_dirs_resp ?: error("工作站未返回目录列表")
    }

    /**
     * Optionally creates a folder under [parentPath] and/or registers a host directory into
     * the bridge's allowlisted workspaces, refreshing cached Hello workspaces when updated.
     */
    suspend fun addWorkspace(
        bridgeId: String,
        path: String = "",
        parentPath: String = "",
        folderName: String = "",
        registerWorkspace: Boolean = true,
    ): AddWorkspaceResponse {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                add_workspace = AddWorkspaceRequest(
                    parent_path = parentPath,
                    folder_name = folderName,
                    path = path,
                    register_workspace = registerWorkspace,
                ),
            )
        }
        val added = resp.add_workspace_resp ?: error("工作站未返回工作区结果")
        if (registerWorkspace && added.workspaces.isNotEmpty()) {
            val prev = helloCache[bridgeId]
            helloCache[bridgeId] = (prev?.first ?: emptyList()) to added.workspaces
        }
        return added
    }

    suspend fun listCommands(bridgeId: String, sid: String, tool: String): List<SlashCommand> {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                list_commands = ListCommandsRequest(session_id = sid, tool = tool),
            )
        }
        return resp.commands?.commands ?: emptyList()
    }

    suspend fun queryBtw(
        bridgeId: String,
        sid: String,
        tool: String,
        cwd: String,
        convId: String,
        question: String,
        quoteAuthor: String = "",
        quoteExcerpt: String = "",
        history: List<Pair<String, String>> = emptyList(),
    ): BtwQueryResponse {
        val resp = socketManager.request(bridgeId, timeoutMs = 100_000L) { id ->
            Frame(
                id = id,
                btw_query = BtwQueryRequest(
                    session_id = sid,
                    tool = tool,
                    cwd = cwd,
                    conversation_id = convId,
                    question = question,
                    quote_author = quoteAuthor,
                    quote_excerpt = quoteExcerpt,
                    history = history.map { (role, text) -> BtwMessage(role = role, text = text) },
                ),
            )
        }
        return resp.btw_query_resp ?: error("empty btw_query response")
    }

    suspend fun compactSession(
        bridgeId: String,
        sid: String,
        instructions: String = "",
    ): CompactSessionResponse {
        val resp = socketManager.request(bridgeId) { id ->
            Frame(
                id = id,
                compact_session = CompactSessionRequest(
                    session_id = sid,
                    instructions = instructions,
                ),
            )
        }
        return resp.compact_session_resp ?: error("empty compact_session response")
    }

    // 同一设备同一附件的预览和下载复用一次传输。固定数量的锁避免历史越长锁越多。
    private val fetchLocks = Array(64) { Mutex() }

    private fun mediaKey(bridgeId: String, mediaId: String): String =
        UUID.nameUUIDFromBytes("$bridgeId\u0000$mediaId".toByteArray()).toString()

    fun getCachedMediaPath(
        bridgeId: String,
        mediaId: String,
        mimeType: String,
        filename: String,
        expectedSizeBytes: Long = 0L,
    ): String? {
        if (mediaId.isBlank()) return null
        val safeId = mediaKey(bridgeId, mediaId)
        val ext = resolveMediaExtension(mimeType, filename)
        val cacheDir = File(context.cacheDir, "sidekick_media")
        val target = File(cacheDir, "$safeId.$ext")
        return if (target.exists() && target.length() > 0L && (expectedSizeBytes <= 0L || target.length() == expectedSizeBytes)) {
            target.absolutePath
        } else {
            null
        }
    }

    suspend fun fetchMedia(
        bridgeId: String,
        mediaId: String,
        mimeType: String,
        filename: String,
        expectedSizeBytes: Long = 0L,
        onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): File = withContext(Dispatchers.IO) {
        val safeId = mediaKey(bridgeId, mediaId)
        fetchLocks[safeId.hashCode() and 63].withLock {
            fetchMediaLocked(bridgeId, mediaId, mimeType, filename, expectedSizeBytes, onProgress, safeId)
        }
    }

    private suspend fun fetchMediaLocked(
        bridgeId: String, mediaId: String, mimeType: String, filename: String,
        expectedSizeBytes: Long, onProgress: ((Long, Long) -> Unit)?, safeId: String,
    ): File {
        val ext = resolveMediaExtension(mimeType, filename)
        val cacheDir = File(context.cacheDir, "sidekick_media").apply { mkdirs() }
        val target = File(cacheDir, "$safeId.$ext")
        val cachedLen = target.length()
        if (target.exists() && cachedLen > 0L && (expectedSizeBytes <= 0L || cachedLen == expectedSizeBytes)) {
            onProgress?.invoke(cachedLen, cachedLen)
            return target
        }

        val isLargeBinary = expectedSizeBytes >= 512L * 1024L ||
            ext == "apk" ||
            mimeType.equals("application/vnd.android.package-archive", ignoreCase = true) ||
            !mimeType.startsWith("image/", ignoreCase = true)
        val chunkLimit = if (isLargeBinary) LARGE_MEDIA_CHUNK_BYTES else MEDIA_CHUNK_BYTES

        val tmp = File(cacheDir, "$safeId.$ext.part")
        val checkpoint = File(cacheDir, "$safeId.$ext.offsets")
        var resumable = false
        return try {
            val firstResp = socketManager.request(bridgeId) { id ->
                Frame(
                    id = id,
                    get_media = GetMediaRequest(media_id = mediaId, offset = 0L, limit = chunkLimit),
                )
            }.media ?: error("empty media response")

            val firstBytes = firstResp.data_.toByteArray()
            val totalSize = firstResp.total_size.takeIf { it > 0L } ?: firstBytes.size.toLong()
            val expectedSha = firstResp.sha256_plain.toByteArray().takeIf { it.isNotEmpty() }

            check(totalSize > 0 && (expectedSizeBytes <= 0 || expectedSizeBytes == totalSize)) { "附件大小不符" }
            check(firstBytes.size.toLong() == minOf(totalSize, chunkLimit.toLong())) { "附件首片不完整" }
            val signature = expectedSha?.joinToString("") { "%02x".format(it) }
            val version = "$signature:$totalSize:$chunkLimit"
            val saved = if (signature != null && tmp.length() == totalSize && checkpoint.isFile) {
                checkpoint.readLines()
            } else emptyList()
            val completed = if (saved.firstOrNull() == version) saved.drop(1).mapNotNull { it.toLongOrNull() }.toSet()
                else emptySet()
            if (signature != null && completed.isEmpty()) checkpoint.writeText(version + "\n")
            resumable = signature != null
            RandomAccessFile(tmp, "rw").use { raf ->
                if (totalSize > 0L) {
                    raf.setLength(totalSize)
                }
                if (firstBytes.isNotEmpty()) {
                    raf.seek(0L)
                    raf.write(firstBytes)
                }
                val downloaded = AtomicLong(firstBytes.size.toLong())
                onProgress?.invoke(downloaded.get(), totalSize)

                if (!firstResp.eof && firstBytes.isNotEmpty() && totalSize > firstResp.next_offset) {
                    val fileMutex = Mutex()
                    val sem = Semaphore(MEDIA_PIPELINE_CONCURRENCY)
                    val chunkStep = chunkLimit.toLong()
                    val remainingOffsets = generateSequence(firstResp.next_offset) { it + chunkStep }
                        .takeWhile { it < totalSize }
                        .toList()
                    coroutineScope {
                        remainingOffsets.map { chunkOff ->
                            async {
                                sem.withPermit {
                                    val expected = minOf(chunkStep, totalSize - chunkOff)
                                    if (chunkOff in completed) {
                                        onProgress?.invoke(downloaded.addAndGet(expected), totalSize)
                                        return@withPermit
                                    }
                                    val resp = socketManager.request(bridgeId) { id ->
                                        Frame(
                                            id = id,
                                            get_media = GetMediaRequest(
                                                media_id = mediaId,
                                                offset = chunkOff,
                                                limit = chunkLimit,
                                            ),
                                        )
                                    }.media ?: error("empty media chunk at $chunkOff")
                                    val bytes = resp.data_.toByteArray()
                                    check(bytes.size.toLong() == expected) { "附件分片不完整" }
                                    if (bytes.isNotEmpty()) {
                                        fileMutex.withLock {
                                            raf.seek(chunkOff)
                                            raf.write(bytes)
                                            if (resumable) checkpoint.appendText("$chunkOff\n")
                                        }
                                        val done = downloaded.addAndGet(bytes.size.toLong())
                                        onProgress?.invoke(done.coerceAtMost(totalSize), totalSize)
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                }
                check(downloaded.get() == totalSize) { "附件未传输完整" }
                raf.fd.sync()
            }

            if (expectedSha != null) {
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(64 * 1024)
                FileInputStream(tmp).use { fis ->
                    while (true) {
                        val n = fis.read(buf)
                        if (n <= 0) break
                        digest.update(buf, 0, n)
                    }
                }
                val actualSha = digest.digest()
                if (!actualSha.contentEquals(expectedSha)) {
                    resumable = false
                    error("media sha256 mismatch")
                }
            }
            check(tmp.renameTo(target)) { "缓存写入失败" }
            checkpoint.delete()
            target
        } catch (t: Throwable) {
            if (!resumable && t !is kotlinx.coroutines.CancellationException) {
                tmp.delete()
                checkpoint.delete()
            }
            throw t
        }
    }

    suspend fun uploadMedia(
        bridgeId: String,
        sid: String,
        kind: String,
        mimeType: String,
        filename: String,
        uriString: String,
        onProgress: (Int) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(MEDIA_CHUNK_BYTES)
        var totalSize = 0L
        openAttachmentStream(uriString).use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                totalSize += n
                require(totalSize <= MAX_UPLOAD_MEDIA_BYTES) { "单个附件不能超过 16 MiB" }
                digest.update(buf, 0, n)
            }
        }
        require(totalSize > 0L) { "附件为空或无法读取" }

        val shaBytes = digest.digest().toByteString()
        val uploadId = UUID.randomUUID().toString()
        val protoKind = when (kind.lowercase()) {
            "image" -> ProtoMediaKind.MEDIA_KIND_IMAGE
            "video" -> ProtoMediaKind.MEDIA_KIND_VIDEO
            "audio" -> ProtoMediaKind.MEDIA_KIND_AUDIO
            else -> ProtoMediaKind.MEDIA_KIND_UNSPECIFIED
        }

        var offset = 0L
        var committedPath: String? = null
        var lastUpdate = 0L
        openAttachmentStream(uriString).use { input ->
            while (offset < totalSize) {
                val n = input.read(buf)
                if (n <= 0) break
                val nextOffset = offset + n
                val eof = nextOffset >= totalSize
                val resp = socketManager.request(bridgeId) { id ->
                    Frame(
                        id = id,
                        upload_media = UploadMediaRequest(
                            upload_id = uploadId,
                            session_id = sid,
                            kind = protoKind,
                            mime_type = mimeType,
                            filename = filename,
                            total_size = totalSize,
                            offset = offset,
                            data_ = buf.toByteString(0, n),
                            eof = eof,
                            sha256_plain = if (eof) shaBytes else okio.ByteString.EMPTY,
                        ),
                    )
                }.upload_media_resp ?: error("empty upload response")
                if (eof) {
                    require(resp.committed && resp.rel_path.isNotBlank()) { "media upload not committed" }
                    committedPath = resp.rel_path
                }
                offset = nextOffset
                val now = android.os.SystemClock.elapsedRealtime()
                if (eof || now - lastUpdate >= 300L) {
                    lastUpdate = now
                    onProgress(((offset * 100) / totalSize).toInt().coerceIn(0, 100))
                }
            }
        }
        committedPath ?: error("media upload incomplete")
    }

    private fun openAttachmentStream(uriString: String): InputStream {
        if (uriString.startsWith("/")) {
            return File(uriString).inputStream()
        }
        return context.contentResolver.openInputStream(Uri.parse(uriString))
            ?: error("无法打开附件: $uriString")
    }

    private fun resolveMediaExtension(mimeType: String, filename: String): String {
        val rawExt = filename.substringAfterLast('.', "").lowercase()
        if (rawExt in SUPPORTED_MEDIA_EXTENSIONS) {
            return rawExt
        }
        val m = mimeType.lowercase()
        return when {
            m.contains("android.package-archive") -> "apk"
            m.contains("zip") -> "zip"
            m.contains("pdf") -> "pdf"
            m.contains("png") -> "png"
            m.contains("webp") -> "webp"
            m.contains("gif") -> "gif"
            m.contains("mp4") -> "mp4"
            m.contains("quicktime") -> "mov"
            m.contains("webm") -> "webm"
            m.contains("matroska") -> "mkv"
            m.contains("mpeg") -> "mp3"
            m.contains("mp4a") || m.contains("aac") -> "m4a"
            m.contains("wav") -> "wav"
            m.contains("opus") -> "opus"
            m.contains("ogg") -> "ogg"
            m.contains("flac") -> "flac"
            else -> "bin"
        }
    }

    companion object {
        /** Enough to paint the tail of a conversation without downloading all of it. */
        const val FIRST_PAGE_LIMIT: Int = 40
        const val FULL_PAGE_LIMIT: Int = 500
        private const val MEDIA_CHUNK_BYTES = 262_144
        private const val LARGE_MEDIA_CHUNK_BYTES = 1_048_576
        private const val MEDIA_PIPELINE_CONCURRENCY = 4
        private const val MAX_UPLOAD_MEDIA_BYTES = 16L * 1024 * 1024
        private val SUPPORTED_MEDIA_EXTENSIONS = setOf(
            "png", "jpg", "jpeg", "webp", "gif",
            "mp4", "mov", "webm", "mkv",
            "mp3", "m4a", "wav", "ogg", "opus", "aac", "flac",
            "apk", "zip", "pdf",
        )
    }

    private fun Session.toEntity(bridgeId: String, updatedMs: Long) = SessionEntity(
        bridgeId = bridgeId,
        sid = id,
        tool = tool,
        cwd = cwd,
        title = title.ifEmpty { null },
        convId = conversation?.id?.ifEmpty { null },
        live = live,
        lastActivityMs = last_activity_unix_ms,
        updatedMs = updatedMs,
        activity = activity.name,
        statusText = status_text,
        activitySinceMs = activity_since_unix_ms,
    )

    private fun Message.toEntity(bridgeId: String, convId: String, sid: String = ""): MessageEntity {
        val uiParts = parts.mapNotNull { p ->
            when {
                p.text != null -> UiPart.Text(p.text!!.text)
                p.thinking != null -> UiPart.Thinking(p.thinking!!.text)
                p.tool_call != null -> {
                    val tc = p.tool_call!!
                    UiPart.ToolCall(tc.call_id, tc.name, tc.input_json, tc.status.name)
                }
                p.tool_result != null -> {
                    val tr = p.tool_result!!
                    UiPart.ToolResult(tr.call_id, tr.output, tr.is_error, tr.truncated)
                }
                p.system_event != null -> {
                    val se = p.system_event!!
                    UiPart.SystemEvent(
                        kind = se.kind,
                        title = se.title,
                        detail = se.detail,
                        isError = se.is_error,
                    )
                }
                p.media != null -> {
                    val mp = p.media!!
                    val thumb = mp.thumbnail.toByteArray()
                    val thumbB64 = if (thumb.isNotEmpty()) Base64.getEncoder().encodeToString(thumb) else null
                    val shaHex = mp.sha256_plain.toByteArray().joinToString("") { "%02x".format(it) }
                    val extLower = mp.filename.substringAfterLast('.', "").lowercase()
                    val mimeLower = mp.mime_type.lowercase()
                    val kindStr = when (mp.kind.name) {
                        "MEDIA_KIND_IMAGE" -> "image"
                        "MEDIA_KIND_VIDEO" -> "video"
                        "MEDIA_KIND_AUDIO" -> "audio"
                        else -> if (mimeLower.startsWith("image/") || extLower in setOf("png", "jpg", "jpeg", "webp", "gif")) {
                            "image"
                        } else {
                            "file"
                        }
                    }
                    UiPart.Media(
                        mediaId = mp.media_id,
                        kind = kindStr,
                        mimeType = mp.mime_type,
                        name = mp.filename,
                        sizeBytes = mp.size_bytes,
                        width = mp.width,
                        height = mp.height,
                        durationMs = mp.duration_ms,
                        thumbnailB64 = thumbB64,
                        sha256Hex = shaHex,
                        path = mp.path,
                    )
                }
                else -> null
            }
        }
        return MessageEntity(
            bridgeId = bridgeId,
            convId = convId,
            seq = seq,
            role = role.name,
            messageId = id,
            partsJson = json.encodeToString(uiParts),
            createdMs = created_unix_ms,
            model = model.ifEmpty { null },
            sid = sid,
        )
    }

}
