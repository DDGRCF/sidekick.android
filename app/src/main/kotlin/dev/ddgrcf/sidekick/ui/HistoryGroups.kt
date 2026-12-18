package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.vm.ConversationKey

internal data class HistoryGroup(
    val main: HistoryEntity,
    val related: List<HistoryEntity> = emptyList(),
)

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
