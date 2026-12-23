package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalView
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
    onNotify: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val installed = remember { mutableStateListOf<TerminalFonts.Installed>() }
    var url by remember { mutableStateOf("") }
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    suspend fun refresh() {
        val items = withContext(Dispatchers.IO) { TerminalFonts.list(context) }
        installed.clear()
        installed.addAll(items)
    }
    LaunchedEffect(Unit) { refresh() }

    fun installFromUri(uri: android.net.Uri) {
        scope.launch {
            busyLabel = tr(R.string.docklet_installing)
            val result = TerminalFonts.installFromUri(context, uri, "")
            busyLabel = null
            result.onSuccess {
                refresh()
                onSelectFont(it.id)
                onNotify(tr(R.string.docklet_installed_and_enabled, it.displayName))
            }.onFailure { onNotify(it.message ?: tr(R.string.docklet_installation_failed)) }
        }
    }

    fun startDownload(target: String) {
        if (target.isBlank()) {
            onNotify(tr(R.string.docklet_enter_a_font_url_first))
            return
        }
        downloadJob?.cancel()
        downloadJob = scope.launch {
            busyLabel = tr(R.string.docklet_downloading_2)
            progress = null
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
                onNotify(tr(R.string.docklet_installed_and_enabled, it.displayName))
            }.onFailure { onNotify(it.message ?: tr(R.string.docklet_download_failed)) }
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
            SettingsSectionTitle(title = tr(R.string.docklet_preview), isFirst = true)
            SettingsGroupCard {
                TerminalFontPreview(typeface = typeface, fontSize = fontSize, label = tr(R.string.docklet_preview))
            }
        }

        item {
            SettingsSectionTitle(title = tr(R.string.docklet_font_size))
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
            SettingsSectionTitle(title = tr(R.string.docklet_font))
            SettingsGroupCard {
                FontRow(
                    title = tr(R.string.docklet_system_monospace_default),
                    subtitle = tr(R.string.docklet_no_download_required_works_on_any),
                    selected = selectedFontId.isBlank(),
                    onSelect = { onSelectFont("") },
                )
                installed.forEach { font ->
                    SettingsRowDivider(insetWithIcon = true)
                    FontRow(
                        title = font.displayName,
                        subtitle = formatByteSize(font.sizeBytes),
                        selected = selectedFontId == font.id,
                        onSelect = { onSelectFont(font.id) },
                        trailing = {
                            IconButton(onClick = {
                                SidekickHaptics.tick(view)
                                if (selectedFontId == font.id) onSelectFont("")
                                TerminalFonts.discard(context, font.id)
                                scope.launch { refresh() }
                                onNotify(tr(R.string.docklet_deleted, font.displayName))
                            }) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = tr(R.string.docklet_delete_3, font.displayName),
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
                        text = tr(R.string.docklet_installed_size, formatByteSize(totalBytes)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = SettingsTokens.RowHorizontalPadding,
                            vertical = 10.dp,
                        ),
                    )
                }
            }
        }

        item {
            SettingsSectionTitle(title = tr(R.string.docklet_add_font))
            SettingsGroupCard {
                Column(Modifier.padding(horizontal = SettingsTokens.RowHorizontalPadding, vertical = 12.dp)) {
                    Text(
                        text = tr(R.string.docklet_choose_a_ttf_otf_file_from),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingsButton(
                            SettingsAction.Secondary,
                            onClick = { picker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*")) },
                            enabled = busyLabel == null,
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(R.string.docklet_choose_from_files))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(tr(R.string.docklet_direct_font_url_https)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            val clipboard = LocalClipboardManager.current
                            IconButton(onClick = {
                                clipboard.getText()?.text?.let { url = it.trim() }
                            }) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = tr(R.string.docklet_paste))
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SettingsButton(
                            SettingsAction.Primary,
                            onClick = { startDownload(url) },
                            enabled = busyLabel == null && url.isNotBlank(),
                        ) { Text(tr(R.string.docklet_download_and_enable)) }
                        if (busyLabel != null) {
                            Text(busyLabel!!, style = MaterialTheme.typography.labelSmall)
                            IconButton(onClick = { downloadJob?.cancel() }) {
                                Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_cancel_download), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    progress?.let { (done, total) ->
                        Spacer(Modifier.height(6.dp))
                        TransferProgressDetail(done, total)
                    }
                }
            }
        }

        item {
            SettingsSectionTitle(title = tr(R.string.docklet_recommended_sources))
            SettingsGroupCard {
                terminalFontSources.forEachIndexed { idx, src ->
                    if (idx > 0) SettingsRowDivider()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = busyLabel == null) {
                                SidekickHaptics.tick(view)
                                url = src.url
                                startDownload(src.url)
                            }
                            .padding(horizontal = SettingsTokens.RowHorizontalPadding, vertical = 12.dp),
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
                text = tr(R.string.docklet_fonts_are_stored_in_the_app),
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
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                SidekickHaptics.tick(view)
                onSelect()
            }
            .padding(horizontal = SettingsTokens.RowHorizontalPadding, vertical = 12.dp),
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
                contentDescription = tr(R.string.docklet_enabled),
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
            text = tr(R.string.docklet_user_replying_scripts),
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
