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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PermDeviceInformation
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import dev.ddgrcf.sidekick.core.relay.RelayDevice
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.service.PushDistributorInfo
import dev.ddgrcf.sidekick.service.RelayForegroundService
import dev.ddgrcf.sidekick.service.UnifiedPushManager
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.ui.theme.ThemeMode
import dev.ddgrcf.sidekick.vm.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SettingsPage(private val titleId: Int) {
    HOME(R.string.docklet_settings),
    NOTIFICATIONS(R.string.docklet_notifications_and_live_alerts),
    OFFLINE_PUSH(R.string.docklet_background_offline_push),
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
    val pushDistributors by vm.pushDistributors.collectAsStateWithLifecycle()
    val pushBusy by vm.pushBusy.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        vm.refreshDevices()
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
                    relayUrl = relayUrl,
                    deviceId = deviceId,
                    devices = devices,
                    hasCrashLog = crashLog.isNotBlank(),
                    onOpenNotifications = { currentPage = SettingsPage.NOTIFICATIONS },
                    onOpenOfflinePush = { currentPage = SettingsPage.OFFLINE_PUSH },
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
    relayUrl: String,
    deviceId: String,
    devices: List<RelayDevice>,
    hasCrashLog: Boolean,
    onOpenNotifications: () -> Unit,
    onOpenOfflinePush: () -> Unit,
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
