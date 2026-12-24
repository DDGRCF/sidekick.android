package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.proto.v1.ModelOption

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RigModels(
    models: List<ModelOption>, current: String, onDismiss: () -> Unit, onSelect: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<ModelOption?>(null) }
    val visible = models.filter { it.id.contains(query.trim(), ignoreCase = true) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp)) {
            Text(tr(R.string.rig_models), style = MaterialTheme.typography.titleLarge)
            Text(tr(R.string.rig_models_info), Modifier.padding(vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (models.size > 6) OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text(tr(R.string.rig_models_search)) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            if (visible.isEmpty()) Text(tr(R.string.rig_models_empty), Modifier.padding(vertical = 16.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(visible, key = { it.id }) { model ->
                    ListItem(
                        headlineContent = { Text(model.name) },
                        supportingContent = { Text(if (model.id.startsWith("pi:")) "Pi · ${model.provider}" else model.provider) },
                        trailingContent = {
                            if (model.id == current) Icon(Icons.Rounded.CheckCircle, tr(R.string.rig_models_current),
                                tint = MaterialTheme.colorScheme.primary)
                        },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = Modifier.clickable { if (model.id == current) onDismiss() else pending = model },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    pending?.let { model ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("${model.provider} · ${model.name}") },
            text = { Text(tr(R.string.rig_models_confirm)) },
            confirmButton = {
                TextButton(enabled = models.any { it.id == model.id }, onClick = { onSelect(model.id) }) {
                    Text(tr(R.string.rig_models_switch))
                }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(tr(R.string.rig_close)) } },
        )
    }
}
