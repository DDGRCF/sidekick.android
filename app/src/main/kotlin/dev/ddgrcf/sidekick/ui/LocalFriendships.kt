package dev.ddgrcf.sidekick.ui

import android.content.SharedPreferences
import android.net.Uri
import dev.ddgrcf.sidekick.motion.behavior.Bond
import dev.ddgrcf.sidekick.motion.behavior.Friendships
import dev.ddgrcf.sidekick.motion.behavior.Visit

/** 关系以会话键为准，重名、换头像不会混淆。与头像在同一个编辑事务里写入。 */
internal class LocalFriendships(private val prefs: SharedPreferences, bridge: String) {
    private val key = "${bridge.length}:$bridge:friendships"

    private fun read(): Friendships {
        val graph = Friendships()
        prefs.getString(key, null)?.lineSequence()?.take(64)?.forEach { row ->
            val f = row.split('|')
            if (f.size != 4) return@forEach
            val chats = f[2].toIntOrNull() ?: return@forEach
            val duels = f[3].toIntOrNull() ?: return@forEach
            graph.add(Uri.decode(f[0]), Uri.decode(f[1]), Bond(chats, duels))
        }
        return graph
    }

    fun visit(id: String, alias: String) = Visit(read().apply { replace(alias, id.ifBlank { alias }) })

    fun save(editor: SharedPreferences.Editor, id: String, alias: String, visit: Visit?) {
        if (visit == null && (alias.isBlank() || alias == id || !prefs.contains(key))) return
        val graph = read()
        graph.replace(alias, id)
        visit?.changes?.each(graph::add)
        write(editor, graph)
    }

    fun clear(editor: SharedPreferences.Editor, id: String, alias: String) {
        if (prefs.contains(key)) write(editor, read().apply { replace(id); replace(alias) })
    }

    private fun write(editor: SharedPreferences.Editor, graph: Friendships) {
        val text = buildString {
            graph.each { a, b, bond ->
                append(Uri.encode(a)).append('|').append(Uri.encode(b)).append('|')
                    .append(bond.chats).append('|').append(bond.duels).append('\n')
            }
        }
        if (text.isEmpty()) editor.remove(key) else editor.putString(key, text)
    }
}
