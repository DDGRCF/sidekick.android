package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr

@Composable
internal fun AvatarProfile(
    name: String, bio: String, hasCustom: Boolean,
    dismiss: () -> Unit, clear: () -> Unit, apply: (String, String) -> Unit,
) {
    var nickname by rememberSaveable { mutableStateOf(name) }
    var description by rememberSaveable { mutableStateOf(bio) }
    var resetting by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(tr(if (resetting) R.string.agent_avatar_reset else R.string.avatar_profile),
            style = MaterialTheme.typography.titleLarge)
        if (resetting) {
            Text(tr(R.string.avatar_reset_message))
        } else {
            OutlinedTextField(nickname, { if (it.length <= 24) nickname = it }, Modifier.fillMaxWidth(),
                label = { Text(tr(R.string.agent_avatar_nickname)) }, singleLine = true)
            OutlinedTextField(description, { if (it.length <= 80) description = it }, Modifier.fillMaxWidth(),
                label = { Text(tr(R.string.agent_avatar_bio)) }, maxLines = 2)
            Text(tr(R.string.agent_avatar_local), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (hasCustom && !resetting) TextButton(onClick = { resetting = true }) {
                Text(tr(R.string.agent_avatar_reset), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { if (resetting) resetting = false else dismiss() }) {
                Text(tr(R.string.docklet_cancel))
            }
            if (resetting) Button(onClick = clear, colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError,
            )) {
                Text(tr(R.string.agent_avatar_reset))
            } else Button(onClick = { apply(nickname.trim(), description.trim()) }, enabled = nickname.isNotBlank()) {
                Text(tr(R.string.avatar_profile_done))
            }
        }
    }
}
