package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.proto.v1.RigSkill
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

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
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
            Text(tr(R.string.rig_skill), style = MaterialTheme.typography.titleLarge)
            Text(tr(R.string.rig_skill_note), Modifier.padding(top = 6.dp, bottom = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (skills.size > 6) {
                OutlinedTextField(value = search, onValueChange = { search = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("rig_skill_search"),
                    placeholder = { Text(tr(R.string.rig_skill_search)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (search.isNotEmpty()) IconButton(onClick = { search = "" }) {
                            Icon(Icons.Rounded.Close, tr(R.string.rig_skill_reset))
                        }
                    })
            }
            val hairline = SidekickThemeExtras.colors.hairline
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).selectableGroup()) {
                if (query.isEmpty()) item {
                    SkillOption(tr(R.string.rig_skill_auto), "", selected.isEmpty()) { choose("") }
                }
                if (filtered.isEmpty()) item {
                    Text(tr(R.string.rig_skill_empty), Modifier.padding(vertical = 20.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                itemsIndexed(filtered, key = { _, it -> it.name }) { idx, entry ->
                    val isSelected = selected == entry.name
                    if ((idx > 0 || query.isEmpty()) && !isSelected) {
                        HorizontalDivider(thickness = 0.5.dp, color = hairline)
                    }
                    SkillOption(entry.name, entry.description, isSelected) { choose(entry.name) }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SkillOption(name: String, description: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (description.isBlank()) null else {
            { Text(description, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        },
        trailingContent = { if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (selected) Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                else Modifier
            )
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
    )
}
