package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.proto.v1.SessionConfig
import kotlin.math.roundToInt

// 工具级缓存只能复用目录。会话模型、用量和权限不得跨对话借用。
internal fun SessionConfig.catalogOnly(sid: String) = SessionConfig(
    session_id = sid,
    available_models = available_models.map { it.copy(current = false) },
)

internal fun SessionConfig.forCache() = copy(
    is_running = false, turn_started_unix_ms = 0L, supports_steer = false,
    supports_mid_turn_config = false, supports_interrupt = false,
)

// 调用方先核对工作站、工具、对话和读取代次。只合并展示数据，运行态始终用本次快照。
internal fun SessionConfig.withMetadataFrom(previous: SessionConfig?, tool: String): SessionConfig {
    if (previous == null) return this
    val selected = model.ifBlank { previous.model }
    val same = previous.model == selected || previous.model.isBlank()
    val old = previous.context_usage.takeIf { same }
    val incoming = context_usage
    val acp = tool.lowercase() in setOf("antigravity", "agy", "opencode", "devin", "grok")
    val usage = when {
        incoming == null -> old
        old == null -> incoming
        else -> {
            val keepCount = incoming.used_tokens == 0L && (incoming.percent < 0 || acp) && old.used_tokens > 0
            val base = if (keepCount) old else incoming
            val capacity = incoming.max_tokens.takeIf { it > 0 } ?: old.max_tokens
            if (capacity <= 0 || capacity == base.max_tokens) base
            else base.copy(
                max_tokens = capacity,
                percent = if (base.used_tokens == 0L && base.percent < 0) -1
                    else (100.0 * base.used_tokens / capacity).roundToInt().coerceIn(0, 100),
            )
        }
    }
    val modelQuota = tool.equals("pi", true) || tool.equals("omp", true)
    val priorQuota = previous.quota
    val freshQuota = quota
    return copy(
        model = selected,
        available_models = available_models.ifEmpty {
            previous.available_models.map { it.copy(current = it.id == selected) }
        },
        context_usage = usage,
        quota = when {
            modelQuota -> freshQuota
            freshQuota == null -> priorQuota
            priorQuota != null && priorQuota.updated_unix_ms > freshQuota.updated_unix_ms -> priorQuota
            else -> freshQuota
        },
    )
}
