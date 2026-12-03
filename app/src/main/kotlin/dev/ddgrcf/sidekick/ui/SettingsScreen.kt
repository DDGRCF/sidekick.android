package dev.ddgrcf.sidekick.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PermDeviceInformation
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dev.ddgrcf.sidekick.SidekickApp
import dev.ddgrcf.sidekick.core.llm.InstalledLocalModel
import dev.ddgrcf.sidekick.core.llm.LlmEngineStatus
import dev.ddgrcf.sidekick.core.llm.LocalBackendPreference
import dev.ddgrcf.sidekick.core.llm.LocalModelCatalog
import dev.ddgrcf.sidekick.core.relay.RelayDevice
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.data.LlmBenchmarkUiState
import dev.ddgrcf.sidekick.data.ModelTransferState
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.ui.theme.ThemeMode
import dev.ddgrcf.sidekick.vm.SettingsViewModel
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit,
    onLoggedOut: () -> Unit,
) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val devices by vm.devices.collectAsStateWithLifecycle()
    val otpauthUri by vm.otpauthUri.collectAsStateWithLifecycle()
    val recoveryCodes by vm.recoveryCodes.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val installedLocalModels by vm.installedLocalModels.collectAsStateWithLifecycle()
    val localModelTransfer by vm.localModelTransfer.collectAsStateWithLifecycle()
    val localLlmEngineStatus by vm.localLlmEngineStatus.collectAsStateWithLifecycle()
    val localLlmBenchmark by vm.localLlmBenchmark.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(Unit) {
        vm.refreshDevices()
        vm.refreshLocalModels()
    }

    SettingsContent(
        themeModeKey = prefs.themeMode,
        relayUrl = prefs.relayUrl,
        deviceId = prefs.deviceId,
        devices = devices,
        otpauthUri = otpauthUri,
        recoveryCodes = recoveryCodes,
        message = message,
        notifyTurnCompleted = prefs.notifyTurnCompleted,
        notifyApprovals = prefs.notifyApprovals,
        notifyErrors = prefs.notifyErrors,
        notifyLiveStatus = prefs.notifyLiveStatus,
        notifyPreview = prefs.notifyPreview,
        notifyTurnSilent = prefs.notifyTurnSilent,
        notifyMinTurnSeconds = prefs.notifyMinTurnSeconds,
        onBack = onBack,
        onSetThemeMode = vm::setThemeMode,
        onUpdateNotificationPrefs = vm::updateNotificationPrefs,
        onEnrollTotp = vm::enrollTotp,
        onConfirmTotp = vm::confirmTotp,
        onDismissRecoveryCodes = vm::dismissRecoveryCodes,
        onRevokeDevice = vm::revokeDevice,
        onLogout = { vm.logout(onLoggedOut) },
        localLlmEnabled = prefs.localLlmEnabled,
        localLlmModelId = prefs.localLlmModelId,
        localLlmBackend = prefs.localLlmBackend,
        localLlmIdleUnloadSec = prefs.localLlmIdleUnloadSec,
        localLlmAutoTitle = prefs.localLlmAutoTitle,
        localLlmPauseLowBattery = prefs.localLlmPauseLowBattery,
        localLlmCustomUrls = prefs.localLlmCustomUrls,
        installedLocalModels = installedLocalModels,
        localModelTransfer = localModelTransfer,
        localLlmEngineStatus = localLlmEngineStatus,
        localLlmBenchmark = localLlmBenchmark,
        modelsDirPath = vm.modelsDirPath,
        onUpdateLocalLlmPrefs = vm::updateLocalLlmPrefs,
        onDownloadLocalModel = vm::downloadLocalModel,
        onCancelLocalModelTransfer = vm::cancelLocalModelTransfer,
        onDeleteLocalModel = vm::deleteLocalModel,
        onUnloadLocalModel = vm::unloadLocalModel,
        onBenchmarkLocalModel = vm::benchmarkLocalModel,
    )
}

