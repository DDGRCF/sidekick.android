package dev.ddgrcf.sidekick

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import dev.ddgrcf.sidekick.core.store.SecretStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
        installCrashRecorder()
        // Warm up Tink/KeyStore and DataStore off the main thread so the first UI frame
        // does not stall waiting on SecretStore initialization.
        appScope.launch {
            runCatching { secretStoreProvider.get().current() }
        }
        val nm = getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.deleteNotificationChannel("agent_turn")
            nm.deleteNotificationChannel("agent_approval")
        }
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_RELAY,
                "实时工作状态",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "保持安全加密通道并显示 Agent 实时执行进度"
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_TURN,
                "回合完成",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Agent 完成本轮回复时展示摘要并支持快速回复"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 60L)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_TURN_SILENT,
                "回合完成（静默）",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "静默展示 Agent 回合完成摘要，不响铃不震动"
                setSound(null, null)
                enableVibration(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_APPROVAL,
                "审批与提问",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Agent 请求执行审批或等待你选择时强提醒"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 120L, 80L, 120L)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_ERROR,
                "异常中断",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Agent 异常中断或报错时立即警示"
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 140L, 70L, 140L, 70L, 180L)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
    }

    private fun installCrashRecorder() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val body = buildString {
                    appendLine("Time: $ts")
                    appendLine("Thread: ${thread.name}")
                    appendLine(Log.getStackTraceString(throwable))
                }
                File(filesDir, CRASH_LOG_FILE).writeText(body.take(16_000))
            }
            prev?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        private const val CRASH_LOG_FILE = "last_crash.txt"
        const val CHANNEL_RELAY = "sidekick_relay"
        const val CHANNEL_AGENT_TURN = "agent_turn_v2"
        const val CHANNEL_AGENT_TURN_SILENT = "agent_turn_silent_v2"
        const val CHANNEL_AGENT_APPROVAL = "agent_approval_v2"
        const val CHANNEL_AGENT_ERROR = "agent_error_v2"

        fun readLastCrashLog(context: Context): String = runCatching {
            val f = File(context.applicationContext.filesDir, CRASH_LOG_FILE)
            if (f.isFile) f.readText() else ""
        }.getOrDefault("")

        fun clearLastCrashLog(context: Context) {
            runCatching { File(context.applicationContext.filesDir, CRASH_LOG_FILE).delete() }
        }
    }
}
