package dev.ddgrcf.sidekick.core.store

import androidx.room3.Entity
import androidx.room3.Index

@Entity(tableName = "sessions", primaryKeys = ["bridgeId", "sid"])
data class SessionEntity(
    val bridgeId: String,
    val sid: String,
    val tool: String,
    val cwd: String,
    val title: String?,
    val convId: String?,
    val live: Boolean,
    val lastActivityMs: Long,
    val updatedMs: Long,
    val activity: String = "",
    val statusText: String = "",
    val activitySinceMs: Long = 0L,
    @androidx.room3.ColumnInfo(defaultValue = "''") val lastReplyPreview: String = "",
)

/**
 * One transcript message.
 *
 * [sid] duplicates the session that produced it so a screen can render local history before the
 * provider's conversation id is known: a freshly resumed session has no `convId` until the bridge
 * answers `list_sessions`, and without this column the phone would sit on an empty `_pending_`
 * partition and show a blank conversation for a session that has history.
 */
@Entity(
    tableName = "messages",
    primaryKeys = ["bridgeId", "convId", "seq"],
    indices = [Index("bridgeId", "sid")],
)
data class MessageEntity(
    val bridgeId: String,
    val convId: String,
    val seq: Long,
    val role: String,
    val partsJson: String,
    val messageId: String = "",
    val createdMs: Long,
    val model: String?,
    val sid: String = "",
)

@Entity(tableName = "history", primaryKeys = ["bridgeId", "convId"])
data class HistoryEntity(
    val bridgeId: String,
    val convId: String,
    val tool: String,
    val cwd: String,
    val title: String?,
    val preview: String?,
    val updatedMs: Long,
    val liveSid: String?,
    @androidx.room3.ColumnInfo(defaultValue = "''") val parentId: String = "",
    @androidx.room3.ColumnInfo(defaultValue = "''") val relation: String = "",
    @androidx.room3.ColumnInfo(defaultValue = "0") val resumable: Boolean = false,
)

/**
 * 通用本地快照缓存表，存放 Wire Protobuf 二进制快照（额度、Hello 能力与工具目录、会话模型配置等）。
 * 仅用于首屏瞬时展示；写操作仍以 Bridge 实时确认响应为准。
 */
@Entity(tableName = "cache_entries", primaryKeys = ["bridgeId", "kind", "scopeKey"])
data class CacheEntryEntity(
    val bridgeId: String,
    val kind: String,
    val scopeKey: String,
    val payload: ByteArray,
    val updatedMs: Long,
) {
    override fun equals(other: Any?): Boolean =
        other is CacheEntryEntity && bridgeId == other.bridgeId && kind == other.kind &&
            scopeKey == other.scopeKey && updatedMs == other.updatedMs && payload.contentEquals(other.payload)

    override fun hashCode(): Int {
        var result = bridgeId.hashCode()
        result = 31 * result + kind.hashCode()
        result = 31 * result + scopeKey.hashCode()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + updatedMs.hashCode()
        return result
    }
}
