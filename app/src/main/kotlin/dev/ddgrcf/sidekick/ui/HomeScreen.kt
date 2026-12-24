package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.RelayDevice
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.HomeViewModel
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    vm: HomeViewModel,
    onOpenBridge: (RelayDevice) -> Unit,
    onOpenPair: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val connState by vm.connectionState.collectAsStateWithLifecycle()
    val bridges by vm.bridges.collectAsStateWithLifecycle()
    val pairedBridgeIds by vm.pairedBridgeIds.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val pullRefreshing by vm.pullRefreshing.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(Unit) {
        vm.refresh(userInitiated = false)
    }
    // the runtime permission once, right after the user lands on the home screen.
    // The system dialog appears at most twice; a denied user is never nagged again.
    val context = androidx.compose.ui.platform.LocalContext.current
    val notifPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    HomeContent(
        connectionState = connState,
        bridges = bridges,
        pairedBridgeIds = pairedBridgeIds,
        refreshing = refreshing,
        pullRefreshing = pullRefreshing,
        error = error,
        onRefresh = { vm.refresh(userInitiated = true) },
        onOpenBridge = onOpenBridge,
        onOpenPair = onOpenPair,
        onOpenSettings = onOpenSettings,
        onDeleteBridge = vm::deleteBridge,
        onUnpairBridge = vm::unpairBridge,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(
    connectionState: ConnectionState,
    bridges: List<RelayDevice>,
    refreshing: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onOpenBridge: (RelayDevice) -> Unit,
    onOpenPair: () -> Unit,
    onOpenSettings: () -> Unit,
    isDemo: Boolean = false,
    pairedBridgeIds: Set<String>? = null,
    pullRefreshing: Boolean = false,
    onDeleteBridge: (RelayDevice) -> Unit = {},
    onUnpairBridge: ((RelayDevice) -> Unit)? = null,
) {
    val pairedBridges = if (isDemo || pairedBridgeIds == null) {
        bridges
    } else {
        bridges.filter { it.id in pairedBridgeIds }
    }
    val unpairedBridges = if (isDemo || pairedBridgeIds == null) {
        emptyList()
    } else {
        bridges.filterNot { it.id in pairedBridgeIds }
    }

    val listState = rememberLazyListState()
    var refreshFromToolbar by remember { mutableStateOf(false) }
    val toolbarRefreshing = pullRefreshing && refreshFromToolbar
    var revealedKey by remember { mutableStateOf<String?>(null) }
    var sheetTarget by remember { mutableStateOf<Pair<RelayDevice, Boolean>?>(null) }
    var pendingDeleteTarget by remember { mutableStateOf<Pair<RelayDevice, Boolean>?>(null) }
    var pendingUnpairTarget by remember { mutableStateOf<RelayDevice?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    @Suppress("DEPRECATION")
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) revealedKey = null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = tr(R.string.docklet_my_computers),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            ConnectionStatusPill(connectionState)
                            if (isDemo) {
                                DemoTag()
                            }
                        }
                    },
                    actions = {
                        RefreshIconButton(
                            refreshing = toolbarRefreshing,
                            enabled = !pullRefreshing,
                            contentDescription = tr(R.string.docklet_refresh),
                            onClick = {
                                SidekickHaptics.tick(view)
                                refreshFromToolbar = true
                                onRefresh()
                            },
                        )
                        IconButton(onClick = {
                            SidekickHaptics.tick(view)
                            onOpenSettings()
                        }) {
                            Icon(Icons.Rounded.Settings, contentDescription = tr(R.string.docklet_settings))
                        }
                    },
                )
                HairlineDivider()
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    SidekickHaptics.click(view)
                    onOpenPair()
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 1.dp,
                    pressedElevation = 2.dp,
                    focusedElevation = 1.dp,
                    hoveredElevation = 2.dp,
                ),
                icon = {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                },
                text = { Text(tr(R.string.docklet_add_computer)) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            AppUpdates.available?.let { release ->
                AppUpdateHomeBanner(release) { AppUpdates.visible = true }
            }
            PullToRefreshBox(
                isRefreshing = pullRefreshing && !toolbarRefreshing,
                onRefresh = {
                    if (!pullRefreshing) {
                        refreshFromToolbar = false
                        onRefresh()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                RefreshListColumn(
                    state = listState,
                    showProgress = refreshing && !pullRefreshing && bridges.isNotEmpty(),
                ) {
                    if (!error.isNullOrBlank()) {
                        item {
                            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                ErrorBanner(
                                    message = error,
                                    actionLabel = tr(R.string.docklet_retry),
                                    onAction = onRefresh,
                                )
                            }
                        }
                    }
                    when {
                        refreshing && !pullRefreshing && bridges.isEmpty() -> {
                            item {
                                ListRowSkeleton(count = 3)
                            }
                        }
                        pairedBridges.isEmpty() && unpairedBridges.isEmpty() && error.isNullOrBlank() -> {
                            item {
                                Spacer(Modifier.height(16.dp))
                                EmptyStateView(
                                    icon = Icons.Rounded.Computer,
                                    title = tr(R.string.docklet_no_paired_computers),
                                    subtitle = tr(R.string.docklet_run_sidekick_bridge_enroll_on_your),
                                    actionLabel = tr(R.string.docklet_scan_to_add_a_computer),
                                    onAction = onOpenPair,
                                )
                            }
                        }
                        else -> {
                            if (pairedBridges.isNotEmpty()) {
                                item {
                                    SectionHeader(
                                        title = tr(R.string.docklet_paired_workstations),
                                        trailing = quantity(R.plurals.docklet_devices, pairedBridges.size),
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                    HairlineDivider()
                                }
                                itemsIndexed(
                                    pairedBridges,
                                    key = { _, it -> it.id },
                                    contentType = { _, _ -> "paired_bridge" },
                                ) { idx, dev ->
                                    val rowKey = "p::${dev.id}"
                                    val rowBg = if (dev.online) {
                                        MaterialTheme.colorScheme.background
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    }
                                    SwipeRevealActionRow(
                                        revealed = revealedKey == rowKey,
                                        actionLabel = tr(R.string.docklet_delete),
                                        actionContentDescription = tr(R.string.docklet_delete_workstation, dev.id),
                                        onRevealChange = { open ->
                                            revealedKey = if (open) rowKey else if (revealedKey == rowKey) null else revealedKey
                                        },
                                        onClick = {
                                            SidekickHaptics.click(view)
                                            onOpenBridge(dev)
                                        },
                                        onLongClick = {
                                            sheetTarget = dev to true
                                        },
                                        onAction = {
                                            SidekickHaptics.heavy(view)
                                            revealedKey = null
                                            pendingDeleteTarget = dev to true
                                        },
                                        clickEnabled = dev.online,
                                        backgroundColor = rowBg,
                                    ) {
                                        BridgeDeviceRow(
                                            dev = dev,
                                            paired = true,
                                        )
                                    }
                                    val nextOnline = pairedBridges.getOrNull(idx + 1)?.online
                                    if (idx < pairedBridges.lastIndex && dev.online && nextOnline == true) {
                                        HairlineDivider(Modifier.padding(start = 54.dp))
                                    } else {
                                        HairlineDivider()
                                    }
                                }
                            }
                            if (unpairedBridges.isNotEmpty()) {
                                item {
                                    if (pairedBridges.isEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        EmptyStateView(
                                            icon = Icons.Rounded.Computer,
                                            title = tr(R.string.docklet_no_paired_computers),
                                            subtitle = quantity(R.plurals.docklet_signed_in_workstations_on_your_account, unpairedBridges.size),
                                            actionLabel = tr(R.string.docklet_scan_to_add_a_computer),
                                            onAction = onOpenPair,
                                        )
                                    }
                                    SectionHeader(
                                        title = tr(R.string.docklet_computers_awaiting_pairing),
                                        trailing = quantity(R.plurals.docklet_devices, unpairedBridges.size),
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                    HairlineDivider()
                                }
                                itemsIndexed(
                                    unpairedBridges,
                                    key = { _, it -> "unpaired-${it.id}" },
                                    contentType = { _, _ -> "unpaired_bridge" },
                                ) { idx, dev ->
                                    val rowKey = "u::${dev.id}"
                                    SwipeRevealActionRow(
                                        revealed = revealedKey == rowKey,
                                        actionLabel = tr(R.string.docklet_delete),
                                        actionContentDescription = tr(R.string.docklet_delete_workstation, dev.id),
                                        onRevealChange = { open ->
                                            revealedKey = if (open) rowKey else if (revealedKey == rowKey) null else revealedKey
                                        },
                                        onClick = {
                                            SidekickHaptics.click(view)
                                            onOpenPair()
                                        },
                                        onLongClick = {
                                            sheetTarget = dev to false
                                        },
                                        onAction = {
                                            SidekickHaptics.heavy(view)
                                            revealedKey = null
                                            pendingDeleteTarget = dev to false
                                        },
                                    ) {
                                        BridgeDeviceRow(
                                            dev = dev,
                                            paired = false,
                                        )
                                    }
                                    if (idx < unpairedBridges.lastIndex) {
                                        HairlineDivider(Modifier.padding(start = 54.dp))
                                    } else {
                                        HairlineDivider()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    sheetTarget?.let { (dev, paired) ->
        val fp = SecretStore.fingerprintFromBase64(dev.pubkey)
        val statusLabel = when {
            !paired -> tr(R.string.docklet_awaiting_pairing)
            dev.online -> tr(R.string.docklet_online)
            else -> tr(R.string.docklet_offline)
        }
        val subtitleText = if (fp.isNotBlank()) tr(R.string.docklet_fingerprint, fp, statusLabel) else "${dev.id} · $statusLabel"
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetTarget = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = dev.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (paired && dev.online) {
                    SheetActionRow(
                        icon = Icons.Rounded.Computer,
                        label = tr(R.string.docklet_open_workstation),
                        onClick = {
                            sheetTarget = null
                            onOpenBridge(dev)
                        },
                    )
                } else if (!paired) {
                    SheetActionRow(
                        icon = Icons.Rounded.QrCodeScanner,
                        label = tr(R.string.docklet_scan_to_pair),
                        onClick = {
                            sheetTarget = null
                            onOpenPair()
                        },
                    )
                }
                SheetActionRow(
                    icon = ActionIcons.Copy,
                    label = tr(R.string.docklet_copy_device_id),
                    onClick = {
                        clipboard.setText(AnnotatedString(dev.id))
                        sheetTarget = null
                        scope.launch { snackbarHostState.showSnackbar(tr(R.string.docklet_device_id_copied)) }
                    },
                )
                if (fp.isNotBlank()) {
                    SheetActionRow(
                        icon = Icons.Rounded.Fingerprint,
                        label = tr(R.string.docklet_copy_public_key_fingerprint),
                        onClick = {
                            clipboard.setText(AnnotatedString(fp))
                            sheetTarget = null
                            scope.launch { snackbarHostState.showSnackbar(tr(R.string.docklet_public_key_fingerprint_copied)) }
                        },
                    )
                }
                if (paired && onUnpairBridge != null && !isDemo) {
                    SheetActionRow(
                        icon = Icons.Rounded.LinkOff,
                        label = tr(R.string.docklet_unpair_this_device),
                        onClick = {
                            sheetTarget = null
                            pendingUnpairTarget = dev
                        },
                    )
                }
                SheetActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = tr(R.string.docklet_delete_workstation_2),
                    destructive = true,
                    onClick = {
                        sheetTarget = null
                        pendingDeleteTarget = dev to paired
                    },
                )
            }
        }
    }

    pendingDeleteTarget?.let { (target, paired) ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTarget = null },
            title = { Text(tr(R.string.docklet_delete_workstation_3)) },
            text = {
                Text(
                    if (paired) {
                        tr(R.string.docklet_this_will_remove_and_revoke_from, target.name)
                    } else {
                        tr(R.string.docklet_this_will_remove_and_revoke_the, target.name)
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteTarget = null
                        onDeleteBridge(target)
                    },
                ) {
                    Text(tr(R.string.docklet_confirm_deletion), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTarget = null }) { Text(tr(R.string.docklet_cancel)) }
            },
        )
    }

    pendingUnpairTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingUnpairTarget = null },
            title = { Text(tr(R.string.docklet_unpair_this_device_2)) },
            text = { Text(tr(R.string.docklet_this_will_clear_the_encrypted_pairing, target.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingUnpairTarget = null
                        onUnpairBridge?.invoke(target)
                    },
                ) {
                    Text(tr(R.string.docklet_unpair), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingUnpairTarget = null }) { Text(tr(R.string.docklet_cancel)) }
            },
        )
    }
}

@Composable
internal fun DemoTag(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text = "DEMO",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun BridgeDeviceRow(
    dev: RelayDevice,
    paired: Boolean,
) {
    val extras = SidekickThemeExtras.colors
    val fp = androidx.compose.runtime.remember(dev.pubkey) {
        SecretStore.fingerprintFromBase64(dev.pubkey)
    }
    val enabled = if (paired) dev.online else true
    val rowBg = if (enabled) {
        MaterialTheme.colorScheme.background
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val mutedVariant = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        color = rowBg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 68.dp)
                .semantics { if (!enabled) disabled() }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (paired) Icons.Rounded.Computer else Icons.Rounded.QrCodeScanner,
                contentDescription = null,
                tint = when {
                    !paired -> MaterialTheme.colorScheme.secondary
                    dev.online -> mutedVariant
                    else -> mutedVariant.copy(alpha = 0.65f)
                },
                modifier = Modifier.size(22.dp),
            )

            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = dev.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else mutedVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (fp.isNotBlank()) {
                    Text(
                        text = if (paired) tr(R.string.docklet_fingerprint_2, fp) else tr(R.string.docklet_fingerprint_tap_to_scan_and_pair, fp),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (enabled) mutedVariant else mutedVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))
            val statusColor = when {
                !paired -> MaterialTheme.colorScheme.secondary
                dev.online -> extras.runningDot
                else -> mutedVariant.copy(alpha = 0.78f)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(Modifier.size(6.dp).background(statusColor, CircleShape))
                Text(
                    text = when {
                        !paired -> tr(R.string.docklet_awaiting_pairing)
                        dev.online -> tr(R.string.docklet_online)
                        else -> tr(R.string.docklet_offline)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                )
            }

            if (enabled) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = mutedVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
