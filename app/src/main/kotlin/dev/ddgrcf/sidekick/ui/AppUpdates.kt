package dev.ddgrcf.sidekick.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import dev.ddgrcf.sidekick.BuildConfig
import kotlinx.coroutines.*

// Process-scoped so a permission round trip, rotation or navigation cannot lose a download.
internal object AppUpdates {
    val enabled = BuildConfig.OFFICIAL && !BuildConfig.DEBUG
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var nextCheck = 0L
    private var download: Job? = null
    var available by mutableStateOf<AppRelease?>(null)
        private set
    var visible by mutableStateOf(false)
    var message by mutableStateOf("")
    var checking by mutableStateOf(false)
        private set
    var downloading by mutableStateOf(false)
        private set
    var bytes by mutableLongStateOf(0L)
        private set
    var session by mutableStateOf<Int?>(null)
        private set
    var confirmation by mutableStateOf<Intent?>(null)
        private set

    fun check(context: Context, manual: Boolean = false) {
        if (!enabled || checking || downloading || session != null) return
        val now = SystemClock.elapsedRealtime()
        if (!manual && now < nextCheck) return
        val app = context.applicationContext
        checking = true
        message = ""
        scope.launch {
            try {
                available = checkGitHub(app)
                nextCheck = now + 6 * 3600_000L
                if (available == null) message = "当前已是最新版本"
            } catch (e: Exception) {
                nextCheck = now + 5 * 60_000L
                message = if (e is IllegalStateException) e.message.orEmpty() else "无法检查更新，请检查网络后重试"
            } finally {
                checking = false
            }
        }
    }

    fun start(context: Context) {
        val release = available ?: return
        if (!enabled || downloading || checking || session != null) return
        if (!release.matches(context)) {
            check(context, manual = true)
            return
        }
        message = ""
        bytes = 0
        downloading = true
        val app = context.applicationContext
        download = scope.launch {
            try {
                installRelease(app, release) { bytes = it }
            } catch (e: CancellationException) {
                if (session == null) message = "下载已取消"
                throw e
            } catch (e: Exception) {
                finish(if (e is IllegalStateException) e.message.orEmpty() else "更新失败，请检查网络、存储空间和安装权限")
            } finally {
                downloading = false
            }
        }
    }

    fun awaitInstallation(id: Int) {
        session = id
        message = "已校验，等待系统确认…"
        scope.launch {
            delay(30_000)
            if (session == id && confirmation == null) message = "系统尚未响应，请取消后重试"
        }
    }

    fun result(id: Int, code: Int, intent: Intent?) {
        if (session != id) return
        when (code) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (intent == null) return finish("缺少系统确认窗口，请重试")
                confirmation = intent
                message = "请在系统弹窗中确认更新"
            }
            PackageInstaller.STATUS_SUCCESS -> {
                available = null
                finish("更新完成，请重新打开应用")
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> finish("已取消安装")
            else -> finish("系统安装失败（错误 $code），请重试")
        }
    }

    private fun finish(text: String) {
        session = null
        confirmation = null
        message = text
    }

    fun cancel(context: Context) {
        val id = session
        if (id == null) download?.cancel()
        else {
            runCatching { context.packageManager.packageInstaller.abandonSession(id) }
            finish("已取消安装")
        }
    }
}

class AppUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AppUpdates.result(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1),
            intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java))
    }
}

@Composable
internal fun AppUpdateHomeBanner(release: AppRelease, onOpen: () -> Unit) {
    Surface(onClick = onOpen, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.SystemUpdate, null)
            Text("发现新版本 ${release.tag}", Modifier.weight(1f))
            Text("更新", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun AppUpdateSettings() {
    val context = LocalContext.current
    SettingsSectionTitle(title = "应用更新")
    SettingsGroupCard {
        SettingsNavigationRow(
            icon = Icons.Rounded.SystemUpdate, title = "检查更新",
            subtitle = "当前 ${BuildConfig.VERSION_NAME} · GitHub Releases",
            trailingBadge = AppUpdates.available?.tag,
            onClick = { AppUpdates.visible = true; AppUpdates.check(context, manual = true) },
        )
    }
}

@Composable
internal fun AppUpdateDialog() {
    val updates = AppUpdates
    if (!updates.visible) return
    val activity = LocalActivity.current ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (activity.packageManager.canRequestPackageInstalls()) updates.start(activity)
        else updates.message = "需要允许 Sidekick 安装应用后才能更新"
    }
    fun install() {
        if (activity.packageManager.canRequestPackageInstalls()) updates.start(activity)
        else runCatching {
            permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
        }.onFailure { updates.message = "请在系统设置中允许 Sidekick 安装未知应用" }
    }
    val pending = updates.confirmation
    fun confirm() {
        if (pending != null && updates.confirmation === pending) {
            runCatching { activity.startActivity(pending) }.onFailure { updates.message = "无法打开安装确认，请重试" }
        }
    }
    LaunchedEffect(pending) {
        if (pending != null) lifecycle.withResumed { confirm() }
    }
    val release = updates.available
    val busy = updates.downloading || updates.session != null
    AlertDialog(
        onDismissRequest = { if (!busy) updates.visible = false },
        title = { Text(if (release == null) "应用更新" else "更新到 ${release.tag}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("当前版本 ${BuildConfig.VERSION_NAME} · GitHub")
                if (release != null) {
                    Text(if (release.splits.isEmpty()) "仅更新主程序 · ${humanSize(release.bytes)}"
                        else "同步更新主程序和${release.splits.keys.joinToString("、") { it.title }} · ${humanSize(release.bytes)}")
                    if (updates.downloading) {
                        LinearProgressIndicator(progress = { updates.bytes.toFloat() / release.bytes }, modifier = Modifier.fillMaxWidth())
                        Text("已下载 ${humanSize(updates.bytes)} / ${humanSize(release.bytes)}")
                    }
                }
                if (updates.checking) Text("正在检查更新…")
                else if (updates.message.isNotBlank()) Text(updates.message)
            }
        },
        confirmButton = {
            when {
                pending != null -> SettingsButton(SettingsAction.Primary, onClick = ::confirm) { Text("打开安装确认") }
                !busy && !updates.checking && release != null -> SettingsButton(SettingsAction.Primary, onClick = ::install) { Text("下载并更新") }
                !busy && !updates.checking -> SettingsButton(SettingsAction.Secondary, onClick = { updates.check(activity, true) }) { Text("重新检查") }
            }
        },
        dismissButton = {
            SettingsButton(SettingsAction.Quiet, onClick = { if (busy) updates.cancel(activity) else updates.visible = false }) {
                Text(if (busy) "取消" else "关闭")
            }
        },
    )
}
