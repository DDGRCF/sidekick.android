package dev.ddgrcf.sidekick.ui

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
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
    require(total > 0 && actual == expected) { "引擎与当前安装包不匹配，请选择配套的引擎文件" }
}

private suspend fun installEngine(context: Context, uri: Uri?, progress: (Long) -> Unit) = withContext(Dispatchers.IO) {
    val expected = context.assets.open("engine.sha256").bufferedReader().use { it.readText().trim() }
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_INHERIT_EXISTING)
    params.setAppPackageName(context.packageName)
    val id = installer.createSession(params)
    var committed = false
    try {
        installer.openSession(id).use { session ->
            session.openWrite("config.litert.apk", 0, -1).use { output ->
                if (uri != null) {
                    require(uri.scheme == "content")
                    checkNotNull(context.contentResolver.openInputStream(uri)).use {
                        copyEngine(it, output, expected, progress)
                    }
                } else {
                    val url = URL("https://github.com/DDGRCF/sidekick.android/releases/download/v${BuildConfig.VERSION_NAME}/sidekick-engine.apk")
                    val connection = url.openConnection() as HttpsURLConnection
                    try {
                        connection.connectTimeout = 15000
                        connection.readTimeout = 30000
                        check(connection.responseCode == 200) { "当前版本的引擎暂不可下载，可导入配套文件" }
                        connection.inputStream.use { copyEngine(it, output, expected, progress) }
                    } finally {
                        connection.disconnect()
                    }
                }
                session.fsync(output)
            }
            currentCoroutineContext().ensureActive()
            // PackageInstaller checks the base package name, version and signing certificate.
            val callback = PendingIntent.getBroadcast(context, id,
                Intent(context, EngineInstallReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(callback.intentSender)
            committed = true
        }
    } finally {
        if (!committed) runCatching { installer.abandonSession(id) }
    }
}

class EngineInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (confirmation != null && runCatching {
                context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess) return
        }
        val message = when (code) {
            PackageInstaller.STATUS_SUCCESS -> "推理引擎安装完成，请重新打开应用"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "已取消引擎安装"
            else -> "引擎安装失败，请检查安装权限和存储空间"
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}

@Composable
internal fun EngineInstaller() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hint by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var bytes by remember { mutableLongStateOf(0L) }
    fun start(uri: Uri?) {
        if (job != null) return
        if (!context.packageManager.canRequestPackageInstalls()) {
            hint = "请允许安装应用，再返回此处重试"
            runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))) }
            return
        }
        bytes = 0
        hint = ""
        job = scope.launch {
            try {
                installEngine(context.applicationContext, uri) { bytes = it }
                hint = "请在系统提示中确认安装，完成后重新打开应用"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                hint = if (e is IllegalArgumentException || e is IllegalStateException) e.message.orEmpty()
                    else "无法读取引擎，请检查网络、文件和可用空间"
            } finally {
                job = null
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) start(uri)
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("本地推理引擎", style = MaterialTheme.typography.titleMedium)
        Text("仅端侧摘要、智能标题和简报需要。引擎约 19 MB，模型另行下载。安装时应用可能重启。",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (job == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { start(null) }) { Text("下载并安装") }
                TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("导入引擎") }
            }
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = { job?.cancel() }) { Text("取消 · 已读取 ${humanSize(bytes)}") }
        }
        if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodySmall)
    }
}
