package dev.ddgrcf.sidekick.ui

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.BuildConfig
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal class EngineLog(context: Context) {
    val prefs = context.applicationContext.getSharedPreferences("engine_diagnostics", Context.MODE_PRIVATE)
    fun read() = prefs.getString("events", "").orEmpty()

    // Only emit controlled labels and numeric metadata. Provider exceptions can contain URIs.
    fun failure(stage: String, error: Throwable) = record("$stage · ${error.javaClass.simpleName}")

    fun record(event: String) = synchronized(lock) {
        val time = LocalDateTime.now().format(clock)
        val entries = read().lineSequence().filter { it.isNotBlank() }.take(79)
        prefs.edit().putString("events", (sequenceOf("$time  $event") + entries).joinToString("\n")).apply()
    }

    fun clear() = synchronized(lock) { prefs.edit().remove("events").apply() }

    private companion object {
        val lock = Any()
        val clock = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS")
    }
}

@Composable
internal fun EngineDiagnostics(onCopy: (String, String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    TextButton(onClick = { visible = true }) { Text("引擎诊断日志") }
    if (!visible) return
    val context = LocalContext.current
    val log = remember(context) { EngineLog(context) }
    var entries by remember(log) { mutableStateOf(log.read()) }
    DisposableEffect(log) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> entries = log.read() }
        log.prefs.registerOnSharedPreferenceChangeListener(listener)
        entries = log.read()
        onDispose { log.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val version = "Sidekick ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android API ${Build.VERSION.SDK_INT}"
    AlertDialog(
        onDismissRequest = { visible = false },
        title = { Text("引擎诊断日志") },
        text = {
            Text("$version\n仅保存在本机，最近 80 条，最新在前\n\n" + entries.ifEmpty { "暂无记录" },
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodySmall)
        },
        confirmButton = {
            TextButton(enabled = entries.isNotEmpty(), onClick = { onCopy("引擎诊断日志", "$version\n$entries") }) {
                Text("复制日志")
            }
        },
        dismissButton = {
            TextButton(enabled = entries.isNotEmpty(), onClick = { log.clear() }) { Text("清空") }
            TextButton(onClick = { visible = false }) { Text("关闭") }
        },
    )
}
