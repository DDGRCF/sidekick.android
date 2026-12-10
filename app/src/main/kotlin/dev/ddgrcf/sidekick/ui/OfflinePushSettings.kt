package dev.ddgrcf.sidekick.ui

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.TextButton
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
        if (pushMode == UnifiedPushManager.MODE_NTFY) "已启用 · ntfy 直连" else "已启用 · UnifiedPush"
    }
    pushEnabled -> "等待分发器下发地址"
    else -> "未启用"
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
                            text = "正文端到端加密 · 仅推脱敏事件",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = { showSecurityInfo = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "推送隐私说明",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        item {
            SettingsSectionTitle(
                title = "推送通道",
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
                        UnifiedPushManager.MODE_NTFY to "ntfy 直连",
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
                                text = "本机分发器",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onRefreshDistributors()
                                },
                                enabled = !pushBusy,
                                shape = SettingsTokens.ControlShape,
                                contentPadding = SettingsTokens.TextButtonContentPadding,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("刷新", maxLines = 1, softWrap = false)
                            }
                        }

                        if (pushDistributors.isEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "未检测到 UnifiedPush 分发器",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        SidekickHaptics.tick(view)
                                        selectedMode = UnifiedPushManager.MODE_NTFY
                                    },
                                    enabled = !pushBusy,
                                    shape = SettingsTokens.ControlShape,
                                    contentPadding = SettingsTokens.TextButtonContentPadding,
                                ) {
                                    Text("切到 ntfy 直连", maxLines = 1, softWrap = false)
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
                                                contentDescription = "已启用",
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
                            label = { Text("ntfy HTTPS 主题地址") },
                            placeholder = { Text("https://ntfy.sh/你的私密随机主题名") },
                            supportingText = {
                                Text("本应用自己订阅该主题并渲染通知，请勿在 ntfy 客户端里重复订阅，否则会收到两条。主题名即密码，务必用高熵随机串。")
                            },
                            singleLine = true,
                            enabled = !pushBusy,
                            shape = SettingsTokens.ControlShape,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                SidekickHaptics.confirm(view)
                                onSaveDirectNtfyUrl(ntfyUrlInput.trim())
                            },
                            enabled = !pushBusy && ntfyUrlInput.trim().startsWith("https://"),
                            shape = SettingsTokens.ControlShape,
                            contentPadding = SettingsTokens.ButtonContentPadding,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = SettingsTokens.MinActionHeight),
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
                            Text("保存启用", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        if (pushEndpoint.isNotBlank() || pushEnabled) {
            item {
                SettingsSectionTitle(title = "当前状态与调试")
                SettingsGroupCard {
                    if (pushEndpoint.isNotBlank()) {
                        SettingsCopyRow(
                            icon = Icons.Rounded.Link,
                            label = "当前推送地址",
                            value = pushEndpoint,
                            canCopy = true,
                            onCopy = { onCopyValue("推送地址", pushEndpoint) },
                        )
                        SettingsRowDivider(insetWithIcon = true)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(SettingsTokens.CardContentPadding),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    SidekickHaptics.tick(view)
                                    onSendTestPush()
                                },
                                enabled = !pushBusy,
                                shape = SettingsTokens.ControlShape,
                                contentPadding = SettingsTokens.ButtonContentPadding,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = SettingsTokens.MinActionHeight),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("测试推送", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }

                            // Low-weight error TextButton: disabling clears the endpoint, unregisters
                            // the distributor and wipes the ntfy cursor, so it must not read as a
                            // peer of the harmless test push.
                            TextButton(
                                onClick = {
                                    SidekickHaptics.heavy(view)
                                    onDisablePush()
                                },
                                enabled = !pushBusy,
                                shape = SettingsTokens.ControlShape,
                                contentPadding = SettingsTokens.TextButtonContentPadding,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                                modifier = Modifier.defaultMinSize(minHeight = SettingsTokens.MinActionHeight),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("关闭推送", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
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
                                text = "正在等待分发器下发推送地址…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    SidekickHaptics.heavy(view)
                                    onDisablePush()
                                },
                                enabled = !pushBusy,
                                shape = SettingsTokens.ControlShape,
                                contentPadding = SettingsTokens.TextButtonContentPadding,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                                modifier = Modifier.defaultMinSize(minHeight = SettingsTokens.MinActionHeight),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("取消注册", maxLines = 1, softWrap = false)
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
            title = { Text("离线推送隐私保护") },
            text = {
                Text(
                    "锁屏或后台断连后，Relay 仅通过推送通道发送脱敏事件类型（审批 / 提问 / 完成 / 异常），提示词与聊天正文仍保持端到端加密，不经由推送通道传输。",
                )
            },
            confirmButton = {
                TextButton(onClick = { showSecurityInfo = false }) {
                    Text("知道了")
                }
            },
        )
    }
}
