// 2026-12-22 历史查找支持返回定位和已同步正文跳转。
package dev.ddgrcf.sidekick.nav

import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute {
    @Serializable
    data object LoginRoute : AppRoute

    @Serializable
    data class TotpRoute(val mfaTicket: String, val totpEnrolled: Boolean) : AppRoute

    @Serializable
    data object HomeRoute : AppRoute

    @Serializable
    data class BridgeRoute(
        val bridgeId: String, val bridgeName: String, val rigKey: String = "", val rigVisit: Long = 0L,
    ) : AppRoute

    @Serializable
    data class SessionRoute(
        val bridgeId: String,
        val sid: String,
        val tool: String,
        val title: String,
        val convId: String,
        val structuredHistory: Boolean,
        val historyOnly: Boolean = false,
        val historyResumable: Boolean = false,
        val parentId: String = "",
        val relation: String = "",
        val pendingResume: Boolean = false,
        val resumeCwd: String = "",
        val initialTerminalMode: Boolean = false,
        val historySeq: Long = 0L,
        val historyMessageId: String = "",
    ) : AppRoute

    @Serializable
    data object PairRoute : AppRoute

    @Serializable
    data object SettingsRoute : AppRoute

    @Serializable
    data object DemoRoute : AppRoute
}

/** 历史预览只使用对话编号，工作站实时实例由用户点击恢复后再查找。 */
internal fun historyPreview(entry: dev.ddgrcf.sidekick.core.store.HistoryEntity) =
    AppRoute.SessionRoute(
        bridgeId = entry.bridgeId,
        sid = entry.convId,
        tool = entry.tool,
        title = entry.title ?: entry.convId,
        convId = entry.convId,
        structuredHistory = true,
        historyOnly = true,
        historyResumable = entry.resumable && entry.relation != "subagent",
        parentId = entry.parentId,
        relation = entry.relation,
        resumeCwd = entry.cwd,
    )
