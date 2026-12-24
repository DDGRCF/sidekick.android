package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.proto.v1.RigSkill

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RigSkillPicker(
    skills: List<RigSkill>,
    selected: String,
    onDismiss: () -> Unit,
    choose: (String) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    val query = search.trim()
    val filtered = skills.filter {
        it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(tr(R.string.rig_skill), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleMedium)
        Text(tr(R.string.rig_skill_note), Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (skills.size > 6) {
            OutlinedTextField(value = search, onValueChange = { search = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("rig_skill_search"),
                placeholder = { Text(tr(R.string.rig_skill_search)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (search.isNotEmpty()) IconButton(onClick = { search = "" }) {
                        Icon(Icons.Rounded.Close, tr(R.string.rig_skill_reset))
                    }
                })
        }
        LazyColumn(Modifier.fillMaxWidth().selectableGroup()) {
            if (query.isEmpty()) item {
                SkillOption(tr(R.string.rig_skill_auto), "", selected.isEmpty()) { choose("") }
            }
            if (filtered.isEmpty()) item {
                Text(tr(R.string.rig_skill_empty), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(filtered, key = { it.name }) { entry ->
                SkillOption(entry.name, entry.description, selected == entry.name) { choose(entry.name) }
            }
        }
    }
}

@Composable
private fun SkillOption(name: String, description: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (description.isBlank()) null else {
            { Text(description, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        },
        trailingContent = { if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick))
}
