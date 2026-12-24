package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.vm.AgentMaintenanceUi

@Composable
internal fun AgentVersionButton(
    state: AgentMaintenanceUi,
    onCheckVersion: () -> Unit,
    onInstallVersion: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = {
        open = true
        if (!state.checking && state.installed.isBlank()) onCheckVersion()
    }) {
        Icon(
            Icons.Rounded.SystemUpdateAlt,
            contentDescription = tr(R.string.docklet_agent_version_and_updates),
            tint = if (state.updateAvailable) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(tr(R.string.docklet_agent_version)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.installed.isNotBlank()) Text(
                    tr(R.string.docklet_current_version, state.installed),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                )
                when {
                    state.checking -> {
                        Text(tr(R.string.docklet_checking_for_updates))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    state.error.isNotBlank() -> Text(state.error, color = MaterialTheme.colorScheme.error)
                    state.updateAvailable -> Text(
                        tr(R.string.docklet_available_version, state.latest),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    state.latest.isNotBlank() -> Text(tr(R.string.docklet_already_up_to_date_2))
                    else -> Text(tr(R.string.docklet_check_for_updates_after_the_session))
                }
            }
        },
        confirmButton = {
            if (!state.checking && state.updateAvailable && state.error.isBlank()) {
                TextButton(onClick = { open = false; onInstallVersion(state.latest) }) { Text(tr(R.string.docklet_update_to_2, state.latest)) }
            } else if (!state.checking) {
                TextButton(onClick = onCheckVersion) { Text(tr(R.string.docklet_check_again)) }
            }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text(tr(R.string.docklet_close)) } },
    )
}

@Composable
internal fun AgentRestartDialog(
    tool: String, version: String, running: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    val update = version.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (update) tr(R.string.docklet_update_to_3, tool, version) else tr(R.string.docklet_restart_current_session)) },
        text = {
            Text(when {
                running -> tr(R.string.docklet_wait_for_the_current_task_to)
                update -> tr(R.string.docklet_this_will_update_on_this_workstation, tool)
                else -> tr(R.string.docklet_this_will_restart_and_restore_the, tool)
            })
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !running) { Text(if (update) tr(R.string.docklet_update_and_restart) else tr(R.string.docklet_restart)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.docklet_cancel)) } },
    )
}

@Composable
internal fun AgentProgressDialog(phase: String) {
    AlertDialog(
        onDismissRequest = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(16.dp))
                Text(phase)
            }
        },
        confirmButton = {},
    )
}
