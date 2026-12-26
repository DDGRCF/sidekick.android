package dev.ddgrcf.sidekick.motion.behavior

import dev.ddgrcf.sidekick.motion.Scene

enum class Familiarity { NEW, FAMILIAR, CLOSE }

data class Bond(val chats: Int = 0, val duels: Int = 0) {
    val level: Familiarity get() = when {
        chats + duels >= 6 -> Familiarity.CLOSE
        chats + duels >= 2 -> Familiarity.FAMILIAR
        else -> Familiarity.NEW
    }
    fun add(other: Bond) = Bond((chats + other.chats).coerceAtMost(99), (duels + other.duels).coerceAtMost(99))
}

/** 无向关系。每个工作站保留最近互动的 64 对，读取不会改变顺序。 */
class Friendships {
    private val pairs = linkedMapOf<Pair<String, String>, Bond>()
    private fun key(a: String, b: String) = if (a < b) a to b else b to a

    operator fun get(a: String, b: String) = pairs[key(a, b)] ?: Bond()

    fun add(a: String, b: String, bond: Bond) {
        if (a == b || a.isBlank() || b.isBlank() || bond.chats !in 0..99 || bond.duels !in 0..99) return
        if (bond.chats + bond.duels == 0) return
        val pair = key(a, b)
        val previous = pairs.remove(pair) ?: Bond()
        pairs[pair] = previous.add(bond)
        if (pairs.size > 64) pairs.remove(pairs.keys.first())
    }

    fun each(block: (String, String, Bond) -> Unit) {
        pairs.forEach { (key, bond) -> block(key.first, key.second, bond) }
    }

    fun replace(id: String, replacement: String = "") {
        if (id.isBlank() || id == replacement) return
        for ((pair, bond) in pairs.toMap()) {
            if (id != pair.first && id != pair.second) continue
            pairs.remove(pair)
            add(replacement, if (id == pair.first) pair.second else pair.first, bond)
        }
    }
}

/** 编辑期间只累计增量。每次打开编辑器每对最多记两次，取消编辑即可丢弃。 */
class Visit(private val known: Friendships = Friendships()) {
    val changes = Friendships()
    fun bond(a: String, b: String) = known[a, b].add(changes[a, b])

    fun complete(a: String, b: String, scene: Scene) {
        val delta = changes[a, b]
        if (delta.chats + delta.duels >= 2) return
        when (scene) {
            Scene.CHAT -> changes.add(a, b, Bond(chats = 1))
            Scene.SPAR -> changes.add(a, b, Bond(duels = 1))
            else -> Unit
        }
    }
}
