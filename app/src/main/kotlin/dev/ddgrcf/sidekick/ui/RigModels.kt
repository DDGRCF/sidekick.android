package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.proto.v1.RigModelCatalog
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

private enum class ModelAction(val wire: String, val label: Int) {
    Import("import_model", R.string.rig_models_import_use),
    Select("select_model", R.string.rig_models_switch),
    Remove("remove_model", R.string.rig_models_remove),
}

private data class ModelChange(val action: ModelAction, val id: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RigModels(
    data: RigModelCatalog, current: String, onRefresh: () -> Unit, onDismiss: () -> Unit, onChange: (String, String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(data.models.isEmpty() && data.unavailable_model_ids.isEmpty()) }
    var pending by remember { mutableStateOf<ModelChange?>(null) }
    val models = if (importing) data.importable_models else data.models
    val needle = query.trim()
    val visible = models.filter {
        needle.isEmpty() ||
            it.id.contains(needle, ignoreCase = true) ||
            it.name.contains(needle, ignoreCase = true) ||
            it.provider.contains(needle, ignoreCase = true)
    }.sortedByDescending { it.current }
    val missing = if (importing) emptyList() else data.unavailable_model_ids.filter { it.contains(needle, true) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(if (importing) R.string.rig_models_discovered else R.string.rig_models),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, tr(R.string.rig_models_scan)) }
            }
            if (!importing || data.models.isNotEmpty() || data.unavailable_model_ids.isNotEmpty()) {
                TextButton(onClick = { importing = !importing; query = ""; if (importing) onRefresh() }) {
                    Icon(if (importing) Icons.Rounded.CheckCircle else Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(if (importing) R.string.rig_models_imported else R.string.rig_models_import))
                }
            }
            if (importing) Text(tr(R.string.rig_models_info), Modifier.padding(vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (models.size > 6 || query.isNotEmpty()) OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, tr(R.string.rig_skill_reset))
                    }
                },
                placeholder = { Text(tr(R.string.rig_models_search)) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
            if (visible.isEmpty() && missing.isEmpty()) {
                Text(tr(if (importing && query.isEmpty()) R.string.rig_models_none else R.string.rig_models_empty),
                    Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                itemsIndexed(visible, key = { _, it -> it.id }) { idx, model ->
                    val isCurrent = !importing && model.id == current
                    if (idx > 0 && !isCurrent) HorizontalDivider(
                        thickness = 0.5.dp,
                        color = SidekickThemeExtras.colors.hairline,
                    )
                    ListItem(
                        headlineContent = { Text(model.name) },
                        supportingContent = { Text(if (model.id.startsWith("pi:")) "Pi · ${model.provider}" else model.provider) },
                        leadingContent = {
                            when {
                                importing -> Icon(Icons.Rounded.AddCircleOutline, null)
                                isCurrent -> Icon(Icons.Rounded.CheckCircle, tr(R.string.rig_models_current),
                                    tint = MaterialTheme.colorScheme.primary)
                                else -> Icon(Icons.Rounded.RadioButtonUnchecked, null)
                            }
                        },
                        trailingContent = {
                            if (!importing) RemoveModel { pending = ModelChange(ModelAction.Remove, model.id) }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (isCurrent) Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                                else Modifier
                            )
                            .clickable {
                                when {
                                    importing -> pending = ModelChange(ModelAction.Import, model.id)
                                    isCurrent -> onDismiss()
                                    else -> pending = ModelChange(ModelAction.Select, model.id)
                                }
                            },
                    )
                }
                itemsIndexed(missing, key = { _, it -> it }) { idx, id ->
                    if (idx > 0 || visible.isNotEmpty()) HorizontalDivider(
                        thickness = 0.5.dp,
                        color = SidekickThemeExtras.colors.hairline,
                    )
                    ListItem(headlineContent = { Text(id) },
                        supportingContent = { Text(tr(R.string.rig_models_unavailable)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        trailingContent = { RemoveModel { pending = ModelChange(ModelAction.Remove, id) } })
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    pending?.let { change ->
        val removing = change.action == ModelAction.Remove
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(change.id.removePrefix("pi:")) },
            text = { Text(tr(if (removing) R.string.rig_models_remove_confirm else R.string.rig_models_confirm)) },
            confirmButton = {
                TextButton(enabled = models.any { it.id == change.id } || (removing && change.id in missing),
                    onClick = { onChange(change.action.wire, change.id) }) { Text(tr(change.action.label)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(tr(R.string.rig_close)) } },
        )
    }
}

@Composable
private fun RemoveModel(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Rounded.RemoveCircleOutline, tr(R.string.rig_models_remove)) }
}
