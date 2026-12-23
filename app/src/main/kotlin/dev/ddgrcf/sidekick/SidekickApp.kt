package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.chatReadingPositions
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
import dev.ddgrcf.sidekick.ui.RenderCaches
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

    @Volatile
    internal var releaseIdleModel: (() -> Unit)? = null

    @Volatile
    internal var releaseIdleVideo: (() -> Unit)? = null

    internal val snapshot = ExitSnapshot()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        dev.ddgrcf.sidekick.i18n.initializeStrings(resources)
        super.onCreate()
        installCrashRecorder()
        getSystemService(ActivityManager::class.java)?.let { snapshot.start(appScope, it) }
        // Warm up Tink/KeyStore and DataStore off the main thread so the first UI frame
        // does not stall waiting on SecretStore initialization.
        appScope.launch {
            chatReadingPositions()
            runCatching { secretStoreProvider.get().current() }
        }
        updateNotificationChannels()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        updateNotificationChannels()
    }

    private fun updateNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.deleteNotificationChannel("agent_turn")
            nm.deleteNotificationChannel("agent_approval")
        }
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_RELAY,
                tr(R.string.docklet_live_activity),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = tr(R.string.docklet_keep_the_encrypted_connection_open_and)
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_TURN,
                tr(R.string.docklet_turn_complete),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = tr(R.string.docklet_show_a_summary_and_quick_reply)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 60L)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_TURN_SILENT,
                tr(R.string.docklet_turn_complete_silent),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = tr(R.string.docklet_show_a_summary_without_sound_or)
                setSound(null, null)
                enableVibration(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_APPROVAL,
                tr(R.string.docklet_approvals_and_questions),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = tr(R.string.docklet_alert_you_when_an_agent_requests)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 120L, 80L, 120L)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT_ERROR,
                tr(R.string.docklet_unexpected_interruptions),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = tr(R.string.docklet_alert_you_immediately_if_an_agent)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 140L, 70L, 140L, 70L, 180L)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        snapshot.trim(level)
        // Release an idle resident on-device LLM before Android's LMK kills the whole process.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            RenderCaches.trim(backgroundOnly = level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            releaseIdleModel?.invoke()
            if (level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) releaseIdleVideo?.invoke()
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
                    sections += if (sections.isEmpty()) javaText else tr(R.string.docklet_last_java_exception_n, javaText)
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
            ApplicationExitInfo.REASON_SIGNALED,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
            -> true
            else -> false
        }

        private fun exitReasonLabel(reason: Int): String = when (reason) {
            ApplicationExitInfo.REASON_CRASH -> tr(R.string.docklet_java_crash_crash)
            ApplicationExitInfo.REASON_CRASH_NATIVE -> tr(R.string.docklet_native_crash_crash_native)
            ApplicationExitInfo.REASON_SIGNALED -> tr(R.string.docklet_signal_signaled)
            ApplicationExitInfo.REASON_ANR -> tr(R.string.docklet_app_not_responding_anr)
            ApplicationExitInfo.REASON_LOW_MEMORY -> tr(R.string.docklet_stopped_due_to_low_memory_low)
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> tr(R.string.docklet_stopped_for_excessive_resource_use_excessive)
            else -> tr(R.string.docklet_unexpected_exit, reason)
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
                appendLine(tr(R.string.docklet_unexpected_exits_recorded_by_android_native))
                recent.forEachIndexed { idx, info ->
                    if (idx > 0) appendLine("---")
                    appendLine("Time: ${fmt.format(Date(info.timestamp))}")
                    appendLine("Reason: ${exitReasonLabel(info.reason)} (status=${info.status})")
                    val pssMb = info.pss / 1024L
                    val rssMb = info.rss / 1024L
                    if (pssMb > 0L || rssMb > 0L) {
                        fun mb(value: Long) = if (value > 0) "${value}MB" else tr(R.string.docklet_unknown)
                        appendLine("Memory: PSS=${mb(pssMb)}, RSS=${mb(rssMb)}")
                    }
                    info.description?.takeIf { it.isNotBlank() }?.let {
                        appendLine("Desc: $it")
                    }
                    info.processStateSummary?.toString(Charsets.US_ASCII)?.takeIf { it.startsWith("sk1 ") }?.let {
                        val time = it.substringAfter(" t=", "").substringBefore(' ').toLongOrNull()
                        val sampled = time?.let { seconds -> fmt.format(Date(seconds * 1000L)) } ?: tr(R.string.docklet_unknown_time)
                        appendLine(tr(R.string.docklet_last_sample_peak_queue_size_since, sampled, it))
                    }
                    if (idx == 0 && info.reason == ApplicationExitInfo.REASON_ANR) {
                        val trace = runCatching {
                            info.traceInputStream?.bufferedReader()?.use { reader ->
                                val buf = CharArray(3000)
                                String(buf, 0, reader.read(buf).coerceAtLeast(0)).lines().take(24).joinToString("\n")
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
