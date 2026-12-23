// 2026-12-23 会话与工程共用顶层排序，工程成员独立排序。
package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.core.store.SessionEntity
import kotlinx.serialization.Serializable

/** 空作用域是会话页，其余作用域使用不随工程名改变的 ID。 */
@Serializable
internal data class ConversationOrder(val scopes: Map<String, List<String>> = emptyMap()) {
    /** 先移除源再找相邻项，下移不会因为旧下标多跳一行。 */
    fun move(scope: String, visible: List<String>, source: String, anchor: String, after: Boolean): ConversationOrder {
        if (source == anchor || anchor !in visible) return this
        val sequence = visible.distinct().filterNot { it == source }.toMutableList()
        sequence.add(sequence.indexOf(anchor) + if (after) 1 else 0, source)
        val present = sequence.toSet()
        val saved = scopes[scope].orEmpty().filterNot { it in present }
        return copy(scopes = scopes + (scope to (sequence + saved)))
    }

    /** 暂时离线的会话保留次序，运行实例取得对话 ID 后随之迁移。 */
    fun bind(rows: List<SessionEntity>): ConversationOrder {
        if (scopes.isEmpty()) return this
        val changes = rows.associate { it.temporaryMemberKey() to it.memberKey() }
        return copy(scopes = scopes.mapValues { (_, keys) -> keys.map { changes[it] ?: it }.distinct() })
    }

    /** 分组占据原目标的位置，解散后剩余成员接替工程的位置。 */
    fun replace(key: String, replacement: String): ConversationOrder {
        val order = scopes[""] ?: return this
        if (key !in order || key == replacement) return this
        return copy(scopes = scopes + ("" to order.filterNot { it == replacement }.map { if (it == key) replacement else it }))
    }

    /** 未手动排序的范围继续使用数据库顺序，新会话追加，置顶仍优先。 */
    fun <T> sorted(scope: String, rows: List<T>, pinned: (T) -> Boolean, key: (T) -> String): List<T> {
        val ranks = scopes[scope].orEmpty().withIndex().associate { it.value to it.index }
        return rows.sortedWith(compareByDescending<T> { pinned(it) }.thenBy { ranks[key(it)] ?: Int.MAX_VALUE })
    }
}

/** 用真实成员或工程标识落位，避免把屏幕坐标保存为序号。 */
internal data class InsertAt(val scope: String, val anchor: String, val after: Boolean)

/** 拖动中的工程使用现有的封面和成员，不创建虚拟会话。 */
internal data class DraggedRow(val session: SessionEntity?, val block: ProjectBlock? = null) {
    val sid = session?.sid ?: "folder:${requireNotNull(block?.folder).id}"
    val key = session?.memberKey() ?: sid
}

/** 每个顶层单元单独排序，工程成员顺序不影响工程位置。 */
internal fun orderedBlocks(rows: List<SessionEntity>, projects: List<ConversationProject>,
    owners: Map<String, ConversationProject>, order: ConversationOrder, pinned: (SessionEntity) -> Boolean): List<ProjectBlock> {
    val units = projectBlocks(rows, projects, owners).flatMap { block ->
        val folder = block.folder
        if (folder == null) block.rows.map { ProjectBlock(null, listOf(it)) }
        else listOf(block.copy(rows = order.sorted(folder.id, block.rows, pinned) { it.memberKey() }))
    }
    return order.sorted("", units, { it.folder == null && pinned(it.rows.first()) }) { it.orderKey() }
}

/** 工程采用独立前缀，避免与成员键重合。 */
internal fun ProjectBlock.orderKey() = folder?.let { "folder:${it.id}" } ?: rows.single().memberKey()
