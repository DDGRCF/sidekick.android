package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.core.llm.LocalModelCatalog
import dev.ddgrcf.sidekick.data.SummaryStreamState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatAiTime(tsMs: Long): String {
    if (tsMs <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(tsMs))
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConversationSummarySheet(
    visible: Boolean,
    tool: String,
    fallbackTitle: String,
    cwd: String,
    state: SummaryStreamState,
    showOpenSessionButton: Boolean = true,
    onDismiss: () -> Unit,
    onIncrementalUpdate: (() -> Unit)? = null,
    onRefreshSummary: () -> Unit,
    onOpenSession: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    if (!visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val displayTitle = state.smartTitle.ifBlank { fallbackTitle }.ifBlank { ToolVisuals.label(tool) }
    val repoName = cwd.trim().trimEnd('/', '\\').substringAfterLast('/').ifBlank { cwd }
    val incHandler = onIncrementalUpdate ?: onRefreshSummary

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ToolIcon(tool = tool, size = 20.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        if (repoName.isNotBlank()) add(repoName)
                        if (state.modelId.isNotBlank()) add(LocalModelCatalog.byId(state.modelId).displayName)
                        if (state.backendUsed.isNotBlank()) add(state.backendUsed.uppercase())
                        if (state.speedCharsPerSec > 0f) add(tr(R.string.docklet_characters_s, state.speedCharsPerSec.toInt()))
                    }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onRefreshSummary,
                    enabled = !state.streaming && !state.loadingModel && !state.fetchingMessages,
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = tr(R.string.docklet_regenerate_title_and_summary), tint = MaterialTheme.colorScheme.secondary)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_close))
                }
            }

            if (state.loadingModel || state.fetchingMessages || state.streaming) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            } else {
                HairlineDivider()
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 480.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.loadingModel || state.fetchingMessages || state.updatingIncremental || (state.streaming && state.markdown.isBlank())) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Text(
                                text = when {
                                    state.fetchingMessages -> tr(R.string.docklet_syncing_recent_session_messages)
                                    state.loadingModel -> tr(R.string.docklet_loading_on_device_model, LocalModelCatalog.byId(state.modelId).displayName)
                                    state.updatingIncremental -> tr(R.string.docklet_merging_new_messages_with_the_previous)
                                    else -> tr(R.string.docklet_model_ready_reading_context_and_generating)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (state.cachedUsed && !state.streaming && !state.fetchingMessages && state.error == null) {
                    val timeLabel = formatAiTime(state.updatedMs)
                    val timeSuffix = if (timeLabel.isNotBlank()) "（$timeLabel）" else ""
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (state.hasPendingNewMessages) {
                                        tr(R.string.docklet_previous_summary_loaded_new_messages, timeSuffix, state.newMessageCount)
                                    } else {
                                        tr(R.string.docklet_previous_summary_loaded_up_to_date, timeSuffix)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                if (state.hasPendingNewMessages) {
                                    TextButton(onClick = incHandler) {
                                        Text(tr(R.string.docklet_incremental_update))
                                    }
                                }
                            }
                        }
                    }
                }

                if (!state.gpuFallbackReason.isNullOrBlank()) {
                    item {
                        Text(
                            text = tr(R.string.docklet_automatic_mode_fell_back_to_cpu, state.gpuFallbackReason),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (state.missingModel) {
                    item {
                        MissingLocalModelGuideCard(onOpenSettings = {
                            onDismiss()
                            onOpenSettings()
                        })
                    }
                } else if (!state.error.isNullOrBlank()) {
                    item {
                        ErrorBanner(state.error)
                    }
                }

                if (state.markdown.isNotBlank()) {
                    item {
                        MarkdownContent(
                            md = state.markdown,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = { code -> clipboard.setText(AnnotatedString(code)) },
                            selectionEnabled = !state.streaming,
                        )
                    }
                }

                if (state.touchedFiles.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = tr(R.string.docklet_files_involved),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                state.touchedFiles.forEach { f ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = f,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (state.markdown.isNotBlank()) {
                            clipboard.setText(AnnotatedString("$displayTitle\n\n${state.markdown}"))
                        }
                    },
                    enabled = state.markdown.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(R.string.docklet_copy_summary))
                }
                if (showOpenSessionButton) {
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenSession()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(tr(R.string.docklet_open_session))
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MissingLocalModelGuideCard(
    onOpenSettings: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = tr(R.string.docklet_no_on_device_model_configured),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                text = tr(R.string.docklet_supports_offline_operation, LocalModelCatalog.specs.joinToString("、") { it.displayName }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(R.string.docklet_go_to_on_device_model_settings))
                }
            }
        }
    }
}
