package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.vm.ConversationKey
import dev.ddgrcf.sidekick.vm.liveKey

internal data class HistoryGroup(
    val main: HistoryEntity,
    val related: List<HistoryEntity> = emptyList(),
    val tasks: List<BackgroundTask> = emptyList(),
) {
    val count get() = related.size + tasks.count { it.history == null }

    fun running(isWorking: (HistoryEntity) -> Boolean): Int =
        tasks.count { it.running } + related.count { child ->
            child.relation == "subagent" && tasks.none { it.history == child } && isWorking(child)
        }
}

internal fun HistoryEntity.branchKey() = "$bridgeId:$tool:$convId"

internal fun HistoryEntity.historyKey(id: String = convId) = ConversationKey(bridgeId, tool, id)

/** 仅按当前可见的记录聚合。缓存每条路径的根，深层分支也只需遍历一次。 */
internal fun historyGroups(entries: List<HistoryEntity>, searching: Boolean = false): List<HistoryGroup> {
    if (searching) return entries.map { HistoryGroup(it) }
    val index = entries.associateBy { it.historyKey() }
    val roots = mutableMapOf<ConversationKey, ConversationKey>()
    for (start in index.keys) {
        if (start in roots) continue
        val path = linkedSetOf<ConversationKey>()
        var key = start
        while (key !in roots && path.add(key)) {
            val entry = index.getValue(key)
            if (entry.parentId.isBlank() || (entry.relation != "subagent" && entry.relation != "fork")) break
            val parent = entry.historyKey(entry.parentId)
            if (parent !in index) break
            key = parent
        }
        // 环路中以首次重复的记录为组入口，所有成员仍可访问。
        val root = roots[key] ?: key
        for (member in path) roots[member] = root
    }
    return index.values.groupBy { roots.getValue(it.historyKey()) }.map { (key, members) ->
        val main = index.getValue(key)
        HistoryGroup(main, members.filterNot { it === main })
    }
}

/** 有效的实时标题优先。工具名和工作目录是 Bridge 启动时的占位文字。 */
internal fun conversationTitle(live: String?, past: HistoryEntity): String {
    val name = live?.trim().orEmpty()
    val dir = past.cwd.substringAfterLast('/')
    val placeholder = name == past.tool || name == "${past.tool} · $dir"
    return name.takeUnless { it.isBlank() || placeholder }
        ?: past.title?.trim()?.takeIf { it.isNotEmpty() }
        ?: name.ifBlank { past.convId }
}

/** 仅按电脑、工具和对话 ID 对齐，避免把另一个目录相同的会话改名。 */
internal fun historyWithLiveTitles(
    history: List<HistoryEntity>,
    live: Map<ConversationKey, SessionEntity>,
): List<HistoryEntity> = history.map { entry ->
    val session = live[entry.historyKey()] ?: return@map entry
    val title = conversationTitle(session.title, entry)
    if (title == entry.title) entry else entry.copy(title = title)
}

/** 活动会话可能尚未进入历史页，或本身是 Fork。按它自己的 ID 查找后代，忽略循环引用。 */
internal fun sessionRelations(
    entries: List<HistoryEntity>,
    sessions: List<SessionEntity>,
    activities: Map<String, SessionLiveActivity> = emptyMap(),
    archived: Set<String> = emptySet(),
): Map<ConversationKey, HistoryGroup> {
    val children = entries.filter { it.parentId.isNotBlank() && (it.relation == "fork" || it.relation == "subagent") }
        .groupBy { it.historyKey(it.parentId) }
    val index = entries.associateBy { it.historyKey() }
    return buildMap {
        for (session in sessions) {
            val key = session.liveKey() ?: continue
            val snapshot = activities[session.sid]?.tasks?.takeIf {
                it.tool == key.tool && it.conversation == key.convId
            }
            if (key !in children && snapshot == null) continue
            val seen = mutableSetOf(key)
            val queue = ArrayDeque<ConversationKey>()
            val related = mutableListOf<HistoryEntity>()
            queue.add(key)
            while (queue.isNotEmpty()) {
                for (child in children[queue.removeFirst()].orEmpty()) {
                    if (!seen.add(child.historyKey())) continue
                    related.add(child)
                    queue.add(child.historyKey())
                }
            }
            // Claude 原生任务使用短编号，历史子会话使用带父编号的完整键。
            val tasks = snapshot?.rows.orEmpty().mapNotNull { row ->
                if (row.id.isBlank()) return@mapNotNull null
                val id = if (key.tool == "claude" && !row.id.startsWith("${key.convId}:agent-"))
                    "${key.convId}:agent-${row.id}" else row.id
                if ("${key.bridgeId}:$id" in archived) return@mapNotNull null
                val child = related.find { it.relation == "subagent" && it.convId == id }
                val status = when (row.state) {
                    "previous" -> BackgroundTaskStatus.PREVIOUSLY_RUNNING
                    "dispatched" -> BackgroundTaskStatus.DISPATCHED
                    else -> taskStatus(row.state, true) ?: BackgroundTaskStatus.UNKNOWN
                }
                BackgroundTask(row.id, child?.title.orEmpty(), status, child)
            }.distinctBy { it.id }
            if (related.isEmpty() && tasks.isEmpty()) continue
            val main = index[key] ?: HistoryEntity(key.bridgeId, key.convId, key.tool, session.cwd,
                session.title, null, session.updatedMs, session.sid)
            put(key, HistoryGroup(main, related, tasks))
        }
    }
}
