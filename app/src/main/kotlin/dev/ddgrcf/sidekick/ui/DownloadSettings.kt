package dev.ddgrcf.sidekick.ui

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
    SettingsSectionTitle(title = "数据与存储")
    SettingsGroupCard {
        SettingsSwitchRow(
            title = "自动加载原图",
            subtitle = "关闭后优先显示缩略图，点按查看原图",
            checked = original,
            icon = Icons.Rounded.Image,
        ) {
            original = it
            prefs.edit().putBoolean("original", it).apply()
        }
        SettingsRowDivider(insetWithIcon = true)
        SettingsSwitchRow(
            title = "下载进度通知",
            subtitle = "在系统通知栏显示主动下载的进度",
            checked = notify,
            icon = Icons.Rounded.CloudDownload,
        ) {
            notify = it
            prefs.edit().putBoolean("notify", it).apply()
        }
        SettingsRowDivider(insetWithIcon = true)
        SettingsNavigationRow(icon = Icons.Rounded.CleaningServices, title = "清理附件缓存",
            subtitle = when {
                cleaning -> "正在清理…"
                size == null -> "正在计算…"
                size == 0L -> "暂无可清理的缓存"
                else -> "可清理 ${formatByteSize(size ?: 0L)} · 保留最近 24 小时"
            },
            onClick = {
                if (!cleaning && (size ?: 0L) > 0) confirm = true
                else if (size == 0L) onNotify("暂无可清理的缓存")
            })
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("清理附件缓存？") },
        text = { Text("只清理超过 24 小时的应用缓存。保留已保存的文件、待另存的下载和未完成的分片。") },
        confirmButton = { SettingsButton(SettingsAction.Destructive, {
            confirm = false
            cleaning = true
            scope.launch {
                val removed = withContext(Dispatchers.IO) { oldMediaCache(context, protectedPaths()).count { it.delete() } }
                RenderCaches.clearImages()
                cleaning = false
                revision++
                onNotify("已清理 $removed 个缓存文件")
            }
        }) { Text("清理") } },
        dismissButton = { SettingsButton(SettingsAction.Quiet, { confirm = false }) { Text("取消") } })
}
