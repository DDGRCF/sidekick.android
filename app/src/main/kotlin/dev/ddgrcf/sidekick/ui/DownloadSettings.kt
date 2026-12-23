package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal fun Context.downloadOptions() = getSharedPreferences("transfer_options", Context.MODE_PRIVATE)

internal fun oldMediaCache(context: Context, protected: Set<String>): List<File> {
    val root = File(context.cacheDir, "sidekick_media")
    val cutoff = System.currentTimeMillis() - 24 * 3600000L
    return root.listFiles().orEmpty().flatMap {
        if (it.isDirectory) it.listFiles().orEmpty().toList() else listOf(it)
    }.filter { it.path !in protected && it.isFile && it.lastModified() < cutoff && !it.name.endsWith(".part") && !it.name.endsWith(".offsets") }
}

@Composable
internal fun DownloadSettings(protectedPaths: () -> Set<String>, onNotify: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.downloadOptions() }
    var original by remember { mutableStateOf(prefs.getBoolean("original", false)) }
    var notify by remember { mutableStateOf(prefs.getBoolean("notify", true)) }
    var cleaning by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val size by produceState<Long?>(null, revision) {
        value = withContext(Dispatchers.IO) { oldMediaCache(context, protectedPaths()).sumOf { it.length() } }
    }
    SettingsSectionTitle(title = tr(R.string.docklet_data_and_storage))
    SettingsGroupCard {
        SettingsSwitchRow(
            title = tr(R.string.docklet_automatically_load_original_images),
            subtitle = tr(R.string.docklet_when_off_show_thumbnails_first_tap),
            checked = original,
            icon = Icons.Rounded.Image,
        ) {
            original = it
            prefs.edit().putBoolean("original", it).apply()
        }
        SettingsRowDivider(insetWithIcon = true)
        SettingsSwitchRow(
            title = tr(R.string.docklet_download_progress_notifications),
            subtitle = tr(R.string.docklet_show_active_download_progress_in_system),
            checked = notify,
            icon = Icons.Rounded.CloudDownload,
        ) {
            notify = it
            prefs.edit().putBoolean("notify", it).apply()
        }
        SettingsRowDivider(insetWithIcon = true)
        SettingsNavigationRow(icon = Icons.Rounded.CleaningServices, title = tr(R.string.docklet_clear_attachment_cache),
            subtitle = when {
                cleaning -> tr(R.string.docklet_clearing)
                size == null -> tr(R.string.docklet_calculating)
                size == 0L -> tr(R.string.docklet_no_cache_to_clear)
                else -> tr(R.string.docklet_can_be_cleared_last_24_hours, formatByteSize(size ?: 0L))
            },
            onClick = {
                if (!cleaning && (size ?: 0L) > 0) confirm = true
                else if (size == 0L) onNotify(tr(R.string.docklet_no_cache_to_clear))
            })
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.docklet_clear_attachment_cache_2)) },
        text = { Text(tr(R.string.docklet_only_app_cache_older_than_24)) },
        confirmButton = { SettingsButton(SettingsAction.Destructive, {
            confirm = false
            cleaning = true
            scope.launch {
                val removed = withContext(Dispatchers.IO) { oldMediaCache(context, protectedPaths()).count { it.delete() } }
                RenderCaches.clearImages()
                cleaning = false
                revision++
                onNotify(quantity(R.plurals.docklet_cleared_cached_files, removed))
            }
        }) { Text(tr(R.string.docklet_clear_2)) } },
        dismissButton = { SettingsButton(SettingsAction.Quiet, { confirm = false }) { Text(tr(R.string.docklet_cancel)) } })
}
