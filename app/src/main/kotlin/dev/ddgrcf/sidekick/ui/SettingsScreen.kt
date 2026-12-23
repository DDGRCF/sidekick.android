package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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

private enum class SettingsPage(private val titleId: Int) {
    HOME(R.string.docklet_settings),
    NOTIFICATIONS(R.string.docklet_notifications_and_live_alerts),
    OFFLINE_PUSH(R.string.docklet_background_offline_push),
    LOCAL_MODEL(R.string.docklet_on_device_model),
    DEVICES(R.string.docklet_registered_devices),
    TERMINAL_FONT(R.string.docklet_terminal_font);

    val title: String get() = tr(titleId)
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
        onImportLocalModel = vm::importLocalModel,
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
    onImportLocalModel: (String, Uri) -> Unit = { _, _ -> },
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
        scope.launch { snackbarHostState.showSnackbar(tr(R.string.docklet_copied_3, label)) }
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
                                contentDescription = if (currentPage == SettingsPage.HOME) tr(R.string.docklet_back) else tr(R.string.docklet_back_to_settings),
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
                    localModelProgress = localModelTransfer.takeIf { it.active },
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
                        if (log.isBlank()) scope.launch { snackbarHostState.showSnackbar(tr(R.string.docklet_no_session_diagnostics_yet)) }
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
                    onImportLocalModel = onImportLocalModel,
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
            title = tr(R.string.docklet_session_diagnostics),
            log = log,
            onDismiss = { chatLog = null },
            onCopy = { copyWithToast(tr(R.string.docklet_session_diagnostics), log) },
            onClear = {
                ChatTrace.clear()
                chatLog = null
            },
        )
    }
    if (showCrashLogSheet && crashLog.isNotBlank()) {
        DiagnosticLogSheet(
            title = tr(R.string.docklet_latest_crash_log),
            log = crashLog,
            crash = true,
            onDismiss = { showCrashLogSheet = false },
            onCopy = { copyWithToast(tr(R.string.docklet_crash_log), crashLog) },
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
            title = { Text(tr(R.string.docklet_revoke_device)) },
            text = { Text(tr(R.string.docklet_revoke_this_device_will_disconnect_immediately, target.name)) },
            confirmButton = {
                SettingsButton(
                    SettingsAction.Destructive,
                    onClick = {
                        deviceToRevoke = null
                        onRevokeDevice(target.id)
                    },
                ) {
                    Text(tr(R.string.docklet_confirm_revocation))
                }
            },
            dismissButton = {
                SettingsButton(SettingsAction.Quiet, onClick = { deviceToRevoke = null }) { Text(tr(R.string.docklet_cancel)) }
            },
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(tr(R.string.docklet_sign_out)) },
            text = { Text(tr(R.string.docklet_signing_out_clears_local_access_tokens)) },
            confirmButton = {
                SettingsButton(
                    SettingsAction.Destructive,
                    onClick = {
                        confirmLogout = false
                        onLogout()
                    },
                ) {
                    Text(tr(R.string.docklet_sign_out_2))
                }
            },
            dismissButton = {
                SettingsButton(SettingsAction.Quiet, onClick = { confirmLogout = false }) { Text(tr(R.string.docklet_cancel)) }
            },
        )
    }

    if (recoveryCodes.isNotEmpty()) {
        val extras = SidekickThemeExtras.colors
        AlertDialog(
            onDismissRequest = onDismissRecoveryCodes,
            title = { Text(tr(R.string.docklet_one_time_recovery_codes)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr(R.string.docklet_shown_only_once_store_them_safely), color = MaterialTheme.colorScheme.error)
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
                SettingsButton(SettingsAction.Primary, onClick = onDismissRecoveryCodes) { Text(tr(R.string.docklet_i_have_saved_them)) }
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
    localModelProgress: ModelTransferState?,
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
        initialValue = if (terminalFontId.isBlank()) tr(R.string.docklet_system_monospace_default) else tr(R.string.docklet_custom_font),
        key1 = terminalFontId,
    ) {
        value = if (terminalFontId.isBlank()) {
            tr(R.string.docklet_system_monospace_default)
        } else {
            withContext(Dispatchers.IO) {
                TerminalFonts.find(context, terminalFontId)?.displayName ?: tr(R.string.docklet_custom_font)
            }
        }
    }
    val onlineCount = devices.count { it.online }
    val devicesSummary = if (devices.isEmpty()) {
        tr(R.string.docklet_no_registered_devices)
    } else {
        quantity(R.plurals.docklet_devices_online, devices.size, onlineCount)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp),
    ) {
        item {
            SettingsSectionTitle(title = tr(R.string.docklet_appearance), isFirst = true)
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
                if (Build.VERSION.SDK_INT >= 33) {
                    val manager = context.getSystemService(android.app.LocaleManager::class.java)
                    if (manager != null) {
                        val selected = manager.applicationLocales.takeUnless { it.isEmpty }?.get(0)?.language
                        val choices = listOf(null to tr(R.string.docklet_follow_system), "zh" to "简体中文", "en" to "English")
                        Column(Modifier.padding(SettingsTokens.CardContentPadding)) {
                            Text(tr(R.string.docklet_language), style = MaterialTheme.typography.titleSmall)
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                choices.forEachIndexed { index, (language, label) ->
                                    SegmentedButton(
                                        selected = selected == language,
                                        onClick = {
                                            manager.applicationLocales = android.os.LocaleList.forLanguageTags(
                                                when (language) {
                                                    "zh" -> "zh-Hans"
                                                    "en" -> "en"
                                                    else -> ""
                                                },
                                            )
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                                        icon = {},
                                    ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                }
                            }
                        }
                        SettingsRowDivider(insetWithIcon = true)
                    }
                }
                SettingsNavigationRow(
                    icon = Icons.Rounded.FontDownload,
                    title = tr(R.string.docklet_terminal_font),
                    subtitle = terminalFontLabel,
                    onClick = onOpenTerminalFont,
                )
            }
        }

        item {
            SettingsSectionTitle(title = tr(R.string.docklet_chat_input))
            SettingsGroupCard { PasteSuggestionSettings() }
        }

        item {
            SettingsSectionTitle(title = tr(R.string.docklet_notifications_and_push))
            SettingsGroupCard {
                SettingsNavigationRow(
                    icon = Icons.Rounded.Notifications,
                    title = tr(R.string.docklet_notifications_and_live_alerts),
                    subtitle = notificationSummary,
                    onClick = onOpenNotifications,
                )
                SettingsRowDivider(insetWithIcon = true)
                SettingsNavigationRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = tr(R.string.docklet_background_offline_push),
                    subtitle = offlinePushSummary,
                    trailingBadge = if (offlinePushActive) tr(R.string.docklet_on) else null,
                    trailingBadgeColor = extras.success,
                    onClick = onOpenOfflinePush,
                )
            }
        }

        item {
            SettingsSectionTitle(title = tr(R.string.docklet_on_device_ai))
            SettingsGroupCard {
                SettingsNavigationRow(
                    icon = Icons.Rounded.Memory,
                    title = tr(R.string.docklet_on_device_model),
                    subtitle = localModelSummary,
                    onClick = onOpenLocalModel,
                )
                if (localModelProgress != null) {
                    TransferProgressBar(localModelProgress.transferredBytes, localModelProgress.totalBytes,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 50.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
            }
        }

        item {
            SettingsSectionTitle(title = tr(R.string.docklet_account_and_security))
            SettingsGroupCard {
                SettingsCopyRow(
                    icon = Icons.Rounded.Language,
                    label = "Relay URL",
                    value = relayUrl.ifBlank { tr(R.string.docklet_not_set) },
                    canCopy = relayUrl.isNotBlank(),
                    onCopy = { onCopyValue("Relay URL", relayUrl) },
                )
                SettingsRowDivider(insetWithIcon = true)
                SettingsCopyRow(
                    icon = Icons.Rounded.PermDeviceInformation,
                    label = "Device ID",
                    value = deviceId.ifBlank { tr(R.string.docklet_not_registered) },
                    canCopy = deviceId.isNotBlank(),
                    onCopy = { onCopyValue("Device ID", deviceId) },
                )
                SettingsRowDivider(insetWithIcon = true)
                SettingsNavigationRow(
                    icon = Icons.Rounded.Shield,
                    title = tr(R.string.docklet_two_step_verification_totp),
                    subtitle = tr(R.string.docklet_set_up_or_reset_authenticator_keys),
                    onClick = onOpenTotp,
                )
                SettingsRowDivider(insetWithIcon = true)
                SettingsNavigationRow(
                    icon = Icons.Rounded.Devices,
                    title = tr(R.string.docklet_registered_devices),
                    subtitle = devicesSummary,
                    trailingBadge = if (devices.isNotEmpty()) "${devices.size}" else null,
                    onClick = onOpenDevices,
                )
            }
        }

        item {
            SettingsSectionTitle(title = tr(R.string.docklet_diagnostics))
            SettingsGroupCard {
                SettingsNavigationRow(
                    icon = Icons.Rounded.Info,
                    title = tr(R.string.docklet_session_diagnostics),
                    subtitle = tr(R.string.docklet_keeps_the_latest_120_send_receive),
                    onClick = onOpenChatLog,
                )
                if (hasCrashLog) {
                    SettingsRowDivider(insetWithIcon = true)
                    SettingsNavigationRow(
                        icon = Icons.Rounded.BugReport,
                        iconTint = MaterialTheme.colorScheme.error,
                        title = tr(R.string.docklet_latest_crash_log),
                        subtitle = tr(R.string.docklet_tap_to_view_copy_or_clear),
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
                Text(tr(R.string.docklet_sign_out_2), maxLines = 1, softWrap = false)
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
            SettingsSectionTitle(title = tr(R.string.docklet_alert_types), isFirst = true)
            SettingsGroupCard {
                SettingsSwitchRow(
                    title = tr(R.string.docklet_turn_completion_alerts),
                    subtitle = tr(R.string.docklet_send_a_summary_when_an_agent),
                    checked = notifyTurnCompleted,
                    onCheckedChange = { onUpdateNotificationPrefs(it, null, null, null, null, null, null) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    title = tr(R.string.docklet_high_priority_approval_and_question_alerts),
                    subtitle = tr(R.string.docklet_show_alerts_for_permission_requests_or),
                    checked = notifyApprovals,
                    onCheckedChange = { onUpdateNotificationPrefs(null, it, null, null, null, null, null) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    title = tr(R.string.docklet_error_and_interruption_alerts),
                    subtitle = tr(R.string.docklet_notify_immediately_when_a_background_session),
                    checked = notifyErrors,
                    onCheckedChange = { onUpdateNotificationPrefs(null, null, it, null, null, null, null) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    title = tr(R.string.docklet_live_task_status),
                    subtitle = tr(R.string.docklet_show_the_current_task_tap_to),
                    checked = notifyLiveStatus,
                    onCheckedChange = { onUpdateNotificationPrefs(null, null, null, it, null, null, null) },
                )
            }
        }

        item {
            SettingsSectionTitle(title = tr(R.string.docklet_privacy_and_quiet_mode))
            SettingsGroupCard {
                SettingsSwitchRow(
                    title = tr(R.string.docklet_show_progress_and_reply_summaries_in),
                    subtitle = tr(R.string.docklet_when_disabled_hide_session_titles_task),
                    checked = notifyPreview,
                    onCheckedChange = { onUpdateNotificationPrefs(null, null, null, null, it, null, null) },
                )
                SettingsRowDivider()
                SettingsSwitchRow(
                    title = tr(R.string.docklet_silent_completion_alerts),
                    subtitle = tr(R.string.docklet_turn_completion_makes_no_sound_or),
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
                        text = tr(R.string.docklet_only_notify_on_completion_after_this),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    val thresholds = remember {
                        listOf(0 to tr(R.string.docklet_all), 10 to "10s+", 30 to "30s+", 60 to "1m+")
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
            SettingsSectionTitle(title = tr(R.string.docklet_system_permissions))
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
                    var hint by remember { mutableStateOf(tr(R.string.docklet_the_system_decides_whether_to_display)) }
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
                                        !manager.areNotificationsEnabled() -> tr(R.string.docklet_allow_notifications_in_system_settings_first)
                                        !permission -> tr(R.string.docklet_standard_notifications_are_enabled_live_updates)
                                        current == null -> tr(R.string.docklet_no_connection_notification_currently)
                                        current.flags and Notification.FLAG_PROMOTED_ONGOING != 0 -> tr(R.string.docklet_the_system_has_set_the_current)
                                        !current.shortCriticalText.isNullOrBlank() -> tr(R.string.docklet_live_update_requested_the_system_is)
                                        else -> tr(R.string.docklet_request_display_when_a_task_is)
                                    }
                                }.getOrNull()
                            }
                            allowed = result?.first
                            hint = result?.second ?: tr(R.string.docklet_unable_to_read_system_status_tap)
                        }
                        onPauseOrDispose { check.cancel() }
                    }
                    SettingsNavigationRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = tr(R.string.docklet_status_bar_live_updates),
                        subtitle = hint,
                        trailingBadge = allowed?.let { if (it) tr(R.string.docklet_allowed) else tr(R.string.docklet_not_allowed) },
                        trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                        onClick = {
                            if (!openSettings(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)) {
                                hint = tr(R.string.docklet_the_system_provides_no_live_update)
                            }
                        },
                    )
                    SettingsRowDivider()
                }
                SettingsNavigationRow(
                    icon = Icons.Rounded.Notifications,
                    title = tr(R.string.docklet_system_notification_settings),
                    subtitle = tr(R.string.docklet_manage_notification_channels_sounds_and_lock),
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
    onImportLocalModel: (String, Uri) -> Unit,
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

    val pickerContext = LocalContext.current
    var importId by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = importId
        importId = null
        if (uri != null && id != null) onImportLocalModel(id, uri)
    }
    fun pickModel(id: String) {
        importId = id
        detailModelId = null
        try {
            picker.launch(arrayOf("*/*"))
        } catch (_: android.content.ActivityNotFoundException) {
            importId = null
            android.widget.Toast.makeText(pickerContext, tr(R.string.docklet_enable_the_system_file_manager_first), android.widget.Toast.LENGTH_LONG).show()
        }
    }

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
            SettingsSectionTitle(title = tr(R.string.docklet_master_switch), isFirst = true)
            SettingsGroupCard {
                if (!engineReady) EngineInstaller()
                SettingsSwitchRow(
                    title = tr(R.string.docklet_enable_on_device_summaries_and_smart),
                    enabled = engineReady,
                    subtitle = tr(R.string.docklet_runs_entirely_offline_without_using_workstation),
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
            item {
                SettingsSectionTitle(title = tr(R.string.docklet_choose_on_device_model))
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
                                            contentDescription = tr(R.string.docklet_downloaded),
                                            tint = extras.success,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = buildString {
                                        append(
                                            if (itemInstalled != null) {
                                                tr(R.string.docklet_downloaded_2, formatModelBytes(itemInstalled.sizeBytes))
                                            } else {
                                                tr(R.string.docklet_not_downloaded_about, formatModelBytes(spec.approxSizeBytes))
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
                                    contentDescription = tr(R.string.docklet_view_details, spec.displayName),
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

                    if (localModelTransfer.active) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(localModelTransfer.sourceLabel, Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall)
                                SettingsButton(SettingsAction.Quiet, onClick = onCancelLocalModelTransfer) {
                                    Text(tr(R.string.docklet_cancel))
                                }
                            }
                            TransferProgressDetail(localModelTransfer.transferredBytes, localModelTransfer.totalBytes)
                        }
                    } else if (!localModelTransfer.error.isNullOrBlank()) {
                        Box(Modifier.padding(12.dp)) { ErrorBanner(localModelTransfer.error) }
                    }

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
                                Text(tr(R.string.docklet_download_model), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            SettingsButton(SettingsAction.Secondary, onClick = { pickModel(selectedSpec.id) },
                                enabled = !localModelTransfer.active, modifier = Modifier.weight(1f)) {
                                Text(tr(R.string.docklet_import_model), maxLines = 1, softWrap = false)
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
                                    text = if (localLlmBenchmark.running) tr(R.string.docklet_testing_speed) else tr(R.string.docklet_local_speed_test),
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
                                Text(tr(R.string.docklet_manage_details), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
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
                    SettingsSectionTitle(title = tr(R.string.docklet_runtime_status))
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
                                                tr(R.string.docklet_loading_on_device_model_2)
                                            } else {
                                                val ctxBadge = if (localLlmEngineStatus.activeMaxTokens > 0) {
                                                    " · ${localLlmEngineStatus.activeMaxTokens / 1024}K"
                                                } else {
                                                    ""
                                                }
                                                tr(R.string.docklet_currently_loaded, LocalModelCatalog.byId(localLlmEngineStatus.loadedModelId).displayName, localLlmEngineStatus.backendUsed.uppercase(), ctxBadge)
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                    if (!localLlmEngineStatus.loading) {
                                        SettingsButton(
                                            SettingsAction.Secondary,
                                            onClick = onUnloadLocalModel,
                                        ) {
                                            Text(tr(R.string.docklet_free_memory), maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                            if (!localLlmEngineStatus.lastGpuError.isNullOrBlank()) {
                                Text(
                                    text = tr(R.string.docklet_gpu_details, localLlmEngineStatus.lastGpuError),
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
                                        Text(tr(R.string.docklet_running_local_benchmark), style = MaterialTheme.typography.bodySmall)
                                    } else if (!localLlmBenchmark.error.isNullOrBlank()) {
                                        Text(
                                            text = tr(R.string.docklet_benchmark_failed_2, localLlmBenchmark.error),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    } else {
                                        Text(
                                            text = tr(R.string.docklet_load_ms_first_character_ms_chars, localLlmBenchmark.backendUsed.uppercase(), localLlmBenchmark.loadMs, localLlmBenchmark.ttftMs, String.format(Locale.US, "%.1f", localLlmBenchmark.charsPerSec)),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (!localLlmBenchmark.gpuFallbackReason.isNullOrBlank() && localLlmBenchmark.error.isNullOrBlank()) {
                                    Text(
                                        text = tr(R.string.docklet_automatic_mode_fell_back_to_cpu, localLlmBenchmark.gpuFallbackReason),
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
                    .firstOrNull { it.first == normalizedCtx }?.second ?: tr(R.string.docklet_automatic)
                val idleSummary = when (localLlmIdleUnloadSec) {
                    0 -> tr(R.string.docklet_unload_after_use)
                    60 -> tr(R.string.docklet_release_after_1_minute_idle)
                    300 -> tr(R.string.docklet_release_after_5_minutes_idle)
                    else -> tr(R.string.docklet_release_after_minutes_idle, localLlmIdleUnloadSec / 60)
                }
                SettingsSectionTitle(title = tr(R.string.docklet_advanced_and_power))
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
                            Text(tr(R.string.docklet_advanced_and_power_settings), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = tr(R.string.docklet_context_2, backendSummary, contextSummary, idleSummary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = if (advancedLlmExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (advancedLlmExpanded) tr(R.string.docklet_hide_advanced_settings) else tr(R.string.docklet_show_advanced_settings),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    AnimatedVisibility(visible = advancedLlmExpanded) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsRowDivider()
                            SettingsSwitchRow(
                                title = tr(R.string.docklet_automatically_update_title_and_summary),
                                subtitle = tr(R.string.docklet_generate_a_title_and_summary_after),
                                checked = localLlmAutoTitle,
                                onCheckedChange = { auto ->
                                    onUpdateLocalLlmPrefs(null, null, null, null, auto, null, null, null, null)
                                },
                            )
                            SettingsRowDivider()
                            SettingsSwitchRow(
                                title = tr(R.string.docklet_pause_background_automatic_inference_on_low),
                                subtitle = tr(R.string.docklet_pause_automatic_updates_when_unplugged_and),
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
                                Text(tr(R.string.docklet_inference_backend_preference), style = MaterialTheme.typography.bodyLarge)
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
                                    LocalBackendPreference.AUTO -> tr(R.string.docklet_automatic_prefer_gpu_fall_back_to)
                                    LocalBackendPreference.GPU -> tr(R.string.docklet_gpu_use_gpu_only_no_fallback)
                                    LocalBackendPreference.CPU -> tr(R.string.docklet_cpu_multithreaded_inference_with_high_stability)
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
                                Text(tr(R.string.docklet_context_length), style = MaterialTheme.typography.bodyLarge)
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
                                    2048 -> tr(R.string.docklet_2k_low_memory_use_faster_response)
                                    4096 -> tr(R.string.docklet_4k_balanced_recommendation_compatible_with_all)
                                    8192 -> tr(R.string.docklet_8k_larger_summary_capacity_falls_back)
                                    else -> tr(R.string.docklet_automatic_use_model_default_tokens, selectedSpec.defaultMaxTokens)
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
                                Text(tr(R.string.docklet_automatic_model_memory_release_unload_when), style = MaterialTheme.typography.bodyLarge)
                                val idleOptions = remember {
                                    listOf(60 to tr(R.string.docklet_1_minute), 120 to tr(R.string.docklet_2_minutes), 300 to tr(R.string.docklet_5_minutes), 0 to tr(R.string.docklet_unload_after_use))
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
                                ModelDetailRow(tr(R.string.docklet_model_architecture), spec.architecture)
                            }
                            ModelDetailRow(tr(R.string.docklet_quantization_precision), spec.quantization, mono = true)
                            val effectiveCtx = LocalModelCatalog.resolveEffectiveMaxTokens(
                                spec = spec,
                                requestedMaxTokens = localLlmMaxTokens,
                                modelFileName = installed?.file?.name ?: spec.filename,
                            )
                            val ctxValue = if (localLlmMaxTokens > 0 && effectiveCtx != spec.defaultMaxTokens) {
                                tr(R.string.docklet_tokens_current_limit, spec.defaultMaxTokens, effectiveCtx)
                            } else {
                                "${spec.defaultMaxTokens} tokens"
                            }
                            ModelDetailRow(tr(R.string.docklet_maximum_context), ctxValue, mono = true)
                            if (spec.preferCpuInAuto) {
                                ModelDetailRow(tr(R.string.docklet_automatic_backend_policy), tr(R.string.docklet_prefer_cpu_avoid_gpu_memory_exhaustion))
                            }
                            if (spec.repoSlug.isNotBlank()) {
                                ModelDetailRow(
                                    label = tr(R.string.docklet_source_repository),
                                    value = spec.repoSlug,
                                    mono = true,
                                    onCopy = { onCopyValue(tr(R.string.docklet_model_repository), spec.repoSlug) },
                                )
                            }
                            ModelDetailRow(
                                label = tr(R.string.docklet_model_file),
                                value = if (installed != null) {
                                    "${installed.file.name} (${formatModelBytes(installed.sizeBytes)})"
                                } else {
                                    tr(R.string.docklet_about, spec.filename, formatModelBytes(spec.approxSizeBytes))
                                },
                                mono = true,
                            )
                            val storeLocation = installed?.file?.absolutePath
                                ?: modelsDirPath.takeIf { it.isNotBlank() }?.let { "$it/${spec.filename}" }.orEmpty()
                            if (storeLocation.isNotBlank()) {
                                ModelDetailRow(
                                    label = tr(R.string.docklet_local_path),
                                    value = storeLocation,
                                    mono = true,
                                    onCopy = { onCopyValue(tr(R.string.docklet_storage_path), storeLocation) },
                                )
                            }
                            if (isLoaded) {
                                ModelDetailRow(
                                    label = tr(R.string.docklet_memory_status),
                                    value = tr(R.string.docklet_resident_in_memory, localLlmEngineStatus.backendUsed.uppercase()),
                                    mono = true,
                                )
                            }
                            if (localLlmBenchmark.modelId == spec.id && localLlmBenchmark.charsPerSec > 0f) {
                                ModelDetailRow(
                                    label = tr(R.string.docklet_latest_benchmark),
                                    value = tr(R.string.docklet_load_ms_first_character_ms_chars, localLlmBenchmark.backendUsed.uppercase(), localLlmBenchmark.loadMs, localLlmBenchmark.ttftMs, String.format(Locale.US, "%.1f", localLlmBenchmark.charsPerSec)),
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
                        Text(tr(R.string.docklet_download_model), maxLines = 1, softWrap = false)
                    }
                    SettingsButton(SettingsAction.Secondary, onClick = { pickModel(spec.id) },
                        enabled = !localModelTransfer.active, modifier = Modifier.fillMaxWidth()) {
                        Text(tr(R.string.docklet_import_model))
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
                                Text(tr(R.string.docklet_free_memory), maxLines = 1, softWrap = false)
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
                            Text(tr(R.string.docklet_delete_model), maxLines = 1, softWrap = false)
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
            title = { Text(tr(R.string.docklet_delete_2, spec.displayName)) },
            text = { Text(tr(R.string.docklet_the_local_file_will_be_deleted, spec.filename)) },
            confirmButton = {
                SettingsButton(
                    SettingsAction.Destructive,
                    onClick = {
                        confirmDeleteModelId = null
                        detailModelId = null
                        onDeleteLocalModel(targetId)
                    },
                ) {
                    Text(tr(R.string.docklet_confirm_deletion))
                }
            },
            dismissButton = {
                SettingsButton(SettingsAction.Quiet, onClick = { confirmDeleteModelId = null }) { Text(tr(R.string.docklet_cancel)) }
            },
        )
    }

    downloadDialogModelId?.let { targetModelId ->
        val spec = LocalModelCatalog.byId(targetModelId)
        AlertDialog(
            onDismissRequest = { downloadDialogModelId = null },
            title = { Text(tr(R.string.docklet_download_from_huggingface, spec.displayName)) },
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
                            Text(tr(R.string.docklet_official_source), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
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
                        label = { Text(tr(R.string.docklet_model_litertlm_download_url)) },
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
                    Text(tr(R.string.docklet_start_download))
                }
            },
            dismissButton = {
                SettingsButton(SettingsAction.Quiet, onClick = { downloadDialogModelId = null }) { Text(tr(R.string.docklet_cancel)) }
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
            title = tr(R.string.docklet_no_registered_devices),
            subtitle = tr(R.string.docklet_device_fingerprints_appear_here_after_pairing),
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
                title = tr(R.string.docklet_devices_2),
                trailing = tr(R.string.docklet_online_2, onlineCount, sorted.size),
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
                                            if (isSelf) append(tr(R.string.docklet_this_device))
                                            if (!dev.online) append(tr(R.string.docklet_offline_2))
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (dev.online) extras.onSuccessContainer else mutedVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = tr(R.string.docklet_fingerprint_2, SecretStore.fingerprintFromBase64(dev.pubkey)),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = mutedVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onRevokeRequest(dev) }) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = tr(R.string.docklet_revoke, dev.name),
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
                    text = tr(R.string.docklet_two_step_verification_totp),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            Text(
                text = tr(R.string.docklet_protect_your_account_from_unauthorized_oauth),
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
                    Text(tr(R.string.docklet_bind_reset), maxLines = 1, softWrap = false)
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
                    label = { Text(tr(R.string.docklet_enter_the_6_digit_authenticator_code)) },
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
                    Text(tr(R.string.docklet_confirm_activation), maxLines = 1, softWrap = false)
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
                    Text(tr(R.string.docklet_copy), maxLines = 1, softWrap = false)
                }
                SettingsButton(
                    SettingsAction.Destructive,
                    onClick = onClear,
                    enabled = hasEntries,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(tr(R.string.docklet_clear_3), maxLines = 1, softWrap = false)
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
        if (notifyApprovals) add(tr(R.string.docklet_high_priority_approval_alerts))
        if (notifyTurnCompleted) add(tr(R.string.docklet_turn_alerts))
        if (notifyErrors) add(tr(R.string.docklet_error_alerts))
        if (notifyLiveStatus) add(tr(R.string.docklet_live_task_status))
    }
    if (active.isEmpty()) return tr(R.string.docklet_all_disabled)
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
        val action = if (transfer.mode == "import") tr(R.string.docklet_importing_model) else tr(R.string.docklet_downloading_model)
        return "$action · ${transferProgressLabel(transfer.transferredBytes, transfer.totalBytes)}"
    }
    if (!enabled) return tr(R.string.docklet_disabled_runs_fully_offline)
    val spec = LocalModelCatalog.byId(modelId)
    val installed = installedModels.any { it.spec.id == spec.id }
    val backend = LocalBackendPreference.fromKey(backendKey).label
    return if (installed) {
        "${spec.displayName} · $backend"
    } else {
        tr(R.string.docklet_not_downloaded, spec.displayName)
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
                    contentDescription = tr(R.string.docklet_copy_2, label),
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
