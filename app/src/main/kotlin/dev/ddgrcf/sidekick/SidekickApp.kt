package dev.ddgrcf.sidekick

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class SidekickApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_RELAY,
                "Relay Connection",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Maintains end-to-end encrypted connection to Sidekick bridge"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_TURN,
                "回合完成",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Agent 回合执行完成时提醒"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_APPROVAL,
                "等待审批",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Agent 请求审批或输入时强提醒"
            },
        )
    }

    companion object {
        const val CHANNEL_RELAY = "sidekick_relay"
        const val CHANNEL_AGENT_TURN = "agent_turn"
        const val CHANNEL_AGENT_APPROVAL = "agent_approval"
    }
}
