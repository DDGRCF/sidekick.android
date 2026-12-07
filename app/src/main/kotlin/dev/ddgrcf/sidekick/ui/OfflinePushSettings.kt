package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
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

/**
 * 后台离线推送设置卡片：支持 UnifiedPush 分发器（如 ntfy / Sunup）与 ntfy 主题 URL 直连。
 *
 * Relay 仅在手机离线（无活跃 WSS 连接）时发送脱敏事件头（审批 / 提问 / 完成 / 异常），
 * 提示词、工具参数与聊天正文始终保持端到端加密，不经由推送通道传输。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun OfflinePushSettingsItem(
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

    val statusText = when {
        pushEnabled && pushEndpoint.isNotBlank() -> {
            if (pushMode == UnifiedPushManager.MODE_NTFY) "已启用 · ntfy 直连" else "已启用 · UnifiedPush"
        }
        pushEnabled -> "等待分发器下发地址"
        else -> "未启用"
    }

    SectionHeader(
        title = "后台离线推送",
        trailing = statusText,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "锁屏或后台被系统回收后，Relay 仅通过推送通道发送脱敏事件头（审批 / 提问 / 完成 / 异常），聊天正文与提示词仍保持端到端加密。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val modeOptions = listOf(
            UnifiedPushManager.MODE_UNIFIED_PUSH to "UnifiedPush",
            UnifiedPushManager.MODE_NTFY to "ntfy 主题 URL",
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
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        if (selectedMode == UnifiedPushManager.MODE_UNIFIED_PUSH) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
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
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("刷新分发器")
                        }
                    }

                    if (pushDistributors.isEmpty()) {
                        Text(
                            text = "未检测到已安装的 UnifiedPush 分发器。请安装 ntfy、Sunup 或 NextPush，或切换到右侧「ntfy 主题 URL」直连模式。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        pushDistributors.forEachIndexed { idx, dist ->
                            val isSelected = pushEnabled &&
                                pushMode == UnifiedPushManager.MODE_UNIFIED_PUSH &&
                                pushDistributor == dist.packageName
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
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
                                        style = MaterialTheme.typography.bodyMedium,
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
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        SidekickHaptics.tick(view)
                        onSaveDirectNtfyUrl(ntfyUrlInput.trim())
                    },
                    enabled = !pushBusy && ntfyUrlInput.trim().startsWith("https://"),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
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
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("保存并启用")
                }
            }
        }

        if (pushEndpoint.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "当前推送地址",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = pushEndpoint,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onCopyValue("推送地址", pushEndpoint) }) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制推送地址",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilledTonalButton(
                    onClick = {
                        SidekickHaptics.tick(view)
                        onSendTestPush()
                    },
                    enabled = !pushBusy,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Send,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("发送测试推送")
                }

                // Deliberately a low-weight TextButton in the error colour: disabling
                // clears the endpoint, unregisters the distributor and wipes the ntfy
                // cursor, so it must not read as a peer of the harmless test push.
                TextButton(
                    onClick = {
                        SidekickHaptics.tick(view)
                        onDisablePush()
                    },
                    enabled = !pushBusy,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("关闭离线推送")
                }
            }
        } else if (pushEnabled) {
            TextButton(
                onClick = {
                    SidekickHaptics.tick(view)
                    onDisablePush()
                },
                enabled = !pushBusy,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsOff,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("取消待定注册")
            }
        }
    }
    HairlineDivider()
}
