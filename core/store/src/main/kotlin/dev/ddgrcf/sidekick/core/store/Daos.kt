// 2026-12-22 历史查找支持返回定位和已同步正文跳转。
package dev.ddgrcf.sidekick.core.store

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

private fun String?.withCachedTitle(tool: String, cwd: String, previous: String?): String? {
    fun String?.meaningful() = !isNullOrBlank() && trim() != tool && trim() != "$tool · ${cwd.substringAfterLast('/')}"
    return if (!meaningful() && previous.meaningful()) previous else this
}

fun SessionEntity.withCachedMetadata(old: SessionEntity?): SessionEntity {
    if (old == null || bridgeId != old.bridgeId || tool != old.tool) return this
    if (convId.isNullOrBlank() && sid != old.sid) return this
    if (!convId.isNullOrBlank() && convId != old.convId) return this
    return copy(
        convId = convId?.takeIf { it.isNotBlank() } ?: old.convId,
        title = title.withCachedTitle(tool, cwd, old.title),
        lastReplyPreview = lastReplyPreview.ifBlank { old.lastReplyPreview },
    )
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions WHERE bridgeId = :bridgeId ORDER BY live DESC, lastActivityMs DESC")
    fun observeByBridge(bridgeId: String): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE bridgeId = :bridgeId")
    suspend fun listByBridge(bridgeId: String): List<SessionEntity>

    @Upsert
    suspend fun upsertAll(items: List<SessionEntity>)

    @Query("DELETE FROM sessions WHERE bridgeId = :bridgeId")
    suspend fun deleteByBridge(bridgeId: String)

    @androidx.room3.Transaction
    suspend fun replaceByBridge(bridgeId: String, items: List<SessionEntity>) {
        val current = listByBridge(bridgeId)
        val curBySid = current.associateBy { it.sid }
        val curNormalized = current.associate { it.sid to it.copy(updatedMs = 0L) }
        val byConversation = current.filterNot { it.convId.isNullOrBlank() }.associateBy { it.tool to it.convId }
        val merged = items.map { next ->
            next.withCachedMetadata(byConversation[next.tool to next.convId] ?: curBySid[next.sid])
        }
        val nextMap = merged.associateBy { it.sid }
        val nextIds = nextMap.keys
        for (old in current) {
            if (old.sid !in nextIds) {
                deleteBySid(bridgeId, old.sid)
            }
        }
        val changed = nextMap.values.filter { curNormalized[it.sid] != it.copy(updatedMs = 0L) }
        if (changed.isNotEmpty()) upsertAll(changed)
    }

    @Query("UPDATE sessions SET live = 0 WHERE bridgeId = :bridgeId AND sid = :sid")
    suspend fun markClosed(bridgeId: String, sid: String)

    @Query("DELETE FROM sessions WHERE bridgeId = :bridgeId AND sid = :sid")
    suspend fun deleteBySid(bridgeId: String, sid: String)

    @Query("SELECT * FROM sessions WHERE bridgeId = :bridgeId AND sid = :sid LIMIT 1")
    suspend fun getOne(bridgeId: String, sid: String): SessionEntity?
}

data class MessageSize(val seq: Long, val bytes: Long)

// 同一次压缩只允许由进行中转为完成或失败。重连快照可能晚于实时结果落库。
private fun MessageEntity.isStaleStartAfter(old: MessageEntity): Boolean =
    role == "ROLE_SYSTEM" && old.role == role && messageId == old.messageId &&
        (messageId.isNotBlank() || createdMs == old.createdMs) &&
        partsJson.contains("\"kind\":\"compact_started\"") &&
        (old.partsJson.contains("\"kind\":\"compact_completed\"") ||
            old.partsJson.contains("\"kind\":\"compact_failed\""))

