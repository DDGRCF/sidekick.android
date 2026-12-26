package dev.ddgrcf.sidekick.ui

import android.content.Context
import java.time.LocalDate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.behavior.Visit
import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.proto.v1.Session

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
internal class AgentIdentities(
    context: Context,
    private val bridge: String,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    // 老版没有领养时间。以首次使用新版的日期为起点，避免用会话创建时间猜测。
    private val legacyDay = if (prefs.contains(LEGACY_DAY)) prefs.getLong(LEGACY_DAY, 0L) else today().also {
        prefs.edit().putLong(LEGACY_DAY, it).apply()
    }
    val friendships = LocalFriendships(prefs, bridge)

    private fun key(sessionKey: String): String =
        "${bridge.length}:$bridge:conv:${sessionKey.length}:$sessionKey"

    fun getOrNull(sessionKey: String, tool: String = ""): AgentIdentity? {
        revision.intValue
        return readFromPrefs(prefs, bridge, sessionKey, tool, today())
    }

    fun learn(session: String, tool: String, activity: dev.ddgrcf.sidekick.motion.growth.Activity) {
        val item = getOrNull(session, tool) ?: return
        val growth = item.motionGrowth ?: Growth(key(session).hashCode())
        save(session, item.copy(growth = growth.experience(activity, task = true)))
    }

    /** 老版本没有工具字段。只认完全匹配的正式 ID，迁移一次后删除旧记录。 */
    fun adoptLegacy(session: AvatarSession) {
        val old = session.conversation
        if (old.isBlank() || old.startsWith("avatar2:") || session.key.isBlank()) return
        move(old, session.key)
    }

    fun promote(session: AvatarSession) {
        if (session.conversation.isBlank() || session.pending.isBlank()) return
        move(session.pending, session.key)
        AgentAvatarHub.promote(bridge, session.pending, session.key)
    }

    // 新建时对话编号可能尚未分配。后台只能凭同一工作站、工具、sid 和实例号认领草稿。
    fun trackStart(started: Session) {
        if (started.instance_id.isBlank()) return
        val session = AvatarSession(started.tool, started.conversation?.id.orEmpty(), started.id)
        if (session.conversation.isNotEmpty() || session.pending.isEmpty()) return
        val k = key(session.pending)
        if (prefs.contains("$k/avatar")) prefs.edit().putString("$k/instance", started.instance_id).apply()
    }

    fun reconcileStart(update: Session) {
        if (update.instance_id.isBlank() || update.conversation == null) return
        val session = AvatarSession(update.tool, update.conversation?.id.orEmpty(), update.id)
        if (session.conversation.isEmpty() || session.pending.isEmpty()) return
        if (prefs.getString("${key(session.pending)}/instance", null) == update.instance_id) promote(session)
    }

    private fun move(old: String, target: String) {
        val item = getOrNull(old) ?: return
        if (prefs.contains("${key(target)}/avatar")) {
            clear(old)
            return
        }
        write(target, item.copy(growth = item.motionGrowth), old, null)
    }

    fun neighbors(session: String): List<Pair<String, AgentIdentity>> {
        val prefix = "${bridge.length}:$bridge:conv:"
        return prefs.all.keys.asSequence()
            .filter { it.startsWith(prefix) && it.endsWith("/avatar") }
            .map { it.removePrefix(prefix).substringAfter(':').removeSuffix("/avatar") }
            .filter { it != session && !it.startsWith(AvatarSession.GROUP_PREFIX) }
            .mapNotNull { id -> getOrNull(id)?.let { id to it } }
            .sortedBy { it.second.name }.toList()
    }

    fun save(sessionKey: String, item: AgentIdentity, visit: Visit? = null) {
        if (bridge.isBlank() || sessionKey.isBlank()) return
        write(sessionKey, item, "", visit)
    }

    private fun write(target: String, item: AgentIdentity, aliasKey: String, visit: Visit?) {
        val k = key(target)
        val source = if (aliasKey.isBlank()) k else key(aliasKey)
        val born = prefs.getLong("$source/born", if (prefs.contains("$source/avatar")) legacyDay else today())
        val editor = prefs.edit()
            .putLong("$k/born", born)
            .putInt("$k/avatar", item.portrait.coerceIn(0, PixelStack.characters.lastIndex))
            .putString("$k/name", item.name.trim())
            .putString("$k/bio", item.bio.trim())
        val growth = item.growth ?: getOrNull(target, item.tool)?.motionGrowth
        if (growth != null || PixelStack.character(item.portrait).id == "sprout") {
            editor.putString("$k/growth", (growth ?: Growth(k.hashCode())).encode())
        }
        // 仅显式迁移时传入来源键，普通编辑不会触及其他记录。
        if (aliasKey.isNotBlank() && aliasKey != target) {
            val ak = key(aliasKey)
            editor.remove("$ak/born").remove("$ak/avatar").remove("$ak/name").remove("$ak/bio").remove("$ak/growth").remove("$ak/instance")
        }
        friendships.save(editor, target, aliasKey, visit)
        editor.apply()
        revision.intValue++
    }

    fun clear(sessionKey: String) {
        if (bridge.isBlank() || sessionKey.isBlank()) return
        val k = key(sessionKey)
        if (!prefs.contains("$k/avatar") && !sessionKey.startsWith(AvatarSession.GROUP_PREFIX)) return
        val editor = prefs.edit()
        friendships.clear(editor, sessionKey, "")
        editor.remove("$k/born").remove("$k/avatar").remove("$k/name").remove("$k/bio").remove("$k/growth").remove("$k/instance")
        editor.apply()
        revision.intValue++
    }

    companion object {
        private const val LEGACY_DAY = "evolution-start-day"
        const val PREFS_NAME = "conversation-avatars"

        // 列表和详情持有不同实例，共享失效信号。数据始终按完整会话键读取。
        private val revision = mutableIntStateOf(0)

        private fun key(bridge: String, sessionKey: String): String =
            "${bridge.length}:$bridge:conv:${sessionKey.length}:$sessionKey"

        private fun readFromPrefs(
            prefs: android.content.SharedPreferences,
            bridge: String,
            sessionKey: String,
            tool: String,
            day: Long,
        ): AgentIdentity? {
            if (bridge.isBlank() || sessionKey.isBlank()) return null
            val k = key(bridge, sessionKey)
            if (!prefs.contains("$k/avatar")) return null
            val slot = prefs.getInt("$k/avatar", -1)
            if (slot !in PixelStack.characters.indices) return null
            val normTool = tool.trim().lowercase().ifBlank { "agent" }
            val fallbackName = ToolVisuals.label(normTool)
            val record = prefs.getString("$k/growth", null)
            val born = prefs.getLong("$k/born", prefs.getLong(LEGACY_DAY, day))
            val age = (day - born).coerceIn(0L, 999999L).toInt()
            val growth = if (record == null && age == 0) null else {
                val saved = Growth.decode(record, k.hashCode())
                if (age > saved.ageDays) saved.copy(ageDays = age) else saved
            }
            return AgentIdentity(
                tool = normTool,
                portrait = slot,
                name = prefs.getString("$k/name", null)?.takeIf { it.isNotBlank() } ?: fallbackName,
                bio = prefs.getString("$k/bio", null).orEmpty(),
                growth = growth,
                fallbackSeed = if (growth == null) k.hashCode() else null,
            )
        }

        /** 供通知栏/后台服务直接读取单会话头像设置（与列表使用同一会话键）。 */
        fun lookup(
            context: Context,
            bridgeId: String,
            convId: String,
            sid: String,
            tool: String = "",
        ): AgentIdentity? {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val session = AvatarSession(tool, convId, sid)
            return readFromPrefs(prefs, bridgeId, session.key, tool, LocalDate.now().toEpochDay())
        }
    }
}
