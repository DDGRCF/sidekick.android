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

@Entity(tableName = "session_ai_meta", primaryKeys = ["bridgeId", "sessionKey"])
data class SessionAiMetaEntity(
    val bridgeId: String,
    val sessionKey: String,
    val smartTitle: String = "",
    val shortDigest: String = "",
    val summaryMarkdown: String = "",
    val touchedFilesCsv: String = "",
    @androidx.room3.ColumnInfo(defaultValue = "0") val titleMsgSeq: Long = 0L,
    val coveredMsgSeq: Long = 0L,
    val modelId: String = "",
    val updatedMs: Long = 0L,
)