@Dao
interface MessageDao {
    /** 沿现有会话主键倒序分页，字面匹配不把百分号和下划线解释为通配符。 */
    @Query(
        "SELECT * FROM messages WHERE bridgeId = :bridge AND role IN ('ROLE_USER','ROLE_ASSISTANT','USER','ASSISTANT') " +
            "AND (:beforeId IS NULL OR convId < :beforeId OR (convId = :beforeId AND seq < :beforeSeq)) " +
            "AND instr(lower(partsJson), lower(:needle)) > 0 ORDER BY convId DESC, seq DESC LIMIT 32",
    )
    suspend fun searchTextPage(bridge: String, needle: String, beforeId: String?, beforeSeq: Long): List<MessageEntity>

    @Query(
        "SELECT seq, length(CAST(partsJson AS BLOB)) AS bytes FROM messages " +
            "WHERE bridgeId = :bridge AND convId = :conversation AND seq <= :through ORDER BY seq DESC LIMIT 201",
    )
    suspend fun recentSizes(bridge: String, conversation: String, through: Long): List<MessageSize>

    // Only walk the sequence index until the beginning of the oldest requested turn.
    @Query(
        "SELECT COALESCE((SELECT seq FROM messages WHERE bridgeId = :bridge AND convId = :conversation " +
            "AND role = 'ROLE_USER' AND seq <= (SELECT seq FROM messages WHERE bridgeId = :bridge " +
            "AND convId = :conversation AND seq <= :through ORDER BY seq DESC LIMIT 1 OFFSET :skip) " +
            "ORDER BY seq DESC LIMIT 1), 0)",
    )
    suspend fun windowStart(bridge: String, conversation: String, through: Long, skip: Int): Long

