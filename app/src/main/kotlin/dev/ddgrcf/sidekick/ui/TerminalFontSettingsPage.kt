package dev.ddgrcf.sidekick.ui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Terminal font picker. The screen is deliberately preview-first: the sample block renders
 * with the exact face the terminal will use, so column alignment (CJK is double width, icons
 * must exist) is verifiable before leaving the page.
 */
@Composable
internal fun TerminalFontSettingsPage(
    selectedFontId: String,
    fontSize: Float,
    onSelectFont: (String) -> Unit,
    onFontSizeChange: (Float) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = remember { mutableStateListOf<TerminalFonts.Installed>() }
    var url by remember { mutableStateOf("") }
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    val isActiveState = remember { mutableStateOf(true) }

    suspend fun refresh() {
        val items = withContext(Dispatchers.IO) { TerminalFonts.list(context) }
        installed.clear()
        installed.addAll(items)
    }
    LaunchedEffect(Unit) { refresh() }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun installFromUri(uri: android.net.Uri) {
        scope.launch {
            busyLabel = "正在安装…"
            val result = TerminalFonts.installFromUri(context, uri, "")
            busyLabel = null
            result.onSuccess {
                refresh()
                onSelectFont(it.id)
                toast("已安装并启用：${it.displayName}")
            }.onFailure { toast(it.message ?: "安装失败") }
        }
    }

    fun startDownload(target: String) {
        if (target.isBlank()) {
            toast("先填入字体 URL")
            return
        }
        downloadJob?.cancel()
        downloadJob = scope.launch {
            busyLabel = "正在下载…"
            progress = null
            isActiveState.value = true
            val result = TerminalFonts.download(
                context = context,
                urlText = target,
                onProgress = { done, total -> progress = done to total },
                isCancelled = { downloadJob?.isActive != true },
            )
            busyLabel = null
            progress = null
            result.onSuccess {
                refresh()
                onSelectFont(it.id)
                url = ""
                toast("已安装并启用：${it.displayName}")
            }.onFailure { toast(it.message ?: "下载失败") }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) installFromUri(uri)
    }
    val typeface = remember(selectedFontId, installed.size) {
        TerminalFonts.typeface(context, selectedFontId)
    }
    val totalBytes = remember(installed.size) { installed.sumOf { it.sizeBytes } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp, bottom = 36.dp),
    ) {
        item {
            SettingsSectionTitle(title = "预览", isFirst = true)
            SettingsGroupCard {
                TerminalFontPreview(typeface = typeface, fontSize = fontSize, label = "预览")
            }
        }

        item {
            SettingsSectionTitle(title = "字号")
            SettingsGroupCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${"%.1f".format(Locale.US, fontSize)}", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(12.dp))
                    Slider(
                        value = fontSize,
                        onValueChange = onFontSizeChange,
                        valueRange = 7.5f..22f,
                        steps = 28,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item {
            SettingsSectionTitle(title = "字体")
            SettingsGroupCard {
                FontRow(
                    title = "系统等宽（默认）",
                    subtitle = "无需下载，任何设备都能用",
                    selected = selectedFontId.isBlank(),
                    onSelect = { onSelectFont("") },
                )
                installed.forEach { font ->
                    SettingsRowDivider(insetWithIcon = true)
                    FontRow(
                        title = font.displayName,
                        subtitle = formatFontBytes(font.sizeBytes),
                        selected = selectedFontId == font.id,
                        onSelect = { onSelectFont(font.id) },
                        trailing = {
                            IconButton(onClick = {
                                if (selectedFontId == font.id) onSelectFont("")
                                TerminalFonts.discard(context, font.id)
                                scope.launch { refresh() }
                                toast("已删除：${font.displayName}")
                            }) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = "删除 ${font.displayName}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                }
                if (installed.isNotEmpty()) {
                    SettingsRowDivider()
                    Text(
                        text = "已安装占用 ${formatFontBytes(totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }

        item {
            SettingsSectionTitle(title = "添加字体")
            SettingsGroupCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "从手机文件选择 .ttf/.otf，或粘贴直链下载。含中文的字体（Sarasa Term SC Nerd 等）官方只发压缩包，先解压再用「从文件选择」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { picker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*")) },
                            enabled = busyLabel == null,
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("从文件选择")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("字体直链（https）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            val clipboard = LocalClipboardManager.current
                            IconButton(onClick = {
                                clipboard.getText()?.text?.let { url = it.trim() }
                            }) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = "粘贴")
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { startDownload(url) },
                            enabled = busyLabel == null && url.isNotBlank(),
                        ) { Text("下载并启用") }
                        if (busyLabel != null) {
                            Text(busyLabel!!, style = MaterialTheme.typography.labelSmall)
                            IconButton(onClick = { downloadJob?.cancel() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "取消下载", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    progress?.let { (done, total) ->
                        Spacer(Modifier.height(6.dp))
                        val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
                        if (fraction != null) {
                            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(3.dp))
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
                        }
                        Text(
                            text = "${formatFontBytes(done)}" + if (total > 0) " / ${formatFontBytes(total)}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            SettingsSectionTitle(title = "推荐来源")
            SettingsGroupCard {
                terminalFontSources.forEachIndexed { idx, src ->
                    if (idx > 0) SettingsRowDivider()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = busyLabel == null) {
                                url = src.url
                                startDownload(src.url)
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(src.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            src.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "字体保存在应用私有目录，不会出现在相册或下载区；下载会先校验文件是否为字体，失败自动回退系统等宽。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )
        }
    }
}

@Composable
private fun FontRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing?.invoke()
        if (selected) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = "已启用",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Sample block rendered with the candidate face. Three lines cover the failure modes that
 * make a monospace face unusable in a terminal: Nerd Font glyphs, CJK double width, and
 * plain Latin digits.
 */
@Composable
private fun TerminalFontPreview(typeface: Typeface, fontSize: Float, label: String) {
    val bg = SidekickThemeExtras.colors.let { if (it.isDark) Color(0xFF0D1117) else Color(0xFF1B1F24) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        androidx.compose.foundation.text.BasicText(
            text = "❯ 0123456789 abcdefghij LMNOP && ||",
            style = androidx.compose.ui.text.TextStyle(
                color = Color(0xFFE6EDF3),
                fontSize = fontSize.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily(typeface),
            ),
        )
        androidx.compose.foundation.text.BasicText(
            text = "│ ████ ▓▓▓▓ ▪▪▪ ⠋ ● ▲ 中文字宽对齐",
            style = androidx.compose.ui.text.TextStyle(
                color = Color(0xFF7EE787),
                fontSize = fontSize.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily(typeface),
            ),
        )
        androidx.compose.foundation.text.BasicText(
            text = "│ ● 用户  ⠸ 正在回复  ~/Scripts",
            style = androidx.compose.ui.text.TextStyle(
                color = Color(0xFFA5D6FF),
                fontSize = fontSize.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily(typeface),
            ),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF8B949E),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun formatFontBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(Locale.US, bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.0f KB".format(Locale.US, bytes / 1024.0)
    else -> "$bytes B"
}
