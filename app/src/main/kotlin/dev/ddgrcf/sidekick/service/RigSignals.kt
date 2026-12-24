package dev.ddgrcf.sidekick.service

import android.content.Context
import dev.ddgrcf.sidekick.proto.v1.RigAlert
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow

/** 手机只记录随机事件编号。补发仅触发刷新，审批必须从最新快照读取。 */
internal object RigSignals {
    val refresh = MutableSharedFlow<String>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val token = Regex("[a-f0-9]{32}")
    fun valid(alert: RigAlert): Boolean = token.matches(alert.key) && token.matches(alert.event_id) &&
        alert.kind in setOf("turn_completed", "approval", "error", "resolved")

    @Synchronized
    fun consume(context: Context, bridge: String, id: String): Boolean {
        val store = context.getSharedPreferences("rig_alerts", Context.MODE_PRIVATE)
        val recent = store.getString(bridge, "").orEmpty().split(',').filter { it.isNotEmpty() }
        if (id in recent) return false
        store.edit().putString(bridge, (recent.takeLast(127) + id).joinToString(",")).apply()
        return true
    }
}