    // A reset can remove the anchor. In that case expose the replacement transcript immediately.
    @Query(
        "SELECT * FROM messages WHERE bridgeId = :bridge AND convId = :conversation AND seq >= " +
            "COALESCE((SELECT seq FROM messages WHERE bridgeId = :bridge AND convId = :conversation AND seq = :start), 0) " +
            "ORDER BY seq ASC",
    )
    fun observeWindow(bridge: String, conversation: String, start: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE bridgeId = :bridgeId AND convId = :convId ORDER BY seq ASC")
    fun observeMessages(bridgeId: String, convId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE bridgeId = :bridgeId AND convId = :convId ORDER BY seq DESC LIMIT :limit")
    suspend fun latestMessages(bridgeId: String, convId: String, limit: Int): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages WHERE bridgeId = :bridgeId AND convId = :convId AND seq > :seq")
    suspend fun countAfter(bridgeId: String, convId: String, seq: Long): Int

    @Query("SELECT * FROM messages WHERE bridgeId = :bridgeId AND convId = :convId AND role LIKE '%USER%' ORDER BY seq ASC LIMIT 1")
    suspend fun openingRequest(bridgeId: String, convId: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE bridgeId = :bridgeId AND convId = :convId AND role LIKE '%USER%' ORDER BY seq DESC LIMIT 8")
    suspend fun recentRequests(bridgeId: String, convId: String): List<MessageEntity>


    /**
     * Earliest cached user message of a session, used as a last-resort title when neither the
     * bridge nor the local AI meta has one (mux / lease sessions report an empty title).
     */
    @Query(
        "SELECT * FROM messages WHERE bridgeId = :bridgeId AND role LIKE '%USER%' " +
            "AND (convId = :convId OR sid = :sid) ORDER BY createdMs ASC, seq ASC LIMIT 1",
    )
    suspend fun firstUserMessage(bridgeId: String, convId: String, sid: String): MessageEntity?

    /**
     * Local history for a session whose provider conversation id is not known yet. The screen
     * shows these messages immediately instead of waiting for the bridge round trip that resolves
     * the conversation.
     *
     * Only ONE conversation is returned. A session that was rebound to a new conversation can hold
     * rows under two conversation ids at once, and each conversation numbers its own `seq` from 1,
     * so reading the whole sid partition interleaved two numbering spaces and rendered two
     * transcripts shuffled into each other. The newest conversation wins; [convIdsForSid] reports
     * the overlap so the rebind that removes it can be verified.
     */
    @Query(
        "SELECT * FROM messages WHERE bridgeId = :bridgeId AND sid = :sid AND convId = (" +
            "SELECT convId FROM messages WHERE bridgeId = :bridgeId AND sid = :sid " +
            "GROUP BY convId ORDER BY MAX(createdMs) DESC, MAX(seq) DESC LIMIT 1" +
            ") ORDER BY seq ASC",
    )
    fun observeMessagesBySid(bridgeId: String, sid: String): Flow<List<MessageEntity>>

    @Query(
        "SELECT * FROM messages WHERE bridgeId = :bridgeId AND sid = :sid AND convId = (" +
            "SELECT convId FROM messages WHERE bridgeId = :bridgeId AND sid = :sid " +
            "GROUP BY convId ORDER BY MAX(createdMs) DESC, MAX(seq) DESC LIMIT 1" +
            ") ORDER BY seq DESC LIMIT :limit",
    )
    suspend fun latestMessagesBySid(bridgeId: String, sid: String, limit: Int): List<MessageEntity>

    /** Conversation ids that hold rows for one session. More than one means an unfinished rebind. */
    @Query("SELECT DISTINCT convId FROM messages WHERE bridgeId = :bridgeId AND sid = :sid")
    suspend fun convIdsForSid(bridgeId: String, sid: String): List<String>

    /** Session ids that hold rows for one conversation. More than one means cross-talk or a stale cache. */
    @Query("SELECT DISTINCT sid FROM messages WHERE bridgeId = :bridgeId AND convId = :convId AND sid != ''")
    suspend fun sidsForConv(bridgeId: String, convId: String): List<String>

    @Query("SELECT * FROM messages WHERE bridgeId = :bridgeId AND sid = :sid AND convId = :fromConvId ORDER BY seq ASC")
    suspend fun listBySidAndConv(bridgeId: String, sid: String, fromConvId: String): List<MessageEntity>

    @Query("DELETE FROM messages WHERE bridgeId = :bridgeId AND sid = :sid AND convId = :fromConvId")
    suspend fun deleteBySidAndConv(bridgeId: String, sid: String, fromConvId: String)

    /** Re-home cached rows once the real conversation id arrives without failing on overlapping seq keys. */
    @androidx.room3.Transaction
    suspend fun rebindConversation(bridgeId: String, sid: String, fromConvId: String, toConvId: String) {
        if (fromConvId.isBlank() || toConvId.isBlank() || fromConvId == toConvId) return
        val rows = listBySidAndConv(bridgeId, sid, fromConvId)
        if (rows.isNotEmpty()) {
            insertMissing(rows.map { it.copy(convId = toConvId) })
            deleteBySidAndConv(bridgeId, sid, fromConvId)
        }
    }

    @Query("SELECT COALESCE(MAX(seq), 0) FROM messages WHERE bridgeId = :bridgeId AND convId = :convId")
    suspend fun maxSeq(bridgeId: String, convId: String): Long

    @Query("SELECT MIN(seq) FROM messages WHERE bridgeId = :bridgeId AND convId = :convId")
    suspend fun minSeq(bridgeId: String, convId: String): Long?

    /**
     * Earliest cached system row still in `compact_started` state within the recent tail.
     * Scanning only the newest 80 rows via the `(bridgeId, convId, seq)` primary key keeps
     * session switching sub-millisecond even on transcripts with thousands of large tool rows.
     */
    @Query(
        "SELECT MIN(seq) FROM (" +
            "SELECT seq, role, partsJson FROM messages " +
            "WHERE bridgeId = :bridgeId AND convId = :convId " +
            "ORDER BY seq DESC LIMIT 80" +
            ") WHERE role LIKE '%SYSTEM%' AND partsJson LIKE '%compact_started%'",
    )
    suspend fun earliestPendingCompactSeq(bridgeId: String, convId: String): Long?

    @androidx.room3.Insert(onConflict = androidx.room3.OnConflictStrategy.IGNORE)
    suspend fun insertMissing(items: List<MessageEntity>)

    // 仅检查尾部，避免正常的历史分页边界被误判成丢失。
    @Query(
        "SELECT MIN(t.seq) FROM (SELECT seq FROM messages WHERE bridgeId = :bridgeId AND convId = :convId " +
            "ORDER BY seq DESC LIMIT 500) t WHERE t.seq < :high AND NOT EXISTS " +
            "(SELECT 1 FROM messages m WHERE m.bridgeId = :bridgeId AND m.convId = :convId AND m.seq = t.seq + 1)",
    )
    suspend fun firstTailGap(bridgeId: String, convId: String, high: Long): Long?

    @Query("SELECT * FROM messages WHERE bridgeId = :bridgeId AND convId = :convId AND seq IN (:seqs)")
    suspend fun rowsAt(bridgeId: String, convId: String, seqs: List<Long>): List<MessageEntity>

    // History and live replay can overlap. Avoid invalidating the whole transcript on identical rows.
    @androidx.room3.Transaction
    suspend fun saveChanged(bridgeId: String, convId: String, items: List<MessageEntity>): Int {
        val changed = mutableMapOf<Long, MessageEntity>()
        for (item in items) {
            val previous = changed[item.seq]
            if (previous == null || !item.isStaleStartAfter(previous)) changed[item.seq] = item
        }
        for (keys in changed.keys.chunked(500)) {
            for (row in rowsAt(bridgeId, convId, keys)) {
                val next = changed.getValue(row.seq)
                if (next == row || next.isStaleStartAfter(row)) changed.remove(row.seq)
            }
        }
        if (changed.isNotEmpty()) upsertAll(changed.values.toList())
        return changed.size
    }

    @androidx.room3.Transaction
    suspend fun mergeHistoryPage(
        bridgeId: String, convId: String, expectedMax: Long, items: List<MessageEntity>,
        reset: Boolean, pruneAfter: Long?, expectedTail: MessageEntity? = null,
    ): Boolean {
        val current = latestMessages(bridgeId, convId, 1).firstOrNull()
        if ((current?.seq ?: 0L) != expectedMax || (expectedTail != null && current != expectedTail)) {
            // 请求发出后推送已落库。迟到的历史页只补空位，不能覆盖或删除新消息。
            if (!reset && items.isNotEmpty()) insertMissing(items)
            return false
        }
        require(!reset || pruneAfter == null)
        if (reset && current != null) {
            // 重连时 Bridge 可能仍在加载。空页和同链的短前缀不能证明尾部已删除。
            if (items.isEmpty()) return false
            val bySeq = items.associateBy { it.seq }
            val overlap = bySeq.keys.chunked(500).flatMap { rowsAt(bridgeId, convId, it) }
            val sameChain = overlap.isNotEmpty() && overlap.all { old ->
                val remote = bySeq.getValue(old.seq)
                old.role == remote.role && old.messageId == remote.messageId &&
                    old.createdMs == remote.createdMs &&
                    (old.messageId.isNotBlank() || old.partsJson == remote.partsJson)
            }
            if (sameChain && bySeq.keys.max() < current.seq) return false
            // 窗口刷新仅覆盖已确认的行，保留用户之前加载的更早分页。
            if (!sameChain) resetMessages(bridgeId, convId)
        }
        if (pruneAfter != null && current != null && current.seq > pruneAfter) {
            // 压缩占位符可撤销，不能顺带裁掉其后的回答。
            if (current.seq != pruneAfter + 1 || !current.role.contains("SYSTEM") ||
                !current.partsJson.contains("compact_started")
            ) return false
        }
        if (items.isNotEmpty()) {
            if (items.all { it.seq > expectedMax }) upsertAll(items)
            else saveChanged(bridgeId, convId, items)
        }
        if (pruneAfter != null) deleteMessagesAfterSeq(bridgeId, convId, pruneAfter)
        return true
    }

    @Upsert
    suspend fun upsertAll(items: List<MessageEntity>)

    @Query("DELETE FROM messages WHERE bridgeId = :bridgeId AND convId = :convId")
    suspend fun resetMessages(bridgeId: String, convId: String)

    @Query("DELETE FROM messages WHERE bridgeId = :bridgeId AND convId = :convId AND seq > :maxSeq")
    suspend fun deleteMessagesAfterSeq(bridgeId: String, convId: String, maxSeq: Long)

    @androidx.room3.Transaction
    suspend fun replaceMessages(bridgeId: String, convId: String, items: List<MessageEntity>) {
        resetMessages(bridgeId, convId)
        if (items.isNotEmpty()) {
            upsertAll(items)
        }
    }

    @Query("DELETE FROM messages WHERE bridgeId = :bridgeId")
    suspend fun deleteByBridge(bridgeId: String)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history WHERE bridgeId = :bridge AND convId = :id AND tool = :tool")
    fun observeEntry(bridge: String, tool: String, id: String): Flow<HistoryEntity?>


    @Query("SELECT * FROM history WHERE bridgeId = :bridgeId ORDER BY updatedMs DESC")
    fun observeByBridge(bridgeId: String): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE bridgeId = :bridgeId")
    suspend fun listByBridge(bridgeId: String): List<HistoryEntity>

    @Upsert
    suspend fun upsertAll(items: List<HistoryEntity>)

    @Query("DELETE FROM history WHERE bridgeId = :bridgeId")
    suspend fun deleteByBridge(bridgeId: String)

    @androidx.room3.Transaction
    suspend fun replaceByBridge(bridgeId: String, items: List<HistoryEntity>) {
        val current = listByBridge(bridgeId).associateBy { it.convId }
        val merged = items.map { next ->
            val old = current[next.convId]
            if (old != null && old.tool == next.tool) {
                next.copy(
                    title = next.title.withCachedTitle(next.tool, next.cwd, old.title),
                    preview = next.preview?.takeIf { it.isNotBlank() } ?: old.preview,
                )
            } else {
                next
            }
        }
        val next = merged.associateBy { it.convId }
        val removed = current.keys - next.keys
        for (ids in removed.chunked(500)) deleteHistoryRows(bridgeId, ids)
        val changed = next.values.filter { current[it.convId] != it }
        if (changed.isNotEmpty()) upsertAll(changed)
    }

    @Query("DELETE FROM history WHERE bridgeId = :bridgeId AND convId IN (:ids)")
    suspend fun deleteHistoryRows(bridgeId: String, ids: List<String>)

    @Query("DELETE FROM history WHERE bridgeId = :bridgeId AND convId = :convId")
    suspend fun deleteByConvId(bridgeId: String, convId: String)
}

@Dao
interface CacheDao {
    @Query("SELECT * FROM cache_entries WHERE bridgeId = :bridgeId AND kind = :kind AND scopeKey = :scopeKey LIMIT 1")
    suspend fun get(bridgeId: String, kind: String, scopeKey: String): CacheEntryEntity?

    @Query("SELECT * FROM cache_entries WHERE bridgeId = :bridgeId AND kind = :kind ORDER BY updatedMs DESC")
    suspend fun listByKind(bridgeId: String, kind: String): List<CacheEntryEntity>

    @Upsert
    suspend fun upsert(entry: CacheEntryEntity)

    @Upsert
    suspend fun upsertAll(entries: List<CacheEntryEntity>)

    @Query("DELETE FROM cache_entries WHERE bridgeId = :bridgeId")
    suspend fun deleteByBridge(bridgeId: String)

    @Query(
        "DELETE FROM cache_entries WHERE bridgeId = :bridgeId AND kind = :kind AND scopeKey NOT IN (" +
            "SELECT scopeKey FROM cache_entries WHERE bridgeId = :bridgeId AND kind = :kind " +
            "ORDER BY updatedMs DESC LIMIT :keep)",
    )
    suspend fun pruneKind(bridgeId: String, kind: String, keep: Int)
}
