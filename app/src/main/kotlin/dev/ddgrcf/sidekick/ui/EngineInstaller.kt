package dev.ddgrcf.sidekick.ui

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import dev.ddgrcf.sidekick.BuildConfig
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*

internal enum class NativeEngine(val split: String, val file: String, val digest: String, val title: String) {
    AI("config.litert", "sidekick-engine.apk", "engine.sha256", "本地推理引擎"),
    VIDEO("config.webrtc", "sidekick-video.apk", "video.sha256", "屏幕预览引擎");

    fun installed(context: Context) = context.applicationInfo.splitNames?.contains(split) == true
}

private const val SIZE_LIMIT = 32L * 1024 * 1024

internal suspend fun copyEngine(input: InputStream, output: OutputStream, expected: String, progress: (Long) -> Unit) {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    var total = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val n = input.read(buffer)
        if (n < 0) break
        total += n
        require(total <= SIZE_LIMIT) { "文件超过引擎大小限制" }
        output.write(buffer, 0, n)
        digest.update(buffer, 0, n)
        progress(total)
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    require(total > 0 && actual == expected) { "引擎与当前安装包不匹配，请检查引擎版本后重试" }
}

private suspend fun installEngine(context: Context, engine: NativeEngine, uri: Uri?, progress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
    require(uri == null || engine == NativeEngine.VIDEO) { "本地推理引擎只支持在线安装" }
    val log = EngineLog(context)
    log.record("读取内置校验值")
    val expected = context.assets.open(engine.digest).bufferedReader().use { it.readText().trim() }
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_INHERIT_EXISTING)
    params.setAppPackageName(context.packageName)
    log.record("创建安装会话")
    val id = installer.createSession(params)
    log.record("打开安装会话 #$id")
    var committed = false
    try {
        installer.openSession(id).use { session ->
            session.openWrite("${engine.split}.apk", 0, -1).use { output ->
                if (uri != null) {
                    if (uri.scheme != "content") log.record("不支持的文件地址类型")
                    require(uri.scheme == "content") { "请选择系统文件管理器中的引擎文件" }
                    log.record("正在打开所选文件")
                    val descriptor = checkNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r"))
                    descriptor.use { file ->
                        val size = file.length
                        file.createInputStream().use { input ->
                            copyEngine(input, output, expected) { progress(it, size) }
                        }
                    }
                } else {
                    val url = URL("https://github.com/DDGRCF/sidekick.android/releases/download/v${BuildConfig.VERSION_NAME}/${engine.file}")
                    val connection = url.openConnection() as HttpsURLConnection
                    try {
                        connection.connectTimeout = 15000
                        connection.readTimeout = 30000
                        val code = connection.responseCode
                        log.record("下载响应 HTTP $code")
                        check(code == 200) { "当前版本的引擎暂不可下载，请稍后重试" }
                        val size = connection.contentLengthLong
                        connection.inputStream.use { input ->
                            copyEngine(input, output, expected) { progress(it, size) }
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
                log.record("SHA-256 校验通过，写入引擎")
                session.fsync(output)
            }
            currentCoroutineContext().ensureActive()
            // PackageInstaller checks the base package name, version and signing certificate.
            val callback = PendingIntent.getBroadcast(context, id,
                Intent(context, EngineInstallReceiver::class.java).setAction(engine.split), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            // The system may call back before commit returns.
            engineStatus = InstallStatus(id, "文件校验通过，正在等待系统响应…", engine = engine)
            log.record("提交安装会话 #$id")
            session.commit(callback.intentSender)
            committed = true
        }
    } finally {
        if (!committed) runCatching { installer.abandonSession(id) }
    }
}

internal data class InstallStatus(
    val session: Int,
    val message: String,
    val confirmation: Intent? = null,
    val waiting: Boolean = true,
    val engine: NativeEngine = NativeEngine.AI,
)

// Keep the system intent in memory across activity recreation. Only the foreground
// installer UI should open it, never the background receiver.
internal var engineStatus by mutableStateOf<InstallStatus?>(null)
    private set

class EngineInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val log = EngineLog(context)
        val engine = NativeEngine.entries.firstOrNull { it.split == intent.action } ?: NativeEngine.AI
        val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        log.record("系统安装回调 #$id，状态 $code")
        if (id < 0 || engineStatus?.session?.let { it != id } == true) return
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (confirmation != null) {
                engineStatus = InstallStatus(id, "请在系统弹窗中确认安装。若未弹出，可手动打开。", confirmation, engine = engine)
                return
            }
        }
        val message = when (code) {
            PackageInstaller.STATUS_SUCCESS -> "${engine.title}安装完成，请重新打开应用"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "已取消引擎安装"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "系统阻止了安装，请检查 Docklet 的安装未知应用权限"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "存储空间不足，请清理后重试"
            PackageInstaller.STATUS_FAILURE_INVALID, PackageInstaller.STATUS_FAILURE_CONFLICT ->
                "系统拒绝了引擎分包，请检查主程序和引擎版本（错误 $code）"
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "此设备不兼容该引擎"
            PackageInstaller.STATUS_PENDING_USER_ACTION -> "系统未返回安装确认窗口，请重试"
            else -> "引擎安装失败（错误 $code），请重试"
        }
        log.record(message)
        engineStatus = InstallStatus(id, message, waiting = false, engine = engine)
    }
}

