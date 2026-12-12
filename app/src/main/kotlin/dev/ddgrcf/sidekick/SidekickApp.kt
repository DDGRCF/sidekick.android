package dev.ddgrcf.sidekick

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.data.LocalAiCoordinator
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

    @Inject
    lateinit var localAiProvider: dagger.Lazy<LocalAiCoordinator>

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        // Foreground tracker: transfer progress notifications are for the background only.
        dev.ddgrcf.sidekick.ui.AppForeground.install(this)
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

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Release an idle resident on-device LLM before Android's LMK kills the whole process.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            runCatching { localAiProvider.get().engine.unloadIfIdleAsync() }
        }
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
        private const val CLEARED_EXIT_TS_FILE = "last_crash_exit_ts.txt"
        const val CHANNEL_RELAY = "sidekick_relay"
        const val CHANNEL_AGENT_TURN = "agent_turn_v2"
        const val CHANNEL_AGENT_TURN_SILENT = "agent_turn_silent_v2"
        const val CHANNEL_AGENT_APPROVAL = "agent_approval_v2"
        const val CHANNEL_AGENT_ERROR = "agent_error_v2"

        /**
         * Returns the latest diagnostic crash report combining Android 11+ system process exit
         * reasons (native SIGSEGV/SIGABRT, LMK/OOM kills, ANRs) with the Java uncaught-exception
         * log so silent native or memory kills are never masked by an older Java crash.
         */
        fun readLastCrashLog(context: Context): String = runCatching {
            val appCtx = context.applicationContext
            val sections = ArrayList<String>(2)
            val systemReport = readSystemAbnormalExitReport(appCtx)
            if (systemReport.isNotBlank()) {
                sections += systemReport
            }
            val javaFile = File(appCtx.filesDir, CRASH_LOG_FILE)
            if (javaFile.isFile) {
                val javaText = javaFile.readText().trim()
                if (javaText.isNotBlank()) {
                    sections += if (sections.isEmpty()) javaText else "=== 上次 Java 异常日志 ===\n$javaText"
                }
            }
            sections.joinToString("\n\n")
        }.getOrDefault("")

        fun clearLastCrashLog(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                File(appCtx.filesDir, CRASH_LOG_FILE).delete()
                val latestExitTs = latestAbnormalExitTimestamp(appCtx)
                if (latestExitTs > 0L) {
                    File(appCtx.filesDir, CLEARED_EXIT_TS_FILE).writeText(latestExitTs.toString())
                }
            }
        }

        private fun isAbnormalExitReason(reason: Int): Boolean = when (reason) {
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
            -> true
            else -> false
        }

        private fun exitReasonLabel(reason: Int): String = when (reason) {
            ApplicationExitInfo.REASON_CRASH -> "Java 崩溃 (CRASH)"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "原生崩溃 (CRASH_NATIVE / SIGSEGV)"
            ApplicationExitInfo.REASON_ANR -> "应用无响应 (ANR)"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "系统低内存强杀 (LOW_MEMORY)"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "资源占用过高被杀 (EXCESSIVE_RESOURCE)"
            else -> "异常退出 ($reason)"
        }

        private fun latestAbnormalExitTimestamp(appCtx: Context): Long {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0L
            val am = appCtx.getSystemService(ActivityManager::class.java) ?: return 0L
            val list = runCatching { am.getHistoricalProcessExitReasons(appCtx.packageName, 0, 10) }.getOrNull()
                ?: return 0L
            return list.firstOrNull { isAbnormalExitReason(it.reason) }?.timestamp ?: 0L
        }

        private fun readSystemAbnormalExitReport(appCtx: Context): String {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ""
            val am = appCtx.getSystemService(ActivityManager::class.java) ?: return ""
            val list = runCatching { am.getHistoricalProcessExitReasons(appCtx.packageName, 0, 10) }.getOrNull()
                ?: return ""
            val clearedTs = runCatching {
                val f = File(appCtx.filesDir, CLEARED_EXIT_TS_FILE)
                if (f.isFile) f.readText().trim().toLongOrNull() ?: 0L else 0L
            }.getOrDefault(0L)

            val recent = list
                .filter { isAbnormalExitReason(it.reason) && it.timestamp > clearedTs }
                .take(3)
            if (recent.isEmpty()) return ""

            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            return buildString {
                appendLine("=== 系统记录的异常退出（含 Native / OOM / ANR）===")
                recent.forEachIndexed { idx, info ->
                    if (idx > 0) appendLine("---")
                    appendLine("Time: ${fmt.format(Date(info.timestamp))}")
                    appendLine("Reason: ${exitReasonLabel(info.reason)} (status=${info.status})")
                    val pssMb = info.pss / 1024L
                    val rssMb = info.rss / 1024L
                    if (pssMb > 0L || rssMb > 0L) {
                        appendLine("Memory: PSS=${pssMb}MB, RSS=${rssMb}MB")
                    }
                    info.description?.takeIf { it.isNotBlank() }?.let {
                        appendLine("Desc: $it")
                    }
                    if (idx == 0) {
                        val trace = runCatching {
                            info.traceInputStream?.bufferedReader()?.use { reader ->
                                reader.lineSequence().take(24).joinToString("\n")
                            }
                        }.getOrNull().orEmpty().trim()
                        if (trace.isNotBlank()) {
                            appendLine("Trace:")
                            appendLine(trace.take(3000))
                        }
                    }
                }
            }.trim()
        }
    }
}
