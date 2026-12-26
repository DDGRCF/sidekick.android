package dev.ddgrcf.sidekick.ui

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.behavior.Visit
import dev.ddgrcf.sidekick.motion.growth.Growth

/** 单个会话的本机像素头像设置。未设置时该会话保持原来的工具图标与名称。 */
internal data class AgentIdentity(
    val tool: String,
    val portrait: Int,
    val name: String,
    val bio: String = "",
    val growth: Growth? = null,
    private val fallbackSeed: Int? = null,
) {
    // 旧记录没有养成数据，也能按会话区分同款头像。读取时不写入存储。
    val motionGrowth = growth ?: fallbackSeed?.let { Growth(it) }
}

internal fun defaultAgentIdentity(tool: String): AgentIdentity =
    AgentIdentity(tool, PixelStack.defaultSlot(tool), ToolVisuals.label(tool))

@Stable
internal class AgentIdentities(context: Context, private val bridge: String) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val friendships = LocalFriendships(prefs, bridge)
    private var revision by mutableIntStateOf(0)

    private fun key(sessionKey: String): String =
        "${bridge.length}:$bridge:conv:${sessionKey.length}:$sessionKey"

    /**
     * 仅在用户显式为该会话设置过头像时返回对象；否则返回 null，界面保持原来的 ToolIcon。
     * 同时读取 `globalRevision`，保证会话详情页修改/清除后，会话管理列表实例立即同步刷新。
     * 优先匹配 `sessionKey`（convId），未命中时可选回退匹配 `fallbackKey`（sid）。
     */
    fun getOrNull(sessionKey: String, tool: String = "", fallbackKey: String = ""): AgentIdentity? {
        revision
        globalRevision
        if (sessionKey.isNotBlank()) {
            readFromPrefs(prefs, bridge, sessionKey, tool)?.let { return it }
        }
        if (fallbackKey.isNotBlank() && fallbackKey != sessionKey) {
            readFromPrefs(prefs, bridge, fallbackKey, tool)?.let { return it }
        }
        return null
    }

    fun learn(session: String, alias: String, tool: String, activity: dev.ddgrcf.sidekick.motion.growth.Activity) {
        val item = getOrNull(session, tool, alias) ?: return
        val growth = item.motionGrowth ?: Growth(key(session).hashCode())
        save(session, item.copy(growth = growth.experience(activity)), alias)
    }

    fun neighbors(session: String, alias: String): List<Pair<String, AgentIdentity>> {
        val prefix = "${bridge.length}:$bridge:conv:"
        return prefs.all.keys.asSequence()
            .filter { it.startsWith(prefix) && it.endsWith("/avatar") }
            .map { it.removePrefix(prefix).substringAfter(':').removeSuffix("/avatar") }
            .filter { it != session && it != alias }
            .mapNotNull { id -> getOrNull(id)?.let { id to it } }
            .sortedBy { it.second.name }.toList()
    }

    fun save(sessionKey: String, item: AgentIdentity, aliasKey: String = "", visit: Visit? = null) {
        val target = sessionKey.ifBlank { aliasKey }
        if (target.isBlank()) return
        val k = key(target)
        val editor = prefs.edit()
            .putInt("$k/avatar", item.portrait.coerceIn(0, PixelStack.characters.lastIndex))
            .putString("$k/name", item.name.trim())
            .putString("$k/bio", item.bio.trim())
        val growth = item.growth ?: getOrNull(target, item.tool, aliasKey)?.motionGrowth
        if (growth != null || PixelStack.character(item.portrait).id == "sprout") {
            editor.putString("$k/growth", (growth ?: Growth(k.hashCode())).encode())
        }
        // 若主键已从 sid 升级为 convId，顺手清理旧 sid 别名，防止后续清除 convId 后被旧数据复活。
        if (aliasKey.isNotBlank() && aliasKey != target) {
            val ak = key(aliasKey)
            editor.remove("$ak/avatar").remove("$ak/name").remove("$ak/bio").remove("$ak/growth")
        }
        friendships.save(editor, target, aliasKey, visit)
        editor.apply()
        revision++
        globalRevision++
    }

    /** 恢复默认：清除该会话的自定义头像（含可选别名键），回到原来的 ToolIcon 与通知图标。 */
    fun clear(sessionKey: String, aliasKey: String = "") {
        if (sessionKey.isBlank() && aliasKey.isBlank()) return
        val editor = prefs.edit()
        friendships.clear(editor, sessionKey, aliasKey)
        if (sessionKey.isNotBlank()) {
            val k = key(sessionKey)
            editor.remove("$k/avatar").remove("$k/name").remove("$k/bio").remove("$k/growth")
        }
        if (aliasKey.isNotBlank() && aliasKey != sessionKey) {
            val ak = key(aliasKey)
            editor.remove("$ak/avatar").remove("$ak/name").remove("$ak/bio").remove("$ak/growth")
        }
        editor.apply()
        revision++
        globalRevision++
    }

    companion object {
        const val PREFS_NAME = "conversation-avatars"

        /** 跨页面共享的版本号：任何页面 save/clear 都会触发所有组合中的列表与详情页实时重组。 */
        private var globalRevision by mutableIntStateOf(0)

        private fun key(bridge: String, sessionKey: String): String =
            "${bridge.length}:$bridge:conv:${sessionKey.length}:$sessionKey"

        private fun readFromPrefs(
            prefs: android.content.SharedPreferences,
            bridge: String,
            sessionKey: String,
            tool: String,
        ): AgentIdentity? {
            if (bridge.isBlank() || sessionKey.isBlank()) return null
            val k = key(bridge, sessionKey)
            if (!prefs.contains("$k/avatar")) return null
            val slot = prefs.getInt("$k/avatar", -1)
            if (slot !in PixelStack.characters.indices) return null
            val normTool = tool.trim().lowercase().ifBlank { "agent" }
            val fallbackName = ToolVisuals.label(normTool)
            val record = prefs.getString("$k/growth", null)
            return AgentIdentity(
                tool = normTool,
                portrait = slot,
                name = prefs.getString("$k/name", null)?.takeIf { it.isNotBlank() } ?: fallbackName,
                bio = prefs.getString("$k/bio", null).orEmpty(),
                growth = record?.let { Growth.decode(it, k.hashCode()) },
                fallbackSeed = if (record == null) k.hashCode() else null,
            )
        }

        /** 供通知栏/后台服务直接读取单会话头像设置（优先 convId，其次 sid）。 */
        fun lookup(
            context: Context,
            bridgeId: String,
            convId: String,
            sid: String,
            tool: String = "",
        ): AgentIdentity? {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (convId.isNotBlank()) {
                readFromPrefs(prefs, bridgeId, convId, tool)?.let { return it }
            }
            if (sid.isNotBlank() && sid != convId) {
                readFromPrefs(prefs, bridgeId, sid, tool)?.let { return it }
            }
            return null
        }
    }
}