/**
 * 端侧小模型设置卡片：开关、模型选择、下载/删除、运行状态、基准测试与高级设置。
 *
 * 这段原本内联在 1300 行的 `SettingsContent` 里，和整页状态、LazyColumn 条目混在
 * 同一个作用域，任何端侧模型调整都要在整页里翻。抽成独立 composable 后，它的
 * 重组范围也不再牵动整页。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LocalModelSettingsItem(
    localLlmEnabled: Boolean,
    localLlmModelId: String,
    localLlmBackend: String,
    localLlmIdleUnloadSec: Int,
    localLlmAutoTitle: Boolean,
    localLlmPauseLowBattery: Boolean,
    localLlmCustomUrls: Map<String, String>,
    installedLocalModels: List<InstalledLocalModel>,
    localModelTransfer: ModelTransferState,
    localLlmEngineStatus: LlmEngineStatus,
    localLlmBenchmark: LlmBenchmarkUiState,
    modelsDirPath: String,
    onUpdateLocalLlmPrefs: (
        enabled: Boolean?,
        modelId: String?,
        backend: String?,
        idleUnloadSec: Int?,
        autoTitle: Boolean?,
        pauseLowBattery: Boolean?,
        customUrlModelId: String?,
        customUrlValue: String?,
    ) -> Unit,
    onDownloadLocalModel: (String, String) -> Unit,
    onCancelLocalModelTransfer: () -> Unit,
    onDeleteLocalModel: (String) -> Unit,
    onUnloadLocalModel: () -> Unit,
    onBenchmarkLocalModel: (String) -> Unit,
    onCopyValue: (label: String, value: String) -> Unit,
) {
    // Page-local UI state: keeping it here means toggling the advanced section
    // re-renders only this card, not the whole settings list.
    var advancedLlmExpanded by rememberSaveable { mutableStateOf(false) }
    // The model menu and the three model dialogs are all owned by this card, so
    // their state lives here too instead of on the settings page.
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var detailModelId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDeleteModelId by rememberSaveable { mutableStateOf<String?>(null) }
    var downloadDialogModelId by rememberSaveable { mutableStateOf<String?>(null) }
    var downloadDialogUrl by rememberSaveable { mutableStateOf("") }

    SectionHeader(
        title = "端侧小模型（离线运行）",
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
    Column(modifier = Modifier.fillMaxWidth()) {
            val installedById = remember(installedLocalModels) {
                installedLocalModels.associateBy { it.spec.id }
            }
            val selectedSpec = LocalModelCatalog.byId(localLlmModelId)
            val selectedInstalled = installedById[selectedSpec.id]
            SectionHeader(
                title = "端侧小模型（离线运行）",
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                NotificationSwitchRow(
                    title = "启用端侧摘要与智能标题",
                    subtitle = "完全离线运行，不消耗工作站上下文与任何 API 额度",
                    checked = localLlmEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateLocalLlmPrefs(enabled, null, null, null, null, null, null, null)
                    },
                )

                AnimatedVisibility(visible = localLlmEnabled || localModelTransfer.active) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (localModelTransfer.active) {
                            val pct = (localModelTransfer.progress * 100f).toInt().coerceIn(0, 100)
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = localModelTransfer.sourceLabel.ifBlank { "正在下载模型" },
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = onCancelLocalModelTransfer) {
                                            Text("取消")
                                        }
                                    }
                                    if (localModelTransfer.totalBytes > 0L) {
                                        LinearProgressIndicator(
                                            progress = { localModelTransfer.progress },
                                            modifier = Modifier.fillMaxWidth().height(4.dp),
                                        )
                                        Text(
                                            text = "$pct% · ${formatModelBytes(localModelTransfer.transferredBytes)} / ${formatModelBytes(localModelTransfer.totalBytes)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(4.dp))
                                    }
                                }
                            }
                        } else if (!localModelTransfer.error.isNullOrBlank()) {
                            ErrorBanner(localModelTransfer.error)
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "选择端侧模型",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !localModelTransfer.active) {
                                            modelMenuExpanded = true
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 56.dp)
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (selectedInstalled != null) Icons.Rounded.CheckCircle else Icons.Rounded.Memory,
                                            contentDescription = null,
                                            tint = if (selectedInstalled != null) {
                                                SidekickThemeExtras.colors.success
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = selectedSpec.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = if (selectedInstalled != null) {
                                                    "已下载 · ${formatModelBytes(selectedInstalled.sizeBytes)}"
                                                } else {
                                                    "未下载 · 约 ${formatModelBytes(selectedSpec.approxSizeBytes)}"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDropDown,
                                            contentDescription = "展开模型列表",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = modelMenuExpanded,
                                    onDismissRequest = { modelMenuExpanded = false },
                                ) {
                                    LocalModelCatalog.specs.forEach { spec ->
                                        val itemInstalled = installedById[spec.id]
                                        val isCurrent = spec.id == selectedSpec.id
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = if (isCurrent) Icons.Rounded.Check else Icons.Rounded.Memory,
                                                    contentDescription = null,
                                                    tint = if (isCurrent) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                )
                                            },
                                            text = {
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = spec.displayName,
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                                        ),
                                                    )
                                                    Text(
                                                        text = buildString {
                                                            append(
                                                                if (itemInstalled != null) {
                                                                    "已下载 ${formatModelBytes(itemInstalled.sizeBytes)}"
                                                                } else {
                                                                    "未下载 · 约 ${formatModelBytes(spec.approxSizeBytes)}"
                                                                },
                                                            )
                                                            if (spec.architecture.isNotBlank()) {
                                                                append(" · ").append(spec.architecture)
                                                            }
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            },
                                            onClick = {
                                                modelMenuExpanded = false
                                                onUpdateLocalLlmPrefs(null, spec.id, null, null, null, null, null, null)
                                            },
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (selectedInstalled == null) {
                                    FilledTonalButton(
                                        onClick = {
                                            downloadDialogModelId = selectedSpec.id
                                            downloadDialogUrl = localLlmCustomUrls[selectedSpec.id].orEmpty()
                                                .ifBlank { selectedSpec.defaultDownloadUrl }
                                        },
                                        enabled = !localModelTransfer.active,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 44.dp),
                                    ) {
                                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("从 HuggingFace 下载")
                                    }
                                    OutlinedButton(
                                        onClick = { detailModelId = selectedSpec.id },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                                    ) {
                                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("详情")
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = { detailModelId = selectedSpec.id },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 44.dp),
                                    ) {
                                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("模型详情与管理")
                                    }
                                    OutlinedButton(
                                        onClick = { onBenchmarkLocalModel(selectedSpec.id) },
                                        enabled = !localLlmBenchmark.running,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                                    ) {
                                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("测速")
                                    }
                                }
                            }
                        }

                        if (localLlmEngineStatus.loadedModelId.isNotBlank() ||
                            localLlmEngineStatus.loading ||
                            !localLlmEngineStatus.lastGpuError.isNullOrBlank()
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (localLlmEngineStatus.loadedModelId.isNotBlank() || localLlmEngineStatus.loading) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = if (localLlmEngineStatus.loading) {
                                                    "正在加载端侧模型…"
                                                } else {
                                                    "当前常驻：${LocalModelCatalog.byId(localLlmEngineStatus.loadedModelId).displayName} (${localLlmEngineStatus.backendUsed.uppercase()})"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (!localLlmEngineStatus.loading) {
                                                TextButton(onClick = onUnloadLocalModel) {
                                                    Text("立即释放")
                                                }
                                            }
                                        }
                                    }
                                    if (!localLlmEngineStatus.lastGpuError.isNullOrBlank()) {
                                        Text(
                                            text = "GPU 说明：${localLlmEngineStatus.lastGpuError}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }

                        if (localLlmBenchmark.running || localLlmBenchmark.charsPerSec > 0f || !localLlmBenchmark.error.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (localLlmBenchmark.running) {
                                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                            Text("正在运行本地测速…", style = MaterialTheme.typography.labelSmall)
                                        } else if (!localLlmBenchmark.error.isNullOrBlank()) {
                                            Text(
                                                text = "测速失败：${localLlmBenchmark.error}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        } else {
                                            Text(
                                                text = "${localLlmBenchmark.backendUsed.uppercase()} · 加载 ${localLlmBenchmark.loadMs}ms · 首字 ${localLlmBenchmark.ttftMs}ms · ${String.format(Locale.US, "%.1f", localLlmBenchmark.charsPerSec)} 字/s",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            )
                                        }
                                    }
                                    if (!localLlmBenchmark.gpuFallbackReason.isNullOrBlank() && localLlmBenchmark.error.isNullOrBlank()) {
                                        Text(
                                            text = "自动模式已回退 CPU：${localLlmBenchmark.gpuFallbackReason}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }

                        HairlineDivider()

                        val backendSummary = LocalBackendPreference.fromKey(localLlmBackend).label
                        val idleSummary = when (localLlmIdleUnloadSec) {
                            0 -> "用完即卸"
                            60 -> "闲置 1 分钟释放"
                            300 -> "闲置 5 分钟释放"
                            else -> "闲置 ${localLlmIdleUnloadSec / 60} 分钟释放"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { advancedLlmExpanded = !advancedLlmExpanded }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("高级与功耗设置", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "$backendSummary · $idleSummary",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = if (advancedLlmExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (advancedLlmExpanded) "收起高级设置" else "展开高级设置",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        AnimatedVisibility(visible = advancedLlmExpanded) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                NotificationSwitchRow(
                                    title = "打开会话自动提炼标题",
                                    subtitle = "进入会话且积累 2 条以上消息后自动替换 UUID 为中文主题标题",
                                    checked = localLlmAutoTitle,
                                    onCheckedChange = { auto ->
                                        onUpdateLocalLlmPrefs(null, null, null, null, auto, null, null, null)
                                    },
                                )
                                NotificationSwitchRow(
                                    title = "低电量暂停后台自动推理",
                                    subtitle = "电量低于 20% 且未充电时暂停后台自动标题（手动点击概要不受限）",
                                    checked = localLlmPauseLowBattery,
                                    onCheckedChange = { pause ->
                                        onUpdateLocalLlmPrefs(null, null, null, null, null, pause, null, null)
                                    },
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("推理后端偏好", style = MaterialTheme.typography.bodyMedium)
                                    val backendOpts = LocalBackendPreference.entries
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        backendOpts.forEachIndexed { idx, pref ->
                                            SegmentedButton(
                                                selected = localLlmBackend.equals(pref.key, ignoreCase = true),
                                                onClick = {
                                                    onUpdateLocalLlmPrefs(null, null, pref.key, null, null, null, null, null)
                                                },
                                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = backendOpts.size),
                                            ) {
                                                Text(pref.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                    val backendExplain = when (LocalBackendPreference.fromKey(localLlmBackend)) {
                                        LocalBackendPreference.AUTO -> "自动：优先尝试 GPU，初始化或推理异常时自动回退 CPU 兜底"
                                        LocalBackendPreference.GPU -> "GPU：强制使用 GPU；初始化或推理失败时直接报错，不回退 CPU"
                                        LocalBackendPreference.CPU -> "CPU：强制仅使用 CPU 多线程推理，稳定性高但速度较 GPU 慢"
                                    }
                                    Text(
                                        text = backendExplain,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("模型内存自动释放（闲置卸载）", style = MaterialTheme.typography.bodyMedium)
                                    val idleOptions = remember {
                                        listOf(60 to "1 分钟", 120 to "2 分钟", 300 to "5 分钟", 0 to "用完即卸")
                                    }
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        idleOptions.forEachIndexed { idx, (sec, label) ->
                                            SegmentedButton(
                                                selected = localLlmIdleUnloadSec == sec,
                                                onClick = {
                                                    onUpdateLocalLlmPrefs(null, null, null, sec, null, null, null, null)
                                                },
                                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = idleOptions.size),
                                            ) {
                                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            HairlineDivider()
    }
    Spacer(Modifier.height(6.dp))
    HairlineDivider()

    detailModelId?.let { targetId ->
        val spec = LocalModelCatalog.byId(targetId)
        val installed = installedLocalModels.firstOrNull { it.spec.id == spec.id }
        val isLoaded = localLlmEngineStatus.loadedModelId == spec.id
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { detailModelId = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (installed != null) Icons.Rounded.CheckCircle else Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = if (installed != null) {
                            SidekickThemeExtras.colors.success
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = spec.displayName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            text = spec.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HairlineDivider()

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (spec.architecture.isNotBlank()) {
                                ModelDetailRow("模型架构", spec.architecture)
                            }
                            ModelDetailRow("量化精度", spec.quantization, mono = true)
                            ModelDetailRow("最大上下文", "${spec.defaultMaxTokens} tokens", mono = true)
                            if (spec.repoSlug.isNotBlank()) {
                                ModelDetailRow(
                                    label = "HuggingFace 仓库",
                                    value = spec.repoSlug,
                                    mono = true,
                                    onCopy = { onCopyValue("仓库名", spec.repoSlug) },
                                )
                            }
                            ModelDetailRow("模型文件名", spec.filename, mono = true)
                            ModelDetailRow(
                                label = "本地状态",
                                value = if (installed != null) {
                                    "已安装 · ${formatModelBytes(installed.sizeBytes)}"
                                } else {
                                    "未下载 · 预计 ${formatModelBytes(spec.approxSizeBytes)}"
                                },
                                mono = true,
                            )
                            val storeLocation = installed?.file?.absolutePath ?: modelsDirPath
                            if (storeLocation.isNotBlank()) {
                                ModelDetailRow(
                                    label = "本地存储路径",
                                    value = storeLocation,
                                    mono = true,
                                    onCopy = { onCopyValue("存储路径", storeLocation) },
                                )
                            }
                            if (isLoaded) {
                                ModelDetailRow(
                                    label = "内存状态",
                                    value = "常驻内存中 (${localLlmEngineStatus.backendUsed.uppercase()})",
                                    mono = true,
                                )
                            }
                            if (localLlmBenchmark.modelId == spec.id && localLlmBenchmark.charsPerSec > 0f) {
                                ModelDetailRow(
                                    label = "最近测速",
                                    value = "${localLlmBenchmark.backendUsed.uppercase()} · 加载 ${localLlmBenchmark.loadMs}ms · 首字 ${localLlmBenchmark.ttftMs}ms · ${String.format(Locale.US, "%.1f", localLlmBenchmark.charsPerSec)} 字/s",
                                    mono = true,
                                )
                            }
                        }
                    }
                }

                if (installed == null) {
                    Button(
                        onClick = {
                            detailModelId = null
                            downloadDialogModelId = spec.id
                            downloadDialogUrl = localLlmCustomUrls[spec.id].orEmpty()
                                .ifBlank { spec.defaultDownloadUrl }
                        },
                        enabled = !localModelTransfer.active,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("从 HuggingFace 下载")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onBenchmarkLocalModel(spec.id) },
                            enabled = !localLlmBenchmark.running,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (localLlmBenchmark.running) "测速中…" else "本地测速")
                        }
                        if (isLoaded) {
                            OutlinedButton(
                                onClick = onUnloadLocalModel,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text("释放内存")
                            }
                        }
                    }
                    TextButton(
                        onClick = { confirmDeleteModelId = spec.id },
                        enabled = !localModelTransfer.active,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("删除模型文件", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    confirmDeleteModelId?.let { targetId ->
        val spec = LocalModelCatalog.byId(targetId)
        AlertDialog(
            onDismissRequest = { confirmDeleteModelId = null },
            title = { Text("删除 ${spec.displayName}？") },
            text = { Text("将删除本地 ${spec.filename} 文件以释放存储空间，后续使用需重新从 HuggingFace 下载。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteModelId = null
                        onDeleteLocalModel(targetId)
                    },
                ) {
                    Text("确认删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteModelId = null }) { Text("取消") }
            },
        )
    }

    downloadDialogModelId?.let { targetModelId ->
        val spec = LocalModelCatalog.byId(targetModelId)
        AlertDialog(
            onDismissRequest = { downloadDialogModelId = null },
            title = { Text("从 HuggingFace 下载 ${spec.displayName}") },
            text = {
                val usingMirror = downloadDialogUrl.contains("hf-mirror.com", ignoreCase = true)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "直接从 HuggingFace 下载 .litertlm 模型到本地存储（支持断点续传），网络受限时可一键切换 HF-Mirror 镜像：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !usingMirror,
                            onClick = { downloadDialogUrl = spec.defaultDownloadUrl },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        ) {
                            Text("HuggingFace 官方", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        SegmentedButton(
                            selected = usingMirror,
                            onClick = { downloadDialogUrl = spec.mirrorDownloadUrl() },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        ) {
                            Text("HF-Mirror 镜像", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedTextField(
                        value = downloadDialogUrl,
                        onValueChange = { downloadDialogUrl = it },
                        label = { Text("模型 .litertlm 下载地址") },
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val url = downloadDialogUrl.trim()
                        downloadDialogModelId = null
                        onUpdateLocalLlmPrefs(null, targetModelId, null, null, null, null, targetModelId, url)
                        onDownloadLocalModel(targetModelId, url)
                    },
                    enabled = downloadDialogUrl.isNotBlank(),
                ) {
                    Text("开始下载")
                }
            },
            dismissButton = {
                TextButton(onClick = { downloadDialogModelId = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsContent(
    themeModeKey: String,
    relayUrl: String,
    deviceId: String,
    devices: List<RelayDevice>,
    otpauthUri: String?,
    recoveryCodes: List<String>,
    message: String?,
    onBack: () -> Unit,
    onSetThemeMode: (String) -> Unit,
    onEnrollTotp: () -> Unit,
    onConfirmTotp: (String) -> Unit,
    onDismissRecoveryCodes: () -> Unit,
    onRevokeDevice: (String) -> Unit,
    onLogout: () -> Unit,
    notifyTurnCompleted: Boolean = true,
    notifyApprovals: Boolean = true,
    notifyErrors: Boolean = true,
    notifyLiveStatus: Boolean = true,
    notifyPreview: Boolean = true,
    notifyTurnSilent: Boolean = false,
    notifyMinTurnSeconds: Int = 0,
    onUpdateNotificationPrefs: (
        notifyTurnCompleted: Boolean?,
        notifyApprovals: Boolean?,
        notifyErrors: Boolean?,
        notifyLiveStatus: Boolean?,
        notifyPreview: Boolean?,
        notifyTurnSilent: Boolean?,
        notifyMinTurnSeconds: Int?,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    localLlmEnabled: Boolean = false,
    localLlmModelId: String = LocalModelCatalog.ID_MINICPM5_2B,
    localLlmBackend: String = LocalBackendPreference.AUTO.key,
    localLlmIdleUnloadSec: Int = 120,
    localLlmAutoTitle: Boolean = true,
    localLlmPauseLowBattery: Boolean = true,
    localLlmCustomUrls: Map<String, String> = emptyMap(),
    installedLocalModels: List<InstalledLocalModel> = emptyList(),
    localModelTransfer: ModelTransferState = ModelTransferState(),
    localLlmEngineStatus: LlmEngineStatus = LlmEngineStatus(),
    localLlmBenchmark: LlmBenchmarkUiState = LlmBenchmarkUiState(),
    modelsDirPath: String = "",
    onUpdateLocalLlmPrefs: (
        enabled: Boolean?,
        modelId: String?,
        backend: String?,
        idleUnloadSec: Int?,
        autoTitle: Boolean?,
        pauseLowBattery: Boolean?,
        customUrlModelId: String?,
        customUrlValue: String?,
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onDownloadLocalModel: (String, String) -> Unit = { _, _ -> },
    onCancelLocalModelTransfer: () -> Unit = {},
    onDeleteLocalModel: (String) -> Unit = {},
    onUnloadLocalModel: () -> Unit = {},
    onBenchmarkLocalModel: (String) -> Unit = {},
) {
    var totpCode by rememberSaveable { mutableStateOf("") }
    var deviceToRevoke by remember { mutableStateOf<RelayDevice?>(null) }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val currentTheme = ThemeMode.fromKey(themeModeKey)

    fun copyWithToast(label: String, value: String) {
        if (value.isBlank()) return
        clipboard.setText(AnnotatedString(value))
        scope.launch { snackbarHostState.showSnackbar("已复制 $label") }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
        ) {
            item {
                SectionHeader(
                    title = "外观与主题",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text("主题模式", style = MaterialTheme.typography.titleMedium)
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { idx, mode ->
                            val icon = when (mode) {
                                ThemeMode.SYSTEM -> Icons.Rounded.SettingsBrightness
                                ThemeMode.DARK -> Icons.Rounded.DarkMode
                                ThemeMode.LIGHT -> Icons.Rounded.LightMode
                            }
                            SegmentedButton(
                                selected = currentTheme == mode,
                                onClick = { onSetThemeMode(mode.key) },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = ThemeMode.entries.size),
                                icon = {
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                            ) {
                                Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                HairlineDivider()
            }

            item {
                val context = LocalContext.current
                SectionHeader(
                    title = "后台通知与实况状态",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    NotificationSwitchRow(
                        title = "回合完成提醒",
                        subtitle = "Agent 完成一轮回复后推送摘要，支持直接回复",
                        checked = notifyTurnCompleted,
                        onCheckedChange = { onUpdateNotificationPrefs(it, null, null, null, null, null, null) },
                    )
                    NotificationSwitchRow(
                        title = "审批与提问强提醒",
                        subtitle = "请求权限或选择题时弹出，支持通知栏一键审批",
                        checked = notifyApprovals,
                        onCheckedChange = { onUpdateNotificationPrefs(null, it, null, null, null, null, null) },
                    )
                    NotificationSwitchRow(
                        title = "异常中断警示",
                        subtitle = "后台会话报错或意外退出时立即通知",
                        checked = notifyErrors,
                        onCheckedChange = { onUpdateNotificationPrefs(null, null, it, null, null, null, null) },
                    )
                    NotificationSwitchRow(
                        title = "常驻实时工作台",
                        subtitle = "状态栏/实况条实时显示运行阶段与耗时计时器",
                        checked = notifyLiveStatus,
                        onCheckedChange = { onUpdateNotificationPrefs(null, null, null, it, null, null, null) },
                    )
                    NotificationSwitchRow(
                        title = "通知内显示回复摘要",
                        subtitle = "隐藏时仅提示“已完成本轮任务”，保护隐私",
                        checked = notifyPreview,
                        onCheckedChange = { onUpdateNotificationPrefs(null, null, null, null, it, null, null) },
                    )
                    NotificationSwitchRow(
                        title = "完成提醒静默",
                        subtitle = "回合完成不响铃不震动，仅审批和异常保持提醒",
                        checked = notifyTurnSilent,
                        onCheckedChange = { onUpdateNotificationPrefs(null, null, null, null, null, it, null) },
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text("仅耗时达到以下时长才提醒完成", style = MaterialTheme.typography.bodyMedium)
                        }
                        val thresholds = remember {
                            listOf(0 to "全部", 10 to "10s+", 30 to "30s+", 60 to "1m+")
                        }
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            thresholds.forEachIndexed { idx, (sec, label) ->
                                SegmentedButton(
                                    selected = notifyMinTurnSeconds == sec,
                                    onClick = { onUpdateNotificationPrefs(null, null, null, null, null, null, sec) },
                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = thresholds.size),
                                ) {
                                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    data = Uri.fromParts("package", context.packageName, null)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(fallback) }
                                    .onFailure { runCatching { context.startActivity(intent) } }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("打开系统通知与实况权限设置")
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                HairlineDivider()
            }

            item {
                LocalModelSettingsItem(
                    localLlmEnabled = localLlmEnabled,
                    localLlmModelId = localLlmModelId,
                    localLlmBackend = localLlmBackend,
                    localLlmIdleUnloadSec = localLlmIdleUnloadSec,
                    localLlmAutoTitle = localLlmAutoTitle,
                    localLlmPauseLowBattery = localLlmPauseLowBattery,
                    localLlmCustomUrls = localLlmCustomUrls,
                    installedLocalModels = installedLocalModels,
                    localModelTransfer = localModelTransfer,
                    localLlmEngineStatus = localLlmEngineStatus,
                    localLlmBenchmark = localLlmBenchmark,
                    modelsDirPath = modelsDirPath,
                    onUpdateLocalLlmPrefs = onUpdateLocalLlmPrefs,
                    onDownloadLocalModel = onDownloadLocalModel,
                    onCancelLocalModelTransfer = onCancelLocalModelTransfer,
                    onDeleteLocalModel = onDeleteLocalModel,
                    onUnloadLocalModel = onUnloadLocalModel,
                    onBenchmarkLocalModel = onBenchmarkLocalModel,
                    onCopyValue = { label, value -> copyWithToast(label, value) },
                )
            }

            item {
                SectionHeader(
                    title = "账号与中继",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    InfoCopyRow(
                        icon = Icons.Rounded.Language,
                        label = "Relay URL",
                        value = relayUrl.ifBlank { "未设置" },
                        canCopy = relayUrl.isNotBlank(),
                        onCopy = { copyWithToast("Relay URL", relayUrl) },
                    )
                    HairlineDivider(Modifier.padding(start = 46.dp))
                    InfoCopyRow(
                        icon = Icons.Rounded.PermDeviceInformation,
                        label = "Device ID",
                        value = deviceId.ifBlank { "未注册" },
                        canCopy = deviceId.isNotBlank(),
                        onCopy = { copyWithToast("Device ID", deviceId) },
                    )
                    HairlineDivider()
                }
            }

            item {
                SectionHeader(
                    title = "安全验证",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text("两步验证 (TOTP)", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "保护账号免受未授权 OAuth 登录，重新绑定会生成新密钥与恢复码。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (otpauthUri == null) {
                        FilledTonalButton(
                            onClick = onEnrollTotp,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("绑定 / 重置 TOTP")
                        }
                    } else {
                        val bmp by produceState<Bitmap?>(initialValue = null, otpauthUri) {
                            value = withContext(Dispatchers.IO) { renderQrBitmap(otpauthUri) }
                        }
                        if (bmp != null) {
                            Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            ) {
                                Image(
                                    bitmap = bmp!!.asImageBitmap(),
                                    contentDescription = "TOTP QR",
                                    modifier = Modifier
                                        .padding(12.dp)
                                        .size(188.dp),
                                )
                            }
                        }
                        OutlinedTextField(
                            value = totpCode,
                            onValueChange = { raw -> totpCode = raw.filter { it.isDigit() }.take(6) },
                            label = { Text("输入验证器 6 位验证码确认") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                val submitted = totpCode
                                totpCode = ""
                                onConfirmTotp(submitted)
                            },
                            enabled = totpCode.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("激活 TOTP")
                        }
                    }
                }
                HairlineDivider()
            }

            item {
                SectionHeader(
                    title = "已注册设备",
                    trailing = "${devices.size}",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
                )
                if (devices.isNotEmpty()) {
                    HairlineDivider()
                } else {
                    Text(
                        text = "暂无已注册设备",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                    HairlineDivider()
                }
            }

            itemsIndexed(devices, key = { _, it -> it.id }) { idx, dev ->
                val isBridge = dev.kind.equals("bridge", ignoreCase = true)
                val isSelf = deviceId.isNotBlank() && dev.id == deviceId
                val extras = SidekickThemeExtras.colors
                val mutedVariant = MaterialTheme.colorScheme.onSurfaceVariant
                val rowBg = if (dev.online) {
                    MaterialTheme.colorScheme.background
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                }
                Surface(
                    color = rowBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp)
                            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isBridge) Icons.Rounded.Computer else Icons.Rounded.Smartphone,
                            contentDescription = null,
                            tint = if (dev.online) MaterialTheme.colorScheme.primary else mutedVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = dev.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (dev.online) MaterialTheme.colorScheme.onSurface else mutedVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        append(dev.kind)
                                        if (isSelf) append(" · 本机")
                                        if (!dev.online) append(" · 离线")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (dev.online) extras.success else mutedVariant.copy(alpha = 0.78f),
                                )
                            }
                            Text(
                                text = "指纹 ${SecretStore.fingerprintFromBase64(dev.pubkey)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = if (dev.online) mutedVariant else mutedVariant.copy(alpha = 0.72f),
                            )
                        }
                        IconButton(onClick = { deviceToRevoke = dev }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "吊销", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                val nextOnline = devices.getOrNull(idx + 1)?.online
                if (idx < devices.lastIndex && dev.online && nextOnline == true) {
                    HairlineDivider(Modifier.padding(start = 48.dp))
                } else {
                    HairlineDivider()
                }
            }

            if (!message.isNullOrBlank()) {
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        ErrorBanner(message)
                    }
                }
            }

            item {
                val crashContext = LocalContext.current
                var crashLog by remember { mutableStateOf(SidekickApp.readLastCrashLog(crashContext)) }
                if (crashLog.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "最近一次崩溃日志",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { copyWithToast("崩溃日志", crashLog) }) {
                                    Text("复制")
                                }
                                TextButton(
                                    onClick = {
                                        SidekickApp.clearLastCrashLog(crashContext)
                                        crashLog = ""
                                    },
                                ) {
                                    Text("清除")
                                }
                            }
                            Text(
                                text = crashLog.lines().take(12).joinToString("\n"),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 12,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { confirmLogout = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .defaultMinSize(minHeight = 50.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("退出登录")
                }
            }
        }
    }

    deviceToRevoke?.let { target ->
        AlertDialog(
            onDismissRequest = { deviceToRevoke = null },
            title = { Text("吊销设备？") },
            text = { Text("确定吊销「${target.name}」吗？该设备将立即断开并无法再访问中继。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deviceToRevoke = null
                        onRevokeDevice(target.id)
                    },
                ) {
                    Text("确认吊销", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deviceToRevoke = null }) { Text("取消") }
            },
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("退出登录？") },
            text = { Text("退出后将清除本机访问令牌与设备 pin 记录（主题偏好保留）。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmLogout = false
                        onLogout()
                    },
                ) {
                    Text("退出登录", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("取消") }
            },
        )
    }


    if (recoveryCodes.isNotEmpty()) {
        val extras = SidekickThemeExtras.colors
        AlertDialog(
            onDismissRequest = onDismissRecoveryCodes,
            title = { Text("一次性恢复码") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("仅显示这一次，请离线妥善保存：", color = MaterialTheme.colorScheme.error)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = extras.codeBg,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(recoveryCodes.chunked(2)) { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    pair.forEach { rc ->
                                        Text(
                                            text = rc,
                                            fontFamily = FontFamily.Monospace,
                                            color = extras.codeText,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissRecoveryCodes) { Text("我已保存") }
            },
        )
    }
}

@Composable
private fun InfoCopyRow(
    icon: ImageVector,
    label: String,
    value: String,
    canCopy: Boolean,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (canCopy) {
            IconButton(onClick = onCopy) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "复制 $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun NotificationSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun ModelDetailRow(
    label: String,
    value: String,
    mono: Boolean = false,
    onCopy: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp),
        )
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (onCopy != null) {
            IconButton(
                onClick = onCopy,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "复制 $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

private fun formatModelBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
    val mb = bytes / (1024.0 * 1024.0)
    if (mb >= 1.0) return String.format(Locale.US, "%.1f MB", mb)
    return "${bytes / 1024} KB"
}

private fun renderQrBitmap(content: String): Bitmap? {
    return runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 400, 400)
        val bmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        for (x in 0 until 400) {
            for (y in 0 until 400) {
                bmp.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
        bmp
    }.getOrNull()
}
