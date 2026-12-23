package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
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
    SettingsNavigationRow(
        icon = Icons.Rounded.Info,
        title = tr(R.string.docklet_engine_diagnostic_log),
        subtitle = tr(R.string.docklet_only_the_latest_80_import_and),
        onClick = { visible = true },
    )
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
    val version = "Docklet ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android API ${Build.VERSION.SDK_INT}"
    DiagnosticLogSheet(
        title = tr(R.string.docklet_engine_diagnostic_log),
        log = "$version\n\n" + entries.ifEmpty { tr(R.string.docklet_no_records) },
        hasEntries = entries.isNotEmpty(),
        onCopy = { onCopy(tr(R.string.docklet_engine_diagnostic_log), "$version\n$entries") },
        onClear = { log.clear() },
        onDismiss = { visible = false },
    )
}
