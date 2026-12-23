package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.service.PushDistributorInfo
import dev.ddgrcf.sidekick.service.UnifiedPushManager
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

internal fun offlinePushStatusLabel(
    pushEnabled: Boolean,
    pushMode: String,
    pushEndpoint: String,
): String = when {
    pushEnabled && pushEndpoint.isNotBlank() -> {
        if (pushMode == UnifiedPushManager.MODE_NTFY) tr(R.string.docklet_enabled_direct_ntfy) else tr(R.string.docklet_enabled_unifiedpush)
    }
    pushEnabled -> tr(R.string.docklet_waiting_for_the_distributor_to_provide)
    else -> tr(R.string.docklet_disabled)
}

/**
 * 后台离线推送二级设置页：支持 UnifiedPush 分发器（如 ntfy / Sunup）与 ntfy 主题 URL 直连。
 *
 * Relay 仅在手机离线（无活跃 WSS 连接）时发送脱敏事件头（审批 / 提问 / 完成 / 异常），
 * 提示词、工具参数与聊天正文始终保持端到端加密，不经由推送通道传输。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfflinePushSettingsPage(
    pushEnabled: Boolean,
    pushMode: String,
    pushDistributor: String,
    pushEndpoint: String,
    pushDistributors: List<PushDistributorInfo>,
    pushBusy: Boolean,
    onRefreshDistributors: () -> Unit,
    onEnableUnifiedPush: (String) -> Unit,
    onSaveDirectNtfyUrl: (String) -> Unit,
    onDisablePush: () -> Unit,
    onSendTestPush: () -> Unit,
    onCopyValue: (label: String, value: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val extras = SidekickThemeExtras.colors

    var selectedMode by rememberSaveable {
        mutableStateOf(
            if (pushMode == UnifiedPushManager.MODE_NTFY) {
                UnifiedPushManager.MODE_NTFY
            } else {
                UnifiedPushManager.MODE_UNIFIED_PUSH
            },
        )
    }
    var ntfyUrlInput by rememberSaveable {
        mutableStateOf(if (pushMode == UnifiedPushManager.MODE_NTFY) pushEndpoint else "")
    }

    LaunchedEffect(pushMode, pushEndpoint) {
        if (pushMode == UnifiedPushManager.MODE_NTFY && pushEndpoint.isNotBlank() && ntfyUrlInput.isBlank()) {
            ntfyUrlInput = pushEndpoint
        }
    }

    val statusText = offlinePushStatusLabel(pushEnabled, pushMode, pushEndpoint)
    var showSecurityInfo by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = tr(R.string.docklet_end_to_end_encrypted_content_only),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = { showSecurityInfo = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = tr(R.string.docklet_push_privacy_information),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        item {
            SettingsSectionTitle(
                title = tr(R.string.docklet_push_channel),
                trailing = statusText,
                isFirst = true,
            )
            SettingsGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SettingsTokens.CardContentPadding),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val modeOptions = listOf(
                        UnifiedPushManager.MODE_UNIFIED_PUSH to "UnifiedPush",
                        UnifiedPushManager.MODE_NTFY to tr(R.string.docklet_direct_ntfy),
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modeOptions.forEachIndexed { index, (modeKey, label) ->
                            SegmentedButton(
                                selected = selectedMode == modeKey,
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    selectedMode = modeKey
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = modeOptions.size),
                                enabled = !pushBusy,
                                icon = {},
                            ) {
                                Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    if (selectedMode == UnifiedPushManager.MODE_UNIFIED_PUSH) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = tr(R.string.docklet_local_distributor),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            SettingsButton(
                                SettingsAction.Secondary,
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onRefreshDistributors()
                                },
                                enabled = !pushBusy,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(tr(R.string.docklet_refresh), maxLines = 1, softWrap = false)
                            }
                        }

                        if (pushDistributors.isEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = tr(R.string.docklet_no_unifiedpush_distributor_detected),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                SettingsButton(
                                    SettingsAction.Secondary,
                                    onClick = {
                                        SidekickHaptics.tick(view)
                                        selectedMode = UnifiedPushManager.MODE_NTFY
                                    },
                                    enabled = !pushBusy,
                                ) {
                                    Text(tr(R.string.docklet_switch_to_direct_ntfy), maxLines = 1, softWrap = false)
                                }
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                pushDistributors.forEachIndexed { idx, dist ->
                                    val isSelected = pushEnabled &&
                                        pushMode == UnifiedPushManager.MODE_UNIFIED_PUSH &&
                                        pushDistributor == dist.packageName
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 52.dp)
                                            .clickable(enabled = !pushBusy) {
                                                SidekickHaptics.tick(view)
                                                onEnableUnifiedPush(dist.packageName)
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = if (pushBusy) {
                                                null
                                            } else {
                                                {
                                                    SidekickHaptics.tick(view)
                                                    onEnableUnifiedPush(dist.packageName)
                                                }
                                            },
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = dist.label,
                                                style = MaterialTheme.typography.bodyLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = dist.packageName,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = tr(R.string.docklet_enabled),
                                                tint = extras.success,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    if (idx < pushDistributors.lastIndex) {
                                        HairlineDivider()
                                    }
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = ntfyUrlInput,
                            onValueChange = { ntfyUrlInput = it },
                            label = { Text(tr(R.string.docklet_ntfy_https_topic_url)) },
                            placeholder = { Text(tr(R.string.docklet_https_ntfy_sh_your_private_random)) },
                            supportingText = {
                                Text(tr(R.string.docklet_this_app_subscribes_to_the_topic))
                            },
                            singleLine = true,
                            enabled = !pushBusy,
                            shape = SettingsTokens.ControlShape,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SettingsButton(
                            SettingsAction.Primary,
                            onClick = {
                                SidekickHaptics.confirm(view)
                                onSaveDirectNtfyUrl(ntfyUrlInput.trim())
                            },
                            enabled = !pushBusy && ntfyUrlInput.trim().startsWith("https://"),
                            modifier = Modifier
                                .fillMaxWidth(),
                        ) {
                            if (pushBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(SettingsTokens.ButtonIconSize),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(tr(R.string.docklet_save_and_enable), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        if (pushEndpoint.isNotBlank() || pushEnabled) {
            item {
                SettingsSectionTitle(title = tr(R.string.docklet_current_status_and_debugging))
                SettingsGroupCard {
                    if (pushEndpoint.isNotBlank()) {
                        SettingsCopyRow(
                            icon = Icons.Rounded.Link,
                            label = tr(R.string.docklet_current_push_address),
                            value = pushEndpoint,
                            canCopy = true,
                            onCopy = { onCopyValue(tr(R.string.docklet_push_address), pushEndpoint) },
                        )
                        SettingsRowDivider(insetWithIcon = true)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(SettingsTokens.CardContentPadding),
                        ) {
                            SettingsButton(
                                SettingsAction.Secondary,
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onSendTestPush()
                                },
                                enabled = !pushBusy,
                                modifier = Modifier
                                    .weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(tr(R.string.docklet_test_push), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }

                            SettingsButton(
                                SettingsAction.Destructive,
                                onClick = {
                                    SidekickHaptics.heavy(view)
                                    onDisablePush()
                                },
                                enabled = !pushBusy,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(tr(R.string.docklet_disable_push), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(SettingsTokens.CardContentPadding),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing),
                        ) {
                            Text(
                                text = tr(R.string.docklet_waiting_for_the_distributor_to_provide_2),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            SettingsButton(
                                SettingsAction.Destructive,
                                onClick = {
                                    SidekickHaptics.heavy(view)
                                    onDisablePush()
                                },
                                enabled = !pushBusy,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(tr(R.string.docklet_unregister), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSecurityInfo) {
        AlertDialog(
            onDismissRequest = { showSecurityInfo = false },
            title = { Text(tr(R.string.docklet_offline_push_privacy)) },
            text = {
                Text(
                    tr(R.string.docklet_after_the_screen_locks_or_the),
                )
            },
            confirmButton = {
                SettingsButton(SettingsAction.Quiet, onClick = { showSecurityInfo = false }) {
                    Text(tr(R.string.docklet_got_it))
                }
            },
        )
    }
}