@Composable
internal fun EngineInstaller(engine: NativeEngine = NativeEngine.AI) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var hint by rememberSaveable { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var bytes by remember { mutableLongStateOf(0L) }
    var total by remember { mutableLongStateOf(0L) }
    var pendingImport by rememberSaveable { mutableStateOf(false) }
    val status = engineStatus?.takeIf { it.engine == engine }
    val log = remember(context) { EngineLog(context) }
    var picking by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (picking) log.record("页面已恢复，尚未收到选文件回调")
        onPauseOrDispose { if (picking) log.record("选文件期间页面暂停") }
    }
    DisposableEffect(Unit) {
        onDispose { if (picking) log.record("等待文件时导入页面已销毁") }
    }
    fun start(uri: Uri?) {
        if (job != null) {
            log.record("已有任务，忽略重复请求")
            return
        }
        bytes = 0
        total = 0
        hint = if (uri == null) "正在下载引擎…" else "正在读取并校验引擎…"
        job = scope.launch {
            try {
                var next = 1L
                installEngine(context.applicationContext, engine, uri) { it, size ->
                    total = size
                    bytes = it
                    if (it >= next) {
                        log.record("已读取 $it 字节")
                        next = (it / 4194304 + 1) * 4194304
                    }
                }
                hint = ""
            } catch (cancelled: CancellationException) {
                log.record("读取取消，已读 $bytes 字节")
                hint = "已取消操作"
                throw cancelled
            } catch (e: Exception) {
                log.failure("安装失败，已读 $bytes 字节", e)
                engineStatus = null
                hint = when (e) {
                    is SecurityException -> "权限不足，请检查文件读取和安装未知应用权限"
                    is IllegalArgumentException, is IllegalStateException -> e.message ?: "无法安装引擎，请重试"
                    else -> "无法读取引擎，请检查网络、文件和可用空间"
                }
            } finally {
                job = null
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        picking = false
        log.record(if (uri == null) "选文件回调为空或已取消" else "选文件回调已收到")
        if (uri != null) start(uri) else hint = "未选择引擎文件"
    }
    fun proceed(import: Boolean) {
        if (!import || engine != NativeEngine.VIDEO) return start(null)
        hint = "请选择与当前版本配套的引擎文件"
        picking = true
        log.record("请求系统文件选择器")
        runCatching { picker.launch(arrayOf("*/*")) }
            .onFailure {
                picking = false
                log.failure("打开文件选择器失败", it)
                hint = "无法打开系统文件选择器，请检查系统文件管理器是否启用"
            }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val allowed = context.packageManager.canRequestPackageInstalls()
        log.record(if (allowed) "授权返回，允许安装" else "授权返回，未允许安装")
        if (allowed) proceed(pendingImport)
        else hint = "未获得安装权限，请允许 Docklet 安装未知应用后重试"
    }
    fun request(import: Boolean) {
        if (engineStatus?.waiting == true) {
            hint = "请先完成正在进行的引擎安装"
            return
        }
        engineStatus = null
        log.record(if (import) "开始手动导入" else "开始在线下载")
        if (context.packageManager.canRequestPackageInstalls()) return proceed(import)
        log.record("请求安装权限")
        pendingImport = import
        hint = "请允许 Docklet 安装未知应用，返回后将自动继续"
        runCatching {
            permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
        }.onFailure { log.failure("启动权限设置失败", it)
            hint = "无法打开权限设置，请在系统设置中允许 Docklet 安装未知应用" }
    }

    var opened by rememberSaveable { mutableIntStateOf(-1) }
    fun confirm(current: InstallStatus) {
        val intent = current.confirmation ?: return
        if (engineStatus !== current) return
        opened = current.session
        log.record("打开系统安装确认")
        runCatching { checkNotNull(activity).startActivity(intent) }.onFailure {
            log.failure("打开确认失败", it)
            engineStatus = current.copy(message = "无法打开系统安装窗口，请重试", waiting = false)
        }
    }
    LaunchedEffect(status) {
        if (status == null || !status.waiting) return@LaunchedEffect
        if (status.confirmation != null) {
            lifecycle.withResumed { if (opened != status.session) confirm(status) }
        } else {
            delay(30_000)
            if (engineStatus === status) {
                log.record("等待系统回调超时")
                engineStatus = status.copy(message = "系统尚未响应，请检查安装权限后重试", waiting = false)
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(engine.title, style = MaterialTheme.typography.titleMedium)
        Text(if (engine == NativeEngine.VIDEO) "首次使用需下载约 12 MB。仅接收画面，不采集声音或鼠标。安装后重新打开预览。"
            else "仅端侧摘要和智能标题需要。引擎约 19 MB，模型可下载或从本地导入。",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val message = status?.message ?: hint
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
        when {
            status?.confirmation != null -> Row(horizontalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing)) {
                SettingsButton(SettingsAction.Primary, onClick = { confirm(status) }) { Text("打开安装确认") }
                SettingsButton(SettingsAction.Quiet, onClick = {
                    log.record("手动取消安装")
                    runCatching { context.packageManager.packageInstaller.abandonSession(status.session) }
                    engineStatus = null
                    hint = "已取消操作"
                }) { Text("取消") }
            }
            status?.waiting == true -> LinearProgressIndicator(Modifier.fillMaxWidth())
            job != null -> {
                TransferProgressDetail(bytes, total)
                SettingsButton(SettingsAction.Quiet, onClick = { job?.cancel() }) { Text("取消") }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsButton(SettingsAction.Primary, onClick = { request(false) }) { Text("下载并安装") }
                if (engine == NativeEngine.VIDEO) {
                    SettingsButton(SettingsAction.Secondary, onClick = { request(true) }) { Text("导入引擎") }
                }
            }
        }
    }
}
