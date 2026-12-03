package dev.ddgrcf.sidekick

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import dagger.hilt.android.HiltAndroidApp
import dev.ddgrcf.sidekick.core.store.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class SidekickApp : Application() {
    @Inject
    lateinit var secretStoreProvider: dagger.Lazy<SecretStore>

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Warm up Tink/KeyStore and DataStore off the main thread so the first UI frame
        // does not stall waiting on SecretStore initialization.
        appScope.launch {
            runCatching { secretStoreProvider.get().current() }
        }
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
