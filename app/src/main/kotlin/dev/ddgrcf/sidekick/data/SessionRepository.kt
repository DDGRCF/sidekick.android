// 2026-12-22 历史查找支持返回定位和已同步正文跳转。
package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.R
import kotlinx.coroutines.sync.withLock
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.PeerFrameEvent
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.store.CacheEntryEntity
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.core.store.withCachedMetadata
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import dev.ddgrcf.sidekick.proto.v1.AddWorkspaceRequest
import dev.ddgrcf.sidekick.proto.v1.AddWorkspaceResponse
import dev.ddgrcf.sidekick.proto.v1.AgentDefault
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.proto.v1.AttachExisting
import dev.ddgrcf.sidekick.proto.v1.Backend
import dev.ddgrcf.sidekick.proto.v1.BrowseHostDirsRequest
import dev.ddgrcf.sidekick.proto.v1.BrowseHostDirsResponse
import dev.ddgrcf.sidekick.proto.v1.BtwMessage
import dev.ddgrcf.sidekick.proto.v1.BtwQueryRequest
import dev.ddgrcf.sidekick.proto.v1.BtwQueryResponse
import dev.ddgrcf.sidekick.proto.v1.ClearAgentDefaultRequest
import dev.ddgrcf.sidekick.proto.v1.CompactSessionRequest
import dev.ddgrcf.sidekick.proto.v1.CompactSessionResponse
import dev.ddgrcf.sidekick.proto.v1.FileEntry
import dev.ddgrcf.sidekick.proto.v1.Frame
import dev.ddgrcf.sidekick.proto.v1.GetAgentDefaultRequest
import dev.ddgrcf.sidekick.proto.v1.GetSessionConfigRequest
import dev.ddgrcf.sidekick.proto.v1.GetWorkspaceContextRequest
import dev.ddgrcf.sidekick.proto.v1.HandoverSessionRequest
import dev.ddgrcf.sidekick.proto.v1.Hello
import dev.ddgrcf.sidekick.proto.v1.HistoryEntry
import dev.ddgrcf.sidekick.proto.v1.HistoryRelation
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
import dev.ddgrcf.sidekick.proto.v1.Message
import dev.ddgrcf.sidekick.proto.v1.NativeStart
import dev.ddgrcf.sidekick.proto.v1.Presence
import dev.ddgrcf.sidekick.proto.v1.PresenceSource
import dev.ddgrcf.sidekick.proto.v1.PtyResizeRequest
import dev.ddgrcf.sidekick.proto.v1.PtyStart
import dev.ddgrcf.sidekick.proto.v1.PtyWriteRequest
import dev.ddgrcf.sidekick.proto.v1.QuotaInfo
import dev.ddgrcf.sidekick.proto.v1.ReadFileRequest
import dev.ddgrcf.sidekick.proto.v1.ReadFileResponse
import dev.ddgrcf.sidekick.proto.v1.RespondRuntimeRequest
import dev.ddgrcf.sidekick.proto.v1.RuntimeAnswer
import dev.ddgrcf.sidekick.proto.v1.RuntimeAnswers
import dev.ddgrcf.sidekick.proto.v1.RuntimeApproval
import dev.ddgrcf.sidekick.proto.v1.RuntimeCancel
import dev.ddgrcf.sidekick.proto.v1.RuntimeMode
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SessionConfig
import dev.ddgrcf.sidekick.proto.v1.SetAgentDefaultRequest
import dev.ddgrcf.sidekick.proto.v1.SetSessionConfigRequest
import dev.ddgrcf.sidekick.proto.v1.SlashCommand
import dev.ddgrcf.sidekick.proto.v1.StartSessionRequest
import dev.ddgrcf.sidekick.proto.v1.StopSessionRequest
import dev.ddgrcf.sidekick.proto.v1.SwitchToTerminalRequest
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.proto.v1.Workspace
import dev.ddgrcf.sidekick.proto.v1.WorkspaceContext
import dev.ddgrcf.sidekick.service.AgentEventNotifier
import dev.ddgrcf.sidekick.util.ChatTrace
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.toByteString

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
        /** Display only. Saving, sharing and cache keys always use the original file metadata. */
        val caption: String = "",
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
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hydratedQuotaBridges = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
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
    internal val activityFeed = SessionActivityFeed(notifier.liveActivities)
    val events: SharedFlow<PeerFrameEvent> = socketManager.events

    fun observeBridgeOnline(bridgeId: String) =
        kotlinx.coroutines.flow.combine(connectionState, socketManager.bridges) { state, peers ->
            state == ConnectionState.CONNECTED && peers.any { it.id == bridgeId && it.online }
        }

    fun observeSessions(bridgeId: String): Flow<List<SessionEntity>> =
        db.sessionDao().observeByBridge(bridgeId)

    fun observeHistoryEntry(bridge: String, tool: String, id: String) =
        db.historyDao().observeEntry(bridge, tool, id)

    fun observeHistory(bridgeId: String): Flow<List<HistoryEntity>> =
        db.historyDao().observeByBridge(bridgeId)

    internal fun transcriptWindow(bridgeId: String, convId: String, bookmark: () -> Long?) =
        TranscriptWindow(db.messageDao(), bridgeId, convId, bookmark)

    fun observeMessages(bridgeId: String, convId: String): Flow<List<MessageEntity>> =
        db.messageDao().observeMessages(bridgeId, convId)

    /** 每个会话保留最新正文命中。分页间响应取消，避免把工具文本放进渲染缓存。 */
    internal suspend fun searchHistoryText(bridge: String, term: String): Map<String, HistoryHit> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val hits = mutableMapOf<String, HistoryHit>()
            if (term.isBlank() || bridge.isBlank()) return@withContext hits
            val needle = json.encodeToString(kotlinx.serialization.serializer<String>(), term).drop(1).dropLast(1)
            var cursor: MessageEntity? = null
            while (true) {
                kotlinx.coroutines.yield()
                val page = db.messageDao().searchTextPage(bridge, needle, cursor?.convId, cursor?.seq ?: 0)
                for (row in page) {
                    if (row.convId in hits) continue
                    val snippet = historyExcerpt(json.decodeFromString<List<UiPart>>(row.partsJson), term) ?: continue
                    hits[row.convId] = HistoryHit(row.seq, row.messageId, snippet)
                }
                if (page.size < 32) break
                cursor = page.last()
            }
            hits
        }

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

    fun observeToolQuotas(bridgeId: String): Flow<Map<String, QuotaInfo>> {
        if (bridgeId.isNotBlank() && hydratedQuotaBridges.add(bridgeId)) {
            cacheScope.launch { loadCachedQuotas(bridgeId) }
        }
        return _toolQuotasByBridge.map { it[bridgeId].orEmpty() }
    }

    internal suspend fun loadCachedQuotas(bridgeId: String) {
        if (bridgeId.isBlank()) return
        val rows = runCatching { db.cacheDao().listByKind(bridgeId, CACHE_QUOTA) }.getOrNull().orEmpty()
        if (rows.isEmpty()) return
        val decoded = buildMap {
            for (row in rows) {
                runCatching { QuotaInfo.ADAPTER.decode(row.payload) }.getOrNull()?.let { q ->
                    put(row.scopeKey, q)
                }
            }
        }
        if (decoded.isEmpty()) return
        _toolQuotasByBridge.update { previous ->
            val cur = previous[bridgeId].orEmpty().toMutableMap()
            var changed = false
            decoded.forEach { (norm, q) ->
                val existing = cur[norm]
                if (existing == null || q.updated_unix_ms > existing.updated_unix_ms) {
                    cur[norm] = q
                    changed = true
                }
            }
            if (!changed) previous else previous + (bridgeId to cur)
        }
    }

    internal fun mergeToolQuotas(bridgeId: String, incoming: Map<String, QuotaInfo>) {
        if (incoming.isEmpty()) return
        val toPersist = mutableListOf<CacheEntryEntity>()
        val now = System.currentTimeMillis()
        _toolQuotasByBridge.update { previous ->
            val cur = previous[bridgeId].orEmpty().toMutableMap()
            incoming.forEach { (k, v) ->
                val norm = normalizeToolKey(k)
                if (norm.isNotEmpty() && v.updated_unix_ms >= (cur[norm]?.updated_unix_ms ?: 0L)) {
                    cur[norm] = v
                    toPersist += CacheEntryEntity(
                        bridgeId = bridgeId,
                        kind = CACHE_QUOTA,
                        scopeKey = norm,
                        payload = QuotaInfo.ADAPTER.encode(v),
                        updatedMs = if (v.updated_unix_ms > 0L) v.updated_unix_ms else now,
                    )
                }
            }
            previous + (bridgeId to cur)
        }
        if (toPersist.isNotEmpty() && bridgeId.isNotBlank()) {
            cacheScope.launch {
                runCatching { db.cacheDao().upsertAll(toPersist) }
            }
        }
    }

    /** 冷启动从本地 Room 恢复最近一次 Hello 快照（工具列表、工作区与能力集合）。 */
    suspend fun loadCachedHello(bridgeId: String): Pair<List<ToolInfo>, List<Workspace>>? {
        helloCache[bridgeId]?.let { return it }
        if (bridgeId.isBlank()) return null
        val entry = runCatching { db.cacheDao().get(bridgeId, CACHE_HELLO, "hello") }.getOrNull() ?: return null
        val h = runCatching { Hello.ADAPTER.decode(entry.payload) }.getOrNull() ?: return null
        val result = h.tools to h.workspaces
        helloCache.putIfAbsent(bridgeId, result)
        bridgeCapsCache.putIfAbsent(bridgeId, h.capabilities.toSet())
        return helloCache[bridgeId] ?: result
    }

    private val configWrites = kotlinx.coroutines.sync.Mutex()

    private fun configKey(tool: String, convId: String, sid: String) =
        normalizeToolKey(tool) + if (convId.isNotBlank()) ":conv:$convId" else ":sid:$sid"

    suspend fun loadCachedSessionConfig(bridgeId: String, convId: String, sid: String, tool: String): SessionConfig? {
        if (bridgeId.isBlank() || tool.isBlank()) return null
        suspend fun read(kind: String, key: String) = runCatching {
            db.cacheDao().get(bridgeId, kind, key)?.let { SessionConfig.ADAPTER.decode(it.payload) }
        }.getOrNull()
        val exact = read(CACHE_SESSION_CONFIG, configKey(tool, convId, sid))
            ?: read(CACHE_SESSION_CONFIG, convId.ifBlank { sid })?.takeIf { it.session_id == sid }
        return exact?.forCache()?.copy(session_id = sid)
            ?: read(CACHE_TOOL_CONFIG, normalizeToolKey(tool))?.catalogOnly(sid)
    }

    fun persistSessionConfig(bridgeId: String, convId: String, sid: String, tool: String, cfg: SessionConfig) {
        if (bridgeId.isBlank() || sid.isBlank() || tool.isBlank()) return
        val key = configKey(tool, convId, sid)
        val now = System.currentTimeMillis()
        // 主线程按接收顺序入锁，序列化与写库在后台串行完成。
        cacheScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            configWrites.withLock {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    runCatching {
                        val entries = buildList {
                            add(CacheEntryEntity(bridgeId, CACHE_SESSION_CONFIG, key, SessionConfig.ADAPTER.encode(cfg.forCache()), now))
                            if (cfg.available_models.isNotEmpty()) {
                                add(CacheEntryEntity(bridgeId, CACHE_TOOL_CONFIG, normalizeToolKey(tool),
                                    SessionConfig.ADAPTER.encode(cfg.catalogOnly("")), now))
                            }
                        }
                        db.cacheDao().upsertAll(entries)
                        db.cacheDao().pruneKind(bridgeId, CACHE_SESSION_CONFIG, MAX_CACHED_SESSION_CONFIGS)
                    }
                }
            }
        }
    }

    private fun normalizeToolKey(tool: String): String =
        tool.trim().lowercase().let { if (it == "agy") "antigravity" else it }

    suspend fun getCachedSession(bridgeId: String, sid: String): SessionEntity? =
        db.sessionDao().getOne(bridgeId, sid)

    internal suspend fun desktopPreview(
        bridgeId: String, request: dev.ddgrcf.sidekick.proto.v1.DesktopPreviewRequest,
    ): dev.ddgrcf.sidekick.proto.v1.DesktopPreviewResponse {
        if (request.action in setOf("start", "interact", "resume", "resume_interact") && bridgeCapsCache[bridgeId]?.contains("desktop_preview_v5") != true) {
            hello(bridgeId)
            check(bridgeCapsCache[bridgeId]?.contains("desktop_preview_v5") == true) {
                tr(R.string.docklet_update_bridge_on_your_computer_and)
            }
        }
        return socketManager.request(bridgeId, timeoutMs = 6000L) { id ->
            Frame(id = id, desktop_preview = request)
        }.desktop_preview_resp ?: error(tr(R.string.docklet_the_computer_returned_no_preview_status))
    }

    suspend fun hello(bridgeId: String): Pair<List<ToolInfo>, List<Workspace>> {
        val resp = socketManager.hello(bridgeId)
        val h = resp.hello
            ?: throw IllegalStateException(tr(R.string.docklet_bridge_did_not_send_hello_protocol))
        // No fallback: without chat identity (conversation id, turn id, draft
        // revision, event seq) a transcript silently mixes conversations, so an
        // older bridge is refused here instead of being served half-correctly.
        if (CHAT_IDENTITY_CAP !in h.capabilities) {
            ChatTrace.e(
                "hello",
                "bridge=${bridgeId.take(8)} does not announce $CHAT_IDENTITY_CAP " +
                    "(agent='${h.agent}' caps=${h.capabilities})",
            )
            throw IllegalStateException(tr(R.string.docklet_this_bridge_version_does_not_support, CHAT_IDENTITY_CAP))
        }
        val result = (h.tools ?: emptyList()) to (h.workspaces ?: emptyList())
        helloCache[bridgeId] = result
        bridgeCapsCache[bridgeId] = h.capabilities.toSet()
        cacheScope.launch {
            runCatching {
                db.cacheDao().upsert(
                    CacheEntryEntity(
                        bridgeId = bridgeId,
                        kind = CACHE_HELLO,
                        scopeKey = "hello",
                        payload = Hello.ADAPTER.encode(h),
                        updatedMs = System.currentTimeMillis(),
                    ),
                )
            }
        }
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
                val conv = e.conversation ?: return@mapNotNull null
                val cid = conv.id.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val kind = when (e.relation) {
                    HistoryRelation.HISTORY_RELATION_SUBAGENT -> "subagent"
                    HistoryRelation.HISTORY_RELATION_FORK -> "fork"
                    else -> ""
                }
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
                    parentId = e.parent_id.takeIf { kind.isNotEmpty() && it != cid }.orEmpty(),
                    relation = kind,
                    resumable = conv.resumable && kind != "subagent",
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

    private val transcripts = TranscriptRepository(db, socketManager, json)

    suspend fun rebindConversation(bridgeId: String, sid: String, fromConvId: String, toConvId: String) =
        transcripts.rebindConversation(bridgeId, sid, fromConvId, toConvId)

    suspend fun fetchMessages(
        bridgeId: String, tool: String, convId: String, sid: String = "",
        forceTailRefresh: Boolean = false, replaceTail: Boolean = false,
    ) = transcripts.fetchMessages(bridgeId, tool, convId, sid, forceTailRefresh, replaceTail)

    suspend fun fetchOlderMessages(
        bridgeId: String, tool: String, convId: String, sid: String = "", limit: Int = TranscriptRepository.FIRST_PAGE_LIMIT,
    ) = transcripts.fetchOlderMessages(bridgeId, tool, convId, sid, limit)

    suspend fun saveIncomingMessages(bridgeId: String, convId: String, sid: String = "", msgs: List<Message>) =
        transcripts.saveIncomingMessages(bridgeId, convId, sid, msgs)

    suspend fun resetMessages(bridgeId: String, convId: String) = transcripts.resetMessages(bridgeId, convId)

    suspend fun markSessionClosed(bridgeId: String, sid: String) {
        db.sessionDao().markClosed(bridgeId, sid)
    }

    suspend fun updateSession(bridgeId: String, session: Session) {
        recordBackend(bridgeId, session)
        val incoming = session.toEntity(bridgeId, System.currentTimeMillis())
        val existing = db.sessionDao().getOne(bridgeId, session.id)
        val merged = incoming.withCachedMetadata(existing)
        db.sessionDao().upsertAll(listOf(merged))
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
        }.agent_maintenance_resp ?: error(tr(R.string.docklet_the_workstation_returned_no_maintenance_result))
        response.session?.let {
            check(it.id == sid && it.conversation?.id == conv) { tr(R.string.docklet_the_returned_session_does_not_match) }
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

    fun supportsDelivery(bridgeId: String) = bridgeCapsCache[bridgeId]?.contains("input_delivery_v1") == true

    internal fun supportsDesktopSessions(id: String) =
        bridgeCapsCache[id]?.contains("desktop_sessions_v1") == true

    internal suspend fun desktopSessions(bridge: String, action: String, token: String) =
        socketManager.request(bridge, timeoutMs = if (action == "claim") 120_000L else 20_000L) { id ->
            Frame(id = id, desktop_sessions = dev.ddgrcf.sidekick.proto.v1.DesktopSessionsRequest(action = action, token = token))
        }.desktop_sessions_resp?.also { reply ->
            if (action == "claim") reply.session?.let { updateSession(bridge, it) }
        } ?: error("missing desktop_sessions_resp")

    // 预览独立分页，不写会话、消息缓存或通知需求。
    internal suspend fun desktopPage(bridge: String, entry: HistoryEntry, before: Long, tail: dev.ddgrcf.sidekick.proto.v1.Message?) =
        socketManager.request(bridge) { id ->
            Frame(id = id, get_messages = dev.ddgrcf.sidekick.proto.v1.GetMessagesRequest(
                tool = entry.tool, conversation_id = requireNotNull(entry.conversation).id,
                before_seq = before, limit = 40,
                anchor = tail?.let { dev.ddgrcf.sidekick.proto.v1.MessageAnchor(seq = it.seq, message_id = it.id) },
            ))
        }.messages ?: error(tr(R.string.docklet_missing_message_history_response))

    internal fun supportsGroups(bridgeId: String) = bridgeCapsCache[bridgeId]?.contains("agent_group_v1") == true

    internal suspend fun agentGroup(bridgeId: String, request: AgentGroupRequest): AgentGroupResponse {
        check(supportsGroups(bridgeId))
        return socketManager.request(bridgeId) { id ->
            Frame(id = id, agent_group = request)
        }.agent_group_resp ?: error("missing agent_group_resp")
    }

    suspend fun sendInput(bridgeId: String, sid: String, text: String, submit: Boolean, optId: String? = null, delivery: String = "") {
        var requestId: Long? = null
        val start = System.nanoTime()
        try {
            socketManager.request(bridgeId) { id ->
                requestId = id
                if (submit) ChatTrace.i("input.request", "sid=$sid optId=$optId req=$id chars=${text.length}")
                Frame(id = id, input = InputRequest(session_id = sid, text = text, submit = submit, delivery = delivery))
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

    fun supportsNativeAccess(bridgeId: String): Boolean =
        bridgeCapsCache[bridgeId]?.contains("native_access_v1") == true

    fun supportsNativePty(bridgeId: String): Boolean =
        bridgeCapsCache[bridgeId]?.contains(NATIVE_PTY_CAP) == true

    private val historyResumer = HistoryResumer()
    private val restores = SessionRestores<Pair<Session, Boolean>>(
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO),
    )
    internal val restoreStatus = restores.status

    internal suspend fun joinRestore(key: RestoreKey): Session? = restores.joinActive(key)?.first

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
        require(cwd.isNotBlank()) { tr(R.string.docklet_session_working_directory_missing) }
        val (session, restored) = restores.await(RestoreKey(bridgeId, tool, conversationId, cwd)) {
            historyResumer.resume(
                bridgeId, tool, conversationId,
                attach = {
                    val live = startSession(bridgeId, tool, cwd, conversationId, attachExisting = true)
                    (live ?: error(tr(R.string.docklet_the_workstation_returned_no_session))) to false
                },
                restore = {
                    val resumed = startSession(bridgeId, tool, cwd, conversationId)
                    (resumed ?: error(tr(R.string.docklet_the_workstation_did_not_return_the))) to true
                },
            )
        }
        if (restored) onRestored()
        return session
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
        forkFrom: String = "",
    ): Session? {
        require(forkFrom.isEmpty() || (tool == "codex" && !attachExisting && !preferMux && resumeConvId.isEmpty() && sourceTerminalId.isEmpty()))
        if (sourceTerminalId.isNotEmpty()) {
            require(tool == "pi" && !attachExisting && !preferMux && resumeConvId.isEmpty())
            if (bridgeCapsCache[bridgeId] == null) hello(bridgeId)
            check(bridgeCapsCache[bridgeId]?.contains("pi_terminal_return_v1") == true) {
                tr(R.string.docklet_update_rust_bridge_first_your_current)
            }
        }
        val resp = socketManager.request(bridgeId, timeoutMs = if (resumeConvId.isBlank()) 60_000L else 120_000L) { id ->
            Frame(
                id = id,
                start_session = StartSessionRequest(
                    tool = tool,
                    cwd = cwd,
                    resume_conversation_id = resumeConvId,
                    attach_existing = if (attachExisting) AttachExisting() else null,
                    fork = forkFrom.takeIf { it.isNotEmpty() }?.let { dev.ddgrcf.sidekick.proto.v1.ForkStart(conversation_id = it) },
                    native = if (forkFrom.isEmpty() && !attachExisting && !preferMux && tool != "shell") NativeStart(source_terminal_id = sourceTerminalId) else null,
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
            if (sess.backend == Backend.BACKEND_RPC && forkFrom.isEmpty() && resumeConvId.isBlank() && sourceTerminalId.isBlank() && !attachExisting) {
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

    internal val handoverInbox = HandoverInbox()

    suspend fun handoverSession(
        bridgeId: String,
        sourceSid: String,
        targetTool: String,
        targetSid: String? = null,
        handoverNote: String,
        includeContext: Boolean = true,
    ): Session? {
        val resp = socketManager.request(bridgeId, timeoutMs = 120_000L) { id ->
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
        val response = resp.handover_session_resp ?: return null
        val target = response.target_session ?: return null
        updateSession(bridgeId, target)
        handoverInbox.put(bridgeId, target.id, HandoverReceipt(response.handed_over_prompt, includeContext, handoverNote))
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
        return resp.browse_host_dirs_resp ?: error(tr(R.string.docklet_the_workstation_returned_no_directory_list))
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
        val added = resp.add_workspace_resp ?: error(tr(R.string.docklet_the_workstation_returned_no_workspace_results))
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

    private val media = MediaRepository(context, socketManager)

    fun getCachedMediaPath(
        bridgeId: String,
        mediaId: String,
        mimeType: String,
        filename: String,
        expectedSizeBytes: Long = 0L,
    ): String? = media.getCachedMediaPath(bridgeId, mediaId, mimeType, filename, expectedSizeBytes)

    suspend fun fetchMedia(
        bridgeId: String,
        mediaId: String,
        mimeType: String,
        filename: String,
        expectedSizeBytes: Long = 0L,
        onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): File = media.fetchMedia(bridgeId, mediaId, mimeType, filename, expectedSizeBytes, onProgress)

    internal suspend fun uploadGroupMedia(
        bridgeId: String, room: String, kind: String, mime: String, name: String, uri: String,
        receipt: GroupUploadReceipt, progress: (Int) -> Unit,
    ) = media.uploadMedia(bridgeId, "", kind, mime, name, uri, progress, groupId = room, groupReceipt = receipt)

    suspend fun uploadMedia(
        bridgeId: String,
        sid: String,
        kind: String,
        mimeType: String,
        filename: String,
        uriString: String,
        onProgress: (Int) -> Unit = {},
    ): String = media.uploadMedia(bridgeId, sid, kind, mimeType, filename, uriString, onProgress)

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
        lastReplyPreview = last_reply_preview,
        activitySinceMs = activity_since_unix_ms,
    )

    companion object {
        const val CACHE_QUOTA = "quota"
        const val CACHE_HELLO = "hello"
        const val CACHE_SESSION_CONFIG = "session_config"
        const val CACHE_TOOL_CONFIG = "tool_config"
        private const val MAX_CACHED_SESSION_CONFIGS = 200
    }
}
