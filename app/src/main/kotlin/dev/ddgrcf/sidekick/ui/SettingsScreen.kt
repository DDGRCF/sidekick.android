package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.util.ChatTrace
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PermDeviceInformation
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import dev.ddgrcf.sidekick.service.PushDistributorInfo
import dev.ddgrcf.sidekick.service.RelayForegroundService
import dev.ddgrcf.sidekick.service.UnifiedPushManager
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.ui.theme.ThemeMode
import dev.ddgrcf.sidekick.vm.SettingsViewModel
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SettingsPage(val title: String) {
    HOME("设置"),
    NOTIFICATIONS("通知与实况提醒"),
    OFFLINE_PUSH("后台离线推送"),
    LOCAL_MODEL("端侧小模型"),
    DEVICES("已注册设备"),
    TERMINAL_FONT("终端字体"),
}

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
    val pushDistributors by vm.pushDistributors.collectAsStateWithLifecycle()
    val pushBusy by vm.pushBusy.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        vm.refreshDevices()
        vm.refreshLocalModels()
        vm.refreshPushDistributors()
    }

    SettingsContent(
        pendingSavePaths = vm::pendingSavePaths,
        themeModeKey = prefs.themeMode,
        terminalFontId = prefs.terminalFontId,
        terminalFontSize = prefs.terminalFontSize,
        onSetTerminalFont = vm::setTerminalFont,
        onSetTerminalFontSize = vm::setTerminalFontSize,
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
        localLlmMaxTokens = prefs.localLlmMaxTokens,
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
        pushEnabled = prefs.pushEnabled,
        pushMode = prefs.pushMode,
        pushDistributor = prefs.pushDistributor,
        pushEndpoint = prefs.pushEndpoint,
        pushDistributors = pushDistributors,
        pushBusy = pushBusy,
        onRefreshPushDistributors = vm::refreshPushDistributors,
        onEnableUnifiedPush = vm::enableUnifiedPush,
        onSaveDirectNtfyUrl = vm::saveDirectNtfyUrl,
        onDisableOfflinePush = vm::disableOfflinePush,
        onSendTestPush = vm::sendTestPush,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    pendingSavePaths: () -> Set<String> = { emptySet() },
    themeModeKey: String,
    terminalFontId: String = "",
    terminalFontSize: Float = 11.5f,
    onSetTerminalFont: (String) -> Unit = {},
    onSetTerminalFontSize: (Float) -> Unit = {},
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
    localLlmMaxTokens: Int = 0,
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
        maxTokens: Int?,
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onDownloadLocalModel: (String, String) -> Unit = { _, _ -> },
    onCancelLocalModelTransfer: () -> Unit = {},
    onDeleteLocalModel: (String) -> Unit = {},
    onUnloadLocalModel: () -> Unit = {},
    onBenchmarkLocalModel: (String) -> Unit = {},
    pushEnabled: Boolean = false,
    pushMode: String = UnifiedPushManager.MODE_UNIFIED_PUSH,
    pushDistributor: String = "",
    pushEndpoint: String = "",
    pushDistributors: List<PushDistributorInfo> = emptyList(),
    pushBusy: Boolean = false,
    onRefreshPushDistributors: () -> Unit = {},
    onEnableUnifiedPush: (String) -> Unit = {},
    onSaveDirectNtfyUrl: (String) -> Unit = {},
    onDisableOfflinePush: () -> Unit = {},
    onSendTestPush: () -> Unit = {},
) {
    var currentPage by rememberSaveable { mutableStateOf(SettingsPage.HOME) }
    var showTotpSheet by rememberSaveable { mutableStateOf(false) }
    var chatLog by remember { mutableStateOf<String?>(null) }
    var showCrashLogSheet by rememberSaveable { mutableStateOf(false) }
    var deviceToRevoke by remember { mutableStateOf<RelayDevice?>(null) }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    var crashLog by remember { mutableStateOf(SidekickApp.readLastCrashLog(context)) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val currentTheme = ThemeMode.fromKey(themeModeKey)

    LaunchedEffect(message) {
        val text = message?.trim().orEmpty()
        if (text.isNotEmpty()) {
            snackbarHostState.showSnackbar(text)
        }
    }

    LaunchedEffect(otpauthUri) {
        if (!otpauthUri.isNullOrBlank()) {
            showTotpSheet = true
        }
    }

    BackHandler(enabled = currentPage != SettingsPage.HOME) {
        currentPage = SettingsPage.HOME
    }

    fun copyWithToast(label: String, value: String) {
        if (value.isBlank()) return
        clipboard.setText(AnnotatedString(value))
        scope.launch { snackbarHostState.showSnackbar("已复制 $label") }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    title = { Text(currentPage.title) },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (currentPage == SettingsPage.HOME) onBack() else currentPage = SettingsPage.HOME
                            },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = if (currentPage == SettingsPage.HOME) "返回" else "返回设置",
                            )
                        }
                    },
                )
                HairlineDivider()
            }
        },
    ) { padding ->
        AnimatedContent(
            targetState = currentPage,
            transitionSpec = { SidekickMotion.page(back = targetState == SettingsPage.HOME) },
            label = "settings_page",
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { page ->
            when (page) {
                SettingsPage.HOME -> SettingsHomePage(
                    pendingSavePaths = pendingSavePaths,
                    onNotify = { text -> scope.launch { snackbarHostState.showSnackbar(text) } },
                    currentTheme = currentTheme,
                    onSetThemeMode = onSetThemeMode,
                    terminalFontId = terminalFontId,
                    onOpenTerminalFont = { currentPage = SettingsPage.TERMINAL_FONT },
                    notificationSummary = buildNotificationSummary(
                        notifyTurnCompleted = notifyTurnCompleted,
                        notifyApprovals = notifyApprovals,
                        notifyErrors = notifyErrors,
                        notifyLiveStatus = notifyLiveStatus,
                        notifyMinTurnSeconds = notifyMinTurnSeconds,
                    ),
                    offlinePushSummary = offlinePushStatusLabel(pushEnabled, pushMode, pushEndpoint),
                    offlinePushActive = pushEnabled && pushEndpoint.isNotBlank(),
                    localModelSummary = buildLocalModelSummary(
                        enabled = localLlmEnabled,
                        modelId = localLlmModelId,
                        backendKey = localLlmBackend,
                        installedModels = installedLocalModels,
                        transfer = localModelTransfer,
                    ),
                    localModelProgress = if (localModelTransfer.active) localModelTransfer.progress else null,
                    relayUrl = relayUrl,
                    deviceId = deviceId,
                    devices = devices,
                    hasCrashLog = crashLog.isNotBlank(),
                    onOpenNotifications = { currentPage = SettingsPage.NOTIFICATIONS },
                    onOpenOfflinePush = { currentPage = SettingsPage.OFFLINE_PUSH },
                    onOpenLocalModel = { currentPage = SettingsPage.LOCAL_MODEL },
                    onOpenTotp = { showTotpSheet = true },
                    onOpenDevices = { currentPage = SettingsPage.DEVICES },
                    onOpenChatLog = {
                        val log = ChatTrace.snapshot()
                        if (log.isBlank()) scope.launch { snackbarHostState.showSnackbar("暂无会话诊断记录") }
                        else chatLog = log
                    },
                    onOpenCrashLog = { showCrashLogSheet = true },
                    onCopyValue = ::copyWithToast,
                    onRequestLogout = { confirmLogout = true },
                )

                SettingsPage.NOTIFICATIONS -> NotificationSettingsPage(
                    notifyTurnCompleted = notifyTurnCompleted,
                    notifyApprovals = notifyApprovals,
                    notifyErrors = notifyErrors,
                    notifyLiveStatus = notifyLiveStatus,
                    notifyPreview = notifyPreview,
                    notifyTurnSilent = notifyTurnSilent,
                    notifyMinTurnSeconds = notifyMinTurnSeconds,
                    onUpdateNotificationPrefs = onUpdateNotificationPrefs,
                )

                SettingsPage.OFFLINE_PUSH -> OfflinePushSettingsPage(
                    pushEnabled = pushEnabled,
                    pushMode = pushMode,
                    pushDistributor = pushDistributor,
                    pushEndpoint = pushEndpoint,
                    pushDistributors = pushDistributors,
                    pushBusy = pushBusy,
                    onRefreshDistributors = onRefreshPushDistributors,
                    onEnableUnifiedPush = onEnableUnifiedPush,
                    onSaveDirectNtfyUrl = onSaveDirectNtfyUrl,
                    onDisablePush = onDisableOfflinePush,
                    onSendTestPush = onSendTestPush,
                    onCopyValue = ::copyWithToast,
                )

                SettingsPage.LOCAL_MODEL -> LocalModelSettingsPage(
                    localLlmEnabled = localLlmEnabled,
                    localLlmModelId = localLlmModelId,
                    localLlmBackend = localLlmBackend,
                    localLlmIdleUnloadSec = localLlmIdleUnloadSec,
                    localLlmAutoTitle = localLlmAutoTitle,
                    localLlmPauseLowBattery = localLlmPauseLowBattery,
                    localLlmCustomUrls = localLlmCustomUrls,
                    localLlmMaxTokens = localLlmMaxTokens,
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
                    onCopyValue = ::copyWithToast,
                )

                SettingsPage.DEVICES -> DevicesSettingsPage(
                    devices = devices,
                    selfDeviceId = deviceId,
                    onRevokeRequest = { deviceToRevoke = it },
                )
                SettingsPage.TERMINAL_FONT -> TerminalFontSettingsPage(
                    selectedFontId = terminalFontId,
                    fontSize = terminalFontSize,
                    onSelectFont = onSetTerminalFont,
                    onFontSizeChange = onSetTerminalFontSize,
                    // Settings-wide snackbar host, so messages look like every other
                    // settings page instead of a system toast.
                    onNotify = { text -> scope.launch { snackbarHostState.showSnackbar(text) } },
                )
            }
        }
    }

    if (showTotpSheet) {
        TotpSetupSheet(
            otpauthUri = otpauthUri,
            onDismiss = { showTotpSheet = false },
            onEnrollTotp = onEnrollTotp,
            onConfirmTotp = { code ->
                onConfirmTotp(code)
                showTotpSheet = false
            },
        )
    }

    chatLog?.let { log ->
        DiagnosticLogSheet(
            title = "会话诊断",
            log = log,
            onDismiss = { chatLog = null },
            onCopy = { copyWithToast("会话诊断", log) },
            onClear = {
                ChatTrace.clear()
                chatLog = null
            },
        )
    }
    if (showCrashLogSheet && crashLog.isNotBlank()) {
        DiagnosticLogSheet(
            title = "最近一次崩溃日志",
            log = crashLog,
            crash = true,
            onDismiss = { showCrashLogSheet = false },
            onCopy = { copyWithToast("崩溃日志", crashLog) },
            onClear = {
                SidekickApp.clearLastCrashLog(context)
                crashLog = ""
                showCrashLogSheet = false
            },
        )
    }

    deviceToRevoke?.let { target ->
        AlertDialog(
            onDismissRequest = { deviceToRevoke = null },
            title = { Text("吊销设备？") },
            text = { Text("确定吊销「${target.name}」吗？该设备将立即断开并无法再访问中继。") },
            confirmButton = {
                SettingsButton(
                    SettingsAction.Destructive,
                    onClick = {
                        deviceToRevoke = null
                        onRevokeDevice(target.id)
                    },
                ) {
                    Text("确认吊销")
                }
            },
            dismissButton = {
                SettingsButton(SettingsAction.Quiet, onClick = { deviceToRevoke = null }) { Text("取消") }
            },
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("退出登录？") },
            text = { Text("退出后将清除本机访问令牌与设备 pin 记录（主题偏好保留）。") },
            confirmButton = {
                SettingsButton(
                    SettingsAction.Destructive,
                    onClick = {
                        confirmLogout = false
                        onLogout()
                    },
                ) {
                    Text("退出登录")
                }
            },
            dismissButton = {
                SettingsButton(SettingsAction.Quiet, onClick = { confirmLogout = false }) { Text("取消") }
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
                        shape = SettingsTokens.ControlShape,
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
                SettingsButton(SettingsAction.Primary, onClick = onDismissRecoveryCodes) { Text("我已保存") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsHomePage(
    pendingSavePaths: () -> Set<String>,
    onNotify: (String) -> Unit,
    currentTheme: ThemeMode,
    onSetThemeMode: (String) -> Unit,
    terminalFontId: String,
    onOpenTerminalFont: () -> Unit,
    notificationSummary: String,
    offlinePushSummary: String,
    offlinePushActive: Boolean,
    localModelSummary: String,
    localModelProgress: Float?,
    relayUrl: String,
    deviceId: String,
    devices: List<RelayDevice>,
    hasCrashLog: Boolean,
    onOpenNotifications: () -> Unit,
    onOpenOfflinePush: () -> Unit,
    onOpenLocalModel: () -> Unit,
    onOpenTotp: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenChatLog: () -> Unit,
    onOpenCrashLog: () -> Unit,
    onCopyValue: (String, String) -> Unit,
    onRequestLogout: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val extras = SidekickThemeExtras.colors
    val terminalFontLabel by produceState(
        initialValue = if (terminalFontId.isBlank()) "系统等宽（默认）" else "自定义字体",
        key1 = terminalFontId,
    ) {
        value = if (terminalFontId.isBlank()) {
            "系统等宽（默认）"
        } else {
            withContext(Dispatchers.IO) {
                TerminalFonts.find(context, terminalFontId)?.displayName ?: "自定义字体"
            }
        }
    }
    val onlineCount = devices.count { it.online }
    val devicesSummary = if (devices.isEmpty()) {
        "暂无已注册设备"
    } else {
        "共 ${devices.size} 台 · $onlineCount 台在线"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp),
    ) {
        item {
            SettingsSectionTitle(title = "外观", isFirst = true)
            SettingsGroupCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SettingsTokens.CardContentPadding),
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { idx, mode ->
                            val icon = when (mode) {
                                ThemeMode.SYSTEM -> Icons.Rounded.SettingsBrightness
                                ThemeMode.DARK -> Icons.Rounded.DarkMode
                                ThemeMode.LIGHT -> Icons.Rounded.LightMode
                            }
                            SegmentedButton(
                                selected = currentTheme == mode,
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onSetThemeMode(mode.key)
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = ThemeMode.entries.size),
                                icon = {
                                    if (currentTheme == mode) {
                                        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                },
                            ) {
                                Text(mode.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                SettingsRowDivider(insetWithIcon = true)
                SettingsNavigationRow(
                    icon = Icons.Rounded.FontDownload,
                    title = "终端字体",
                    subtitle = terminalFontLabel,
                    onClick = onOpenTerminalFont,
                )
            }
        }

        item {
            SettingsSectionTitle(title = "聊天输入")
            SettingsGroupCard { PasteSuggestionSettings() }
        }

        item {
            SettingsSectionTitle(title = "通知与推送")
            SettingsGroupCard {
                SettingsNavigationRow(
                    icon = Icons.Rounded.Notifications,
                    title = "通知与实况提醒",
                    subtitle = notificationSummary,
                    onClick = onOpenNotifications,
                )
                SettingsRowDivider(insetWithIcon = true)
                SettingsNavigationRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "后台离线推送",
                    subtitle = offlinePushSummary,
                    trailingBadge = if (offlinePushActive) "已开启" else null,
                    trailingBadgeColor = extras.success,
                    onClick = onOpenOfflinePush,
                )
            }
        }

        item {
            SettingsSectionTitle(title = "端侧 AI")
            SettingsGroupCard {
                SettingsNavigationRow(
                    icon = Icons.Rounded.Memory,
                    title = "端侧小模型",
                    subtitle = localModelSummary,
                    onClick = onOpenLocalModel,
                )
                if (localModelProgress != null) {
                    LinearProgressIndicator(
                        progress = { localModelProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 50.dp, end = 16.dp, bottom = 12.dp)
                            .height(3.dp),
                    )
                }
            }
        }

        item {
            SettingsSectionTitle(title = "账号与安全")
            SettingsGroupCard {
                SettingsCopyRow(
                    icon = Icons.Rounded.Language,
                    label = "Relay URL",
                    value = relayUrl.ifBlank { "未设置" },
                    canCopy = relayUrl.isNotBlank(),
                    onCopy = { onCopyValue("Relay URL", relayUrl) },
                )
                SettingsRowDivider(insetWithIcon = true)
                SettingsCopyRow(
                    icon = Icons.Rounded.PermDeviceInformation,
                    label = "Device ID",
                    value = deviceId.ifBlank { "未注册" },
                    canCopy = deviceId.isNotBlank(),
                    onCopy = { onCopyValue("Device ID", deviceId) },
                )
                SettingsRowDivider(insetWithIcon = true)
                SettingsNavigationRow(
                    icon = Icons.Rounded.Shield,
                    title = "两步验证 (TOTP)",
                    subtitle = "绑定或重置验证器密钥与恢复码",
                    onClick = onOpenTotp,
                )
                SettingsRowDivider(insetWithIcon = true)
                SettingsNavigationRow(
                    icon = Icons.Rounded.Devices,
                    title = "已注册设备",
                    subtitle = devicesSummary,
                    trailingBadge = if (devices.isNotEmpty()) "${devices.size}" else null,
                    onClick = onOpenDevices,
                )
            }
        }

        item {
            SettingsSectionTitle(title = "诊断")
            SettingsGroupCard {
                SettingsNavigationRow(
                    icon = Icons.Rounded.Info,
                    title = "会话诊断",
                    subtitle = "仅在内存保留最近 120 条收发与显示记录，不含消息正文",
                    onClick = onOpenChatLog,
                )
                if (hasCrashLog) {
                    SettingsRowDivider(insetWithIcon = true)
                    SettingsNavigationRow(
                        icon = Icons.Rounded.BugReport,
                        iconTint = MaterialTheme.colorScheme.error,
                        title = "最近一次崩溃日志",
                        subtitle = "点击查看、复制或清除日志",
                        onClick = onOpenCrashLog,
                    )
                }
            }
        }

        if (AppUpdates.enabled) item { AppUpdateSettings() }
        item { DownloadSettings(pendingSavePaths, onNotify) }
        item {
            Spacer(Modifier.height(24.dp))
            SettingsButton(
                SettingsAction.Destructive,
                onClick = {
                    SidekickHaptics.heavy(view)
                    onRequestLogout()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SettingsTokens.HorizontalMargin),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(SettingsTokens.ButtonIconSize),
                )
                Spacer(Modifier.width(8.dp))
                Text("退出登录", maxLines = 1, softWrap = false)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationSettingsPage(
    notifyTurnCompleted: Boolean,
    notifyApprovals: Boolean,
    notifyErrors: Boolean,
    notifyLiveStatus: Boolean,
    notifyPreview: Boolean,
    notifyTurnSilent: Boolean,
    notifyMinTurnSeconds: Int,
    onUpdateNotificationPrefs: (
        notifyTurnCompleted: Boolean?,
        notifyApprovals: Boolean?,
        notifyErrors: Boolean?,
        notifyLiveStatus: Boolean?,
        notifyPreview: Boolean?,
        notifyTurnSilent: Boolean?,
        notifyMinTurnSeconds: Int?,
    ) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
    ) {
        item {
            SettingsSectionTitle(title = "提醒类型", isFirst = true)
            SettingsGroupCard {
                SettingsSwitchRow(
                    title = "回合完成提醒",
                    subtitle = "Agent 完成一轮回复后推送摘要，支持直接回复",
                    checked = notifyTurnCompleted,
                    onCheckedChange = { onUpdateNotificationPrefs(it, null, null, null, null, null, null) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    title = "审批与提问强提醒",
                    subtitle = "请求权限或选择题时弹出，支持通知栏一键审批",
                    checked = notifyApprovals,
                    onCheckedChange = { onUpdateNotificationPrefs(null, it, null, null, null, null, null) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    title = "异常中断警示",
                    subtitle = "后台会话报错或意外退出时立即通知",
                    checked = notifyErrors,
                    onCheckedChange = { onUpdateNotificationPrefs(null, null, it, null, null, null, null) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    title = "任务实况",
                    subtitle = "显示当前任务，点按优先进入待审批或待回答的会话",
                    checked = notifyLiveStatus,
                    onCheckedChange = { onUpdateNotificationPrefs(null, null, null, it, null, null, null) },
                )
            }
        }

        item {
            SettingsSectionTitle(title = "隐私与免打扰")
            SettingsGroupCard {
                SettingsSwitchRow(
                    title = "通知内显示进度与回复摘要",
                    subtitle = "关闭后隐藏会话标题、任务详情、问题和回复正文",
                    checked = notifyPreview,
                    onCheckedChange = { onUpdateNotificationPrefs(null, null, null, null, it, null, null) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    title = "完成提醒静默",
                    subtitle = "回合完成不响铃不震动，仅审批和异常保持提醒",
                    checked = notifyTurnSilent,
                    onCheckedChange = { onUpdateNotificationPrefs(null, null, null, null, null, it, null) },
                )
                SettingsRowDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "仅耗时达到以下时长才提醒完成",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    val thresholds = remember {
                        listOf(0 to "全部", 10 to "10s+", 30 to "30s+", 60 to "1m+")
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        thresholds.forEachIndexed { idx, (sec, label) ->
                            SegmentedButton(
                                selected = notifyMinTurnSeconds == sec,
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onUpdateNotificationPrefs(null, null, null, null, null, null, sec)
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = thresholds.size),
                                icon = {},
                            ) {
                                Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        item {
            SettingsSectionTitle(title = "系统权限")
            SettingsGroupCard {
                fun openSettings(action: String): Boolean = runCatching {
                    context.startActivity(Intent(action).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }.isSuccess
                if (notifyLiveStatus && Build.VERSION.SDK_INT >= 36) {
                    val scope = rememberCoroutineScope()
                    var allowed by remember { mutableStateOf<Boolean?>(null) }
                    var hint by remember { mutableStateOf("由系统决定是否显示任务胶囊") }
                    LifecycleResumeEffect(context) {
                        val check = scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
                                    val permission = manager.canPostPromotedNotifications()
                                    val current = manager.activeNotifications.firstOrNull {
                                        it.id == RelayForegroundService.FOREGROUND_NOTIF_ID && it.tag == null
                                    }?.notification
                                    permission to when {
                                        !manager.areNotificationsEnabled() -> "请先在系统设置中允许通知"
                                        !permission -> "普通通知已开启，实时更新需系统单独允许"
                                        current == null -> "当前没有连接通知"
                                        current.flags and Notification.FLAG_PROMOTED_ONGOING != 0 -> "系统已将当前任务设为实时更新"
                                        !current.shortCriticalText.isNullOrBlank() -> "已请求实时更新，系统仍按普通通知显示"
                                        else -> "任务运行或等待处理时申请显示"
                                    }
                                }.getOrNull()
                            }
                            allowed = result?.first
                            hint = result?.second ?: "无法读取系统状态，点按查看设置"
                        }
                        onPauseOrDispose { check.cancel() }
                    }
                    SettingsNavigationRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "状态栏实时更新",
                        subtitle = hint,
                        trailingBadge = allowed?.let { if (it) "已允许" else "未允许" },
                        trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = {
                            if (!openSettings(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)) {
                                hint = "系统未提供可打开的实时更新设置，普通通知不受影响"
                            }
                        },
                    )
                    SettingsRowDivider()
                }
                SettingsNavigationRow(
                    icon = Icons.Rounded.Notifications,
                    title = "系统通知设置",
                    subtitle = "管理通知渠道、铃声和锁屏显示",
                    trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                    onClick = {
                        if (!openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)))
                            }
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalModelSettingsPage(
    localLlmEnabled: Boolean,
    localLlmModelId: String,
    localLlmBackend: String,
    localLlmIdleUnloadSec: Int,
    localLlmAutoTitle: Boolean,
    localLlmPauseLowBattery: Boolean,
    localLlmCustomUrls: Map<String, String>,
    localLlmMaxTokens: Int,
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
        maxTokens: Int?,
    ) -> Unit,
    onDownloadLocalModel: (String, String) -> Unit,
    onCancelLocalModelTransfer: () -> Unit,
    onDeleteLocalModel: (String) -> Unit,
    onUnloadLocalModel: () -> Unit,
    onBenchmarkLocalModel: (String) -> Unit,
    onCopyValue: (label: String, value: String) -> Unit,
) {
    val view = LocalView.current
    val extras = SidekickThemeExtras.colors
    val engineReady = dev.ddgrcf.sidekick.core.llm.hasLocalEngine(LocalContext.current)
    var advancedLlmExpanded by rememberSaveable { mutableStateOf(false) }
    var detailModelId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDeleteModelId by rememberSaveable { mutableStateOf<String?>(null) }
    var downloadDialogModelId by rememberSaveable { mutableStateOf<String?>(null) }
    var downloadDialogUrl by rememberSaveable { mutableStateOf("") }

    val installedById = remember(installedLocalModels) {
        installedLocalModels.associateBy { it.spec.id }
    }
    val selectedSpec = LocalModelCatalog.byId(localLlmModelId)
    val selectedInstalled = installedById[selectedSpec.id]

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
    ) {
        item {
            SettingsSectionTitle(title = "总开关", isFirst = true)
            SettingsGroupCard {
                if (!engineReady) EngineInstaller()
                SettingsSwitchRow(
                    title = "启用端侧摘要与智能标题",
                    enabled = engineReady,
                    subtitle = "完全离线运行，不消耗工作站上下文与任何 API 额度",
                    checked = localLlmEnabled && engineReady,
                    onCheckedChange = { enabled ->
                        onUpdateLocalLlmPrefs(enabled, null, null, null, null, null, null, null, null)
                    },
                )
                SettingsRowDivider()
                EngineDiagnostics(onCopyValue)
            }
        }

        if ((localLlmEnabled && engineReady) || localModelTransfer.active) {
            if (localModelTransfer.active) {
                item {
                    val pct = (localModelTransfer.progress * 100f).toInt().coerceIn(0, 100)
                    SettingsSectionTitle(title = "下载进度")
                    SettingsGroupCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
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
                                SettingsButton(
                                    SettingsAction.Quiet,
                                    onClick = onCancelLocalModelTransfer,
                                ) {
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
                }
            } else if (!localModelTransfer.error.isNullOrBlank()) {
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        ErrorBanner(localModelTransfer.error)
                    }
                }
            }

            item {
                SettingsSectionTitle(title = "选择端侧模型")
                SettingsGroupCard {
                    LocalModelCatalog.specs.forEachIndexed { idx, spec ->
                        val itemInstalled = installedById[spec.id]
                        val isCurrent = spec.id == selectedSpec.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !localModelTransfer.active) {
                                    SidekickHaptics.tick(view)
                                    onUpdateLocalLlmPrefs(null, spec.id, null, null, null, null, null, null, null)
                                }
                                .defaultMinSize(minHeight = 60.dp)
                                .padding(start = 8.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = isCurrent,
                                onClick = if (localModelTransfer.active) {
                                    null
                                } else {
                                    {
                                        SidekickHaptics.tick(view)
                                        onUpdateLocalLlmPrefs(null, spec.id, null, null, null, null, null, null, null)
                                    }
                                },
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = spec.displayName,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (itemInstalled != null) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "已下载",
                                            tint = extras.success,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = buildString {
                                        append(
                                            if (itemInstalled != null) {
                                                "已下载 · ${formatModelBytes(itemInstalled.sizeBytes)}"
                                            } else {
                                                "未下载 · 约 ${formatModelBytes(spec.approxSizeBytes)}"
                                            },
                                        )
                                        if (spec.architecture.isNotBlank()) {
                                            append(" · ").append(spec.architecture)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { detailModelId = spec.id }) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = "查看 ${spec.displayName} 详情",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (idx < LocalModelCatalog.specs.lastIndex) {
                            SettingsRowDivider(insetWithIcon = true)
                        }
                    }

                    SettingsRowDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(SettingsTokens.CardContentPadding),
                        horizontalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selectedInstalled == null) {
                            SettingsButton(
                                SettingsAction.Primary,
                                onClick = {
                                    downloadDialogModelId = selectedSpec.id
                                    downloadDialogUrl = localLlmCustomUrls[selectedSpec.id].orEmpty()
                                        .ifBlank { selectedSpec.defaultDownloadUrl }
                                },
                                enabled = !localModelTransfer.active,
                                modifier = Modifier
                                    .weight(1f),
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("下载模型", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            SettingsButton(
                                SettingsAction.Secondary,
                                onClick = { onBenchmarkLocalModel(selectedSpec.id) },
                                enabled = !localLlmBenchmark.running,
                                modifier = Modifier
                                    .weight(1f),
                            ) {
                                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (localLlmBenchmark.running) "测速中…" else "本地测速",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            SettingsButton(
                                SettingsAction.Secondary,
                                onClick = { detailModelId = selectedSpec.id },
                                modifier = Modifier
                                    .weight(1f),
                            ) {
                                Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("详情管理", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            val showRuntimeCard = localLlmEngineStatus.loadedModelId.isNotBlank() ||
                localLlmEngineStatus.loading ||
                !localLlmEngineStatus.lastGpuError.isNullOrBlank() ||
                localLlmBenchmark.running ||
                localLlmBenchmark.charsPerSec > 0f ||
                !localLlmBenchmark.error.isNullOrBlank()

            if (showRuntimeCard) {
                item {
                    SettingsSectionTitle(title = "运行状态")
                    SettingsGroupCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                                val ctxBadge = if (localLlmEngineStatus.activeMaxTokens > 0) {
                                                    " · ${localLlmEngineStatus.activeMaxTokens / 1024}K"
                                                } else {
                                                    ""
                                                }
                                                "当前常驻：${LocalModelCatalog.byId(localLlmEngineStatus.loadedModelId).displayName} (${localLlmEngineStatus.backendUsed.uppercase()}$ctxBadge)"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                    if (!localLlmEngineStatus.loading) {
                                        SettingsButton(
                                            SettingsAction.Secondary,
                                            onClick = onUnloadLocalModel,
                                        ) {
                                            Text("释放内存", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                            if (!localLlmEngineStatus.lastGpuError.isNullOrBlank()) {
                                Text(
                                    text = "GPU 说明：${localLlmEngineStatus.lastGpuError}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            if (localLlmBenchmark.running || localLlmBenchmark.charsPerSec > 0f || !localLlmBenchmark.error.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (localLlmBenchmark.running) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                        Text("正在运行本地测速…", style = MaterialTheme.typography.bodySmall)
                                    } else if (!localLlmBenchmark.error.isNullOrBlank()) {
                                        Text(
                                            text = "测速失败：${localLlmBenchmark.error}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    } else {
                                        Text(
                                            text = "${localLlmBenchmark.backendUsed.uppercase()} · 加载 ${localLlmBenchmark.loadMs}ms · 首字 ${localLlmBenchmark.ttftMs}ms · ${String.format(Locale.US, "%.1f", localLlmBenchmark.charsPerSec)} 字/s",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (!localLlmBenchmark.gpuFallbackReason.isNullOrBlank() && localLlmBenchmark.error.isNullOrBlank()) {
                                    Text(
                                        text = "自动模式已回退 CPU：${localLlmBenchmark.gpuFallbackReason}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                val backendSummary = LocalBackendPreference.fromKey(localLlmBackend).label
                val normalizedCtx = LocalModelCatalog.normalizeRequestedMaxTokens(localLlmMaxTokens)
                val contextSummary = LocalModelCatalog.CONTEXT_LENGTH_OPTIONS
                    .firstOrNull { it.first == normalizedCtx }?.second ?: "自动"
                val idleSummary = when (localLlmIdleUnloadSec) {
                    0 -> "用完即卸"
                    60 -> "闲置 1 分钟释放"
                    300 -> "闲置 5 分钟释放"
                    else -> "闲置 ${localLlmIdleUnloadSec / 60} 分钟释放"
                }
                SettingsSectionTitle(title = "高级与功耗")
                SettingsGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                SidekickHaptics.tick(view)
                                advancedLlmExpanded = !advancedLlmExpanded
                            }
                            .defaultMinSize(minHeight = 60.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text("高级与功耗设置", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "$backendSummary · 上下文 $contextSummary · $idleSummary",
                                style = MaterialTheme.typography.bodySmall,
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
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsRowDivider()
                            SettingsSwitchRow(
                                title = "自动更新标题和概要",
                                subtitle = "收到有效回复后一次生成标题和概要，有新进展时增量更新",
                                checked = localLlmAutoTitle,
                                onCheckedChange = { auto ->
                                    onUpdateLocalLlmPrefs(null, null, null, null, auto, null, null, null, null)
                                },
                            )
                            SettingsRowDivider()
                            SettingsSwitchRow(
                                title = "低电量暂停后台自动推理",
                                subtitle = "未充电且电量低于 20% 时暂停自动更新",
                                checked = localLlmPauseLowBattery,
                                onCheckedChange = { pause ->
                                    onUpdateLocalLlmPrefs(null, null, null, null, null, pause, null, null, null)
                                },
                            )
                            SettingsRowDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("推理后端偏好", style = MaterialTheme.typography.bodyLarge)
                                val backendOpts = LocalBackendPreference.entries
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    backendOpts.forEachIndexed { idx, pref ->
                                        SegmentedButton(
                                            selected = localLlmBackend.equals(pref.key, ignoreCase = true),
                                            onClick = {
                                                SidekickHaptics.tick(view)
                                                onUpdateLocalLlmPrefs(null, null, pref.key, null, null, null, null, null, null)
                                            },
                                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = backendOpts.size),
                                            icon = {},
                                        ) {
                                            Text(pref.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                val backendExplain = when (LocalBackendPreference.fromKey(localLlmBackend)) {
                                    LocalBackendPreference.AUTO -> "自动：优先 GPU，异常时回退 CPU"
                                    LocalBackendPreference.GPU -> "GPU：仅用 GPU，失败不回退"
                                    LocalBackendPreference.CPU -> "CPU：多线程推理，稳定性高"
                                }
                                Text(
                                    text = backendExplain,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            SettingsRowDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("上下文长度", style = MaterialTheme.typography.bodyLarge)
                                val ctxOptions = LocalModelCatalog.CONTEXT_LENGTH_OPTIONS
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    ctxOptions.forEachIndexed { idx, (tokens, label) ->
                                        SegmentedButton(
                                            selected = normalizedCtx == tokens,
                                            onClick = {
                                                SidekickHaptics.tick(view)
                                                onUpdateLocalLlmPrefs(null, null, null, null, null, null, null, null, tokens)
                                            },
                                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = ctxOptions.size),
                                            icon = {},
                                        ) {
                                            Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                val ctxExplain = when (normalizedCtx) {
                                    2048 -> "2K：低内存占用、响应更快"
                                    4096 -> "4K：均衡推荐，适配全部模型"
                                    8192 -> "8K：更大摘要容量，不支持时自动回退 4K"
                                    else -> "自动：跟随模型默认（${selectedSpec.defaultMaxTokens} tokens）"
                                }
                                Text(
                                    text = ctxExplain,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            SettingsRowDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("模型内存自动释放（闲置卸载）", style = MaterialTheme.typography.bodyLarge)
                                val idleOptions = remember {
                                    listOf(60 to "1 分钟", 120 to "2 分钟", 300 to "5 分钟", 0 to "用完即卸")
                                }
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    idleOptions.forEachIndexed { idx, (sec, label) ->
                                        SegmentedButton(
                                            selected = localLlmIdleUnloadSec == sec,
                                            onClick = {
                                                SidekickHaptics.tick(view)
                                                onUpdateLocalLlmPrefs(null, null, null, sec, null, null, null, null, null)
                                            },
                                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = idleOptions.size),
                                            icon = {},
                                        ) {
                                            Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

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
                        tint = if (installed != null) extras.success else MaterialTheme.colorScheme.primary,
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
                        shape = SettingsTokens.ControlShape,
                        border = BorderStroke(0.5.dp, extras.hairline),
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
                            val effectiveCtx = LocalModelCatalog.resolveEffectiveMaxTokens(
                                spec = spec,
                                requestedMaxTokens = localLlmMaxTokens,
                                modelFileName = installed?.file?.name ?: spec.filename,
                            )
                            val ctxValue = if (localLlmMaxTokens > 0 && effectiveCtx != spec.defaultMaxTokens) {
                                "${spec.defaultMaxTokens} tokens（当前上限 $effectiveCtx）"
                            } else {
                                "${spec.defaultMaxTokens} tokens"
                            }
                            ModelDetailRow("最大上下文", ctxValue, mono = true)
                            if (spec.preferCpuInAuto) {
                                ModelDetailRow("自动后端策略", "优先 CPU（避免 8GB 设备显存溢出）")
                            }
                            if (spec.repoSlug.isNotBlank()) {
                                ModelDetailRow(
                                    label = "来源仓库",
                                    value = spec.repoSlug,
                                    mono = true,
                                    onCopy = { onCopyValue("模型仓库", spec.repoSlug) },
                                )
                            }
                            ModelDetailRow(
                                label = "模型文件",
                                value = if (installed != null) {
                                    "${installed.file.name} (${formatModelBytes(installed.sizeBytes)})"
                                } else {
                                    "${spec.filename} (约 ${formatModelBytes(spec.approxSizeBytes)})"
                                },
                                mono = true,
                            )
                            val storeLocation = installed?.file?.absolutePath
                                ?: modelsDirPath.takeIf { it.isNotBlank() }?.let { "$it/${spec.filename}" }.orEmpty()
                            if (storeLocation.isNotBlank()) {
                                ModelDetailRow(
                                    label = "本地路径",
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
                    SettingsButton(
                        SettingsAction.Primary,
                        onClick = {
                            detailModelId = null
                            downloadDialogModelId = spec.id
                            downloadDialogUrl = localLlmCustomUrls[spec.id].orEmpty()
                                .ifBlank { spec.defaultDownloadUrl }
                        },
                        enabled = !localModelTransfer.active,
                        modifier = Modifier
                            .fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("下载模型", maxLines = 1, softWrap = false)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isLoaded) {
                            SettingsButton(
                                SettingsAction.Secondary,
                                onClick = onUnloadLocalModel,
                            ) {
                                Text("释放内存", maxLines = 1, softWrap = false)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        SettingsButton(
                            SettingsAction.Destructive,
                            onClick = { confirmDeleteModelId = spec.id },
                            enabled = !localModelTransfer.active,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("删除模型", maxLines = 1, softWrap = false)
                        }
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
                SettingsButton(
                    SettingsAction.Destructive,
                    onClick = {
                        confirmDeleteModelId = null
                        detailModelId = null
                        onDeleteLocalModel(targetId)
                    },
                ) {
                    Text("确认删除")
                }
            },
            dismissButton = {
                SettingsButton(SettingsAction.Quiet, onClick = { confirmDeleteModelId = null }) { Text("取消") }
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
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !usingMirror,
                            onClick = {
                                SidekickHaptics.tick(view)
                                downloadDialogUrl = spec.defaultDownloadUrl
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = {},
                        ) {
                            Text("官方源", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        SegmentedButton(
                            selected = usingMirror,
                            onClick = {
                                SidekickHaptics.tick(view)
                                downloadDialogUrl = spec.mirrorDownloadUrl()
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = {},
                        ) {
                            Text("HF-Mirror", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedTextField(
                        value = downloadDialogUrl,
                        onValueChange = { downloadDialogUrl = it },
                        label = { Text("模型 .litertlm 下载地址") },
                        singleLine = false,
                        maxLines = 3,
                        shape = SettingsTokens.ControlShape,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                SettingsButton(
                    SettingsAction.Primary,
                    onClick = {
                        val url = downloadDialogUrl.trim()
                        downloadDialogModelId = null
                        onUpdateLocalLlmPrefs(null, targetModelId, null, null, null, null, targetModelId, url, null)
                        onDownloadLocalModel(targetModelId, url)
                    },
                    enabled = downloadDialogUrl.isNotBlank(),
                ) {
                    Text("开始下载")
                }
            },
            dismissButton = {
                SettingsButton(SettingsAction.Quiet, onClick = { downloadDialogModelId = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DevicesSettingsPage(
    devices: List<RelayDevice>,
    selfDeviceId: String,
    onRevokeRequest: (RelayDevice) -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val sorted = remember(devices) {
        devices.sortedWith(compareByDescending<RelayDevice> { it.online }.thenBy { it.name.lowercase() })
    }

    if (sorted.isEmpty()) {
        EmptyStateView(
            icon = Icons.Rounded.Devices,
            title = "暂无已注册设备",
            subtitle = "配对工作站或登录新手机后，设备指纹会显示在这里。",
        )
        return
    }

    val onlineCount = sorted.count { it.online }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
    ) {
        item {
            SettingsSectionTitle(
                title = "设备列表",
                trailing = "$onlineCount/${sorted.size} 在线",
                isFirst = true,
            )
            SettingsGroupCard {
                sorted.forEachIndexed { idx, dev ->
                    val isBridge = dev.kind.equals("bridge", ignoreCase = true)
                    val isSelf = selfDeviceId.isNotBlank() && dev.id == selfDeviceId
                    val mutedVariant = MaterialTheme.colorScheme.onSurfaceVariant
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 64.dp)
                            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isBridge) Icons.Rounded.Computer else Icons.Rounded.Smartphone,
                            contentDescription = null,
                            tint = if (dev.online) MaterialTheme.colorScheme.primary else mutedVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(SettingsTokens.LeadingIconSize),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = dev.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (dev.online) MaterialTheme.colorScheme.onSurface else mutedVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (dev.online) {
                                        extras.successContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                ) {
                                    Text(
                                        text = buildString {
                                            append(dev.kind)
                                            if (isSelf) append(" · 本机")
                                            if (!dev.online) append(" · 离线")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (dev.online) extras.onSuccessContainer else mutedVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = "指纹 ${SecretStore.fingerprintFromBase64(dev.pubkey)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = mutedVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onRevokeRequest(dev) }) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "吊销 ${dev.name}",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (idx < sorted.lastIndex) {
                        SettingsRowDivider(insetWithIcon = true)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TotpSetupSheet(
    otpauthUri: String?,
    onDismiss: () -> Unit,
    onEnrollTotp: () -> Unit,
    onConfirmTotp: (String) -> Unit,
) {
    var totpCode by rememberSaveable { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "两步验证 (TOTP)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            Text(
                text = "保护账号免受未授权 OAuth 登录，重新绑定会生成新密钥与一次性恢复码。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (otpauthUri == null) {
                SettingsButton(
                    SettingsAction.Secondary,
                    onClick = onEnrollTotp,
                    modifier = Modifier
                        .fillMaxWidth(),
                ) {
                    Text("绑定 / 重置", maxLines = 1, softWrap = false)
                }
            } else {
                val bmp by produceState<Bitmap?>(initialValue = null, otpauthUri) {
                    value = withContext(Dispatchers.IO) { renderQrBitmap(otpauthUri) }
                }
                if (bmp != null) {
                    Surface(
                        color = Color.White,
                        shape = SettingsTokens.ControlShape,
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
                    shape = SettingsTokens.ControlShape,
                    modifier = Modifier.fillMaxWidth(),
                )
                SettingsButton(
                    SettingsAction.Primary,
                    onClick = {
                        val submitted = totpCode
                        totpCode = ""
                        onConfirmTotp(submitted)
                    },
                    enabled = totpCode.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth(),
                ) {
                    Text("确认激活", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiagnosticLogSheet(
    title: String,
    log: String,
    crash: Boolean = false,
    hasEntries: Boolean = true,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (crash) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                color = extras.codeBg,
                shape = SettingsTokens.ControlShape,
                border = BorderStroke(0.5.dp, extras.codeBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
            ) {
                Text(
                    text = if (crash) log.lines().take(40).joinToString("\n") else log,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = extras.codeText,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsButton(
                    SettingsAction.Secondary,
                    onClick = onCopy,
                    enabled = hasEntries,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("复制", maxLines = 1, softWrap = false)
                }
                SettingsButton(
                    SettingsAction.Destructive,
                    onClick = onClear,
                    enabled = hasEntries,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("清除", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private fun buildNotificationSummary(
    notifyTurnCompleted: Boolean,
    notifyApprovals: Boolean,
    notifyErrors: Boolean,
    notifyLiveStatus: Boolean,
    notifyMinTurnSeconds: Int,
): String {
    val active = buildList {
        if (notifyApprovals) add("审批强提醒")
        if (notifyTurnCompleted) add("回合提醒")
        if (notifyErrors) add("异常警示")
        if (notifyLiveStatus) add("任务实况")
    }
    if (active.isEmpty()) return "已全部关闭"
    val threshold = when (notifyMinTurnSeconds) {
        10 -> "10s+"
        30 -> "30s+"
        60 -> "1m+"
        else -> null
    }
    return buildList {
        addAll(active.take(3))
        if (threshold != null && notifyTurnCompleted) add(threshold)
    }.joinToString(" · ")
}

private fun buildLocalModelSummary(
    enabled: Boolean,
    modelId: String,
    backendKey: String,
    installedModels: List<InstalledLocalModel>,
    transfer: ModelTransferState,
): String {
    if (transfer.active) {
        val pct = (transfer.progress * 100f).toInt().coerceIn(0, 100)
        return "正在下载模型 · $pct%"
    }
    if (!enabled) return "未启用 · 完全离线运行"
    val spec = LocalModelCatalog.byId(modelId)
    val installed = installedModels.any { it.spec.id == spec.id }
    val backend = LocalBackendPreference.fromKey(backendKey).label
    return if (installed) {
        "${spec.displayName} · $backend"
    } else {
        "${spec.displayName} · 未下载"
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
                modifier = Modifier.size(48.dp),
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
