package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.sidekick.proto.v1.HostDirEntry
import dev.ddgrcf.sidekick.proto.v1.Workspace
import dev.ddgrcf.sidekick.vm.WorkspacePickerUiState

private data class HostBreadcrumbSegment(
    val label: String,
    val path: String,
    val clickable: Boolean,
)

private fun buildHostBreadcrumbs(currentPath: String, homePath: String): List<HostBreadcrumbSegment> {
    val cleanCurrent = currentPath.trimEnd('/').ifEmpty { currentPath }
    if (cleanCurrent.isBlank()) return emptyList()
    val cleanHome = homePath.trimEnd('/')
    if (cleanHome.isNotEmpty() && (cleanCurrent == cleanHome || cleanCurrent.startsWith("$cleanHome/"))) {
        val out = mutableListOf(HostBreadcrumbSegment("~", cleanHome, clickable = cleanCurrent != cleanHome))
        val rel = cleanCurrent.removePrefix(cleanHome).trimStart('/')
        if (rel.isNotEmpty()) {
            var acc = cleanHome
            val parts = rel.split('/').filter { it.isNotEmpty() }
            parts.forEachIndexed { idx, part ->
                acc = "$acc/$part"
                out += HostBreadcrumbSegment(
                    label = part,
                    path = acc,
                    clickable = idx < parts.lastIndex,
                )
            }
        }
        return out
    }
    return listOf(HostBreadcrumbSegment(cleanCurrent, cleanCurrent, clickable = false))
}

@Composable
fun WorkspaceDirectoryPickerDialog(
    state: WorkspacePickerUiState,
    existingWorkspaces: List<Workspace>,
    onDismiss: () -> Unit,
    onBrowseDir: (String) -> Unit,
    onToggleHidden: () -> Unit,
    onCreateFolder: (folderName: String, registerAsWorkspace: Boolean) -> Unit,
    onSelectCurrentDir: () -> Unit,
) {
    if (!state.visible) return

    var filterQuery by remember { mutableStateOf("") }
    var showNewFolderDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.currentPath) {
        filterQuery = ""
    }

    BackHandler(enabled = !showNewFolderDialog && state.parentPath.isNotBlank() && !state.busy) {
        onBrowseDir(state.parentPath)
    }

    val filteredDirs = remember(state.dirs, filterQuery) {
        val needle = filterQuery.trim()
        if (needle.isEmpty()) {
            state.dirs
        } else {
            state.dirs.filter { it.name.contains(needle, ignoreCase = true) }
        }
    }
    val existingCwds = remember(existingWorkspaces) {
        existingWorkspaces.map { it.cwd.trimEnd('/') }.toSet()
    }
    val cleanCurrent = state.currentPath.trimEnd('/')
    val currentAlreadyWorkspace = cleanCurrent.isNotEmpty() && cleanCurrent in existingCwds

    Dialog(
        onDismissRequest = { if (!state.busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .systemBarsPadding(),
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 4.dp,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onDismiss,
                        enabled = !state.busy,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_close_directory_picker))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr(R.string.docklet_choose_workspace_directory),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = tr(R.string.docklet_browse_computer_directories_or_create_a),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val actionColors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.secondary)
                    if (state.homePath.isNotBlank() && cleanCurrent != state.homePath.trimEnd('/')) {
                        IconButton(
                            colors = actionColors,
                            onClick = { onBrowseDir(state.homePath) },
                            enabled = !state.busy,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.Rounded.Home, contentDescription = tr(R.string.docklet_return_to_home_directory))
                        }
                    }
                    IconButton(
                        colors = actionColors,
                        onClick = onToggleHidden,
                        enabled = !state.busy,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = if (state.includeHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = if (state.includeHidden) tr(R.string.docklet_hide_hidden_directories) else tr(R.string.docklet_show_hidden_directories),
                        )
                    }
                    IconButton(
                        colors = actionColors,
                        onClick = { showNewFolderDialog = true },
                        enabled = !state.busy && state.currentPath.isNotBlank(),
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = tr(R.string.docklet_new_folder))
                    }
                }

                if (state.loading || state.busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HairlineDivider()
                }

                // Breadcrumb + parent navigation bar
                val crumbs = remember(state.currentPath, state.homePath) {
                    buildHostBreadcrumbs(state.currentPath, state.homePath)
                }
                val crumbScroll = rememberScrollState()
                LaunchedEffect(state.currentPath) {
                    crumbScroll.animateScrollTo(crumbScroll.maxValue)
                }

                if (state.currentPath.isNotBlank() || state.parentPath.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.parentPath.isNotBlank()) {
                            Surface(
                                onClick = { if (!state.busy) onBrowseDir(state.parentPath) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = tr(R.string.docklet_parent_directory),
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.secondary,
                                    )
                                    Text(
                                        text = tr(R.string.docklet_parent),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(crumbScroll),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            crumbs.forEachIndexed { idx, seg ->
                                if (idx > 0) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (seg.clickable) {
                                    Surface(
                                        onClick = { if (!state.busy) onBrowseDir(seg.path) },
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color.Transparent,
                                    ) {
                                        Text(
                                            text = seg.label,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                        )
                                    }
                                } else {
                                    Text(
                                        text = seg.label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                    HairlineDivider()
                }

                if (state.dirs.isNotEmpty() || filterQuery.isNotEmpty()) {
                    SidekickSearchField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        placeholder = tr(R.string.docklet_filter_current_directory),
                        clearContentDescription = tr(R.string.docklet_clear_filter),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                if (!state.error.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = state.error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { onBrowseDir(state.currentPath) },
                                enabled = !state.busy,
                            ) {
                                Text(tr(R.string.docklet_retry))
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when {
                        state.loading && state.dirs.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = tr(R.string.docklet_reading_computer_directory),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        filteredDirs.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp),
                                )
                                Text(
                                    text = if (filterQuery.isNotBlank()) tr(R.string.docklet_no_matching_directories) else tr(R.string.docklet_no_subfolders_in_this_directory),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = if (filterQuery.isNotBlank()) {
                                        tr(R.string.docklet_clear_the_search_term_or_use)
                                    } else {
                                        tr(R.string.docklet_select_the_current_directory_as_the)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (filterQuery.isBlank() && !state.busy && state.currentPath.isNotBlank()) {
                                    OutlinedButton(onClick = { showNewFolderDialog = true }) {
                                        Icon(
                                            imageVector = Icons.Rounded.CreateNewFolder,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(tr(R.string.docklet_create_folder_here))
                                    }
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(vertical = 4.dp),
                            ) {
                                itemsIndexed(filteredDirs, key = { _, d -> d.path }) { idx, entry ->
                                    HostDirRow(
                                        entry = entry,
                                        enabled = !state.busy,
                                        onClick = { onBrowseDir(entry.path) },
                                    )
                                    if (idx < filteredDirs.lastIndex) {
                                        HairlineDivider(Modifier.padding(start = 48.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                HairlineDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.currentPath.isNotBlank()) {
                        Text(
                            text = tr(R.string.docklet_current_directory, state.currentPath),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { showNewFolderDialog = true },
                            enabled = !state.busy && state.currentPath.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(tr(R.string.docklet_new_folder))
                        }
                        Button(
                            onClick = onSelectCurrentDir,
                            enabled = !state.busy && !state.loading && state.currentPath.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(
                                text = if (currentAlreadyWorkspace) tr(R.string.docklet_use_current_workspace) else tr(R.string.docklet_select_current_directory),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        NewWorkspaceFolderDialog(
            parentPath = state.currentPath,
            onDismiss = { showNewFolderDialog = false },
            onSubmit = { name, registerAsWorkspace ->
                showNewFolderDialog = false
                onCreateFolder(name, registerAsWorkspace)
            },
        )
    }
}

@Composable
private fun HostDirRow(
    entry: HostDirEntry,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    WorkspaceEntryRow(entry.name, Icons.Rounded.Folder, onClick, enabled, entry.is_workspace) {
        if (entry.is_workspace) {
            HostDirBadge(
                label = tr(R.string.docklet_added),
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                contentColor = MaterialTheme.colorScheme.primary,
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
            )
        }
        if (entry.is_git_repo) {
            HostDirBadge(
                label = "Git",
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                borderColor = MaterialTheme.colorScheme.outlineVariant,
            )
        }
        DirectoryArrow(tr(R.string.docklet_enter_directory))
    }
}

@Composable
internal fun WorkspaceEntryRow(
    name: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    indent: Dp = 0.dp,
    folder: Boolean = true,
    expanded: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = indent).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FileTypeIcon(name, icon, folder, expanded, highlighted)
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            trailing()
        }
    }
}

@Composable
internal fun DirectoryArrow(label: String, expanded: Boolean = false) {
    Icon(Icons.Rounded.ChevronRight, label, Modifier.size(18.dp).rotate(if (expanded) 90f else 0f),
        tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun HostDirBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        border = BorderStroke(0.8.dp, borderColor),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun NewWorkspaceFolderDialog(
    parentPath: String,
    onDismiss: () -> Unit,
    onSubmit: (folderName: String, registerAsWorkspace: Boolean) -> Unit,
) {
    var folderName by remember { mutableStateOf("") }
    val trimmed = folderName.trim()
    val validationError = when {
        trimmed.isEmpty() -> null
        trimmed == "." || trimmed == ".." -> tr(R.string.docklet_folder_name_cannot_be_or)
        trimmed.any { it == '/' || it == '\\' || it == '\u0000' } -> tr(R.string.docklet_name_cannot_contain_slashes_or_null)
        else -> null
    }
    val validName = trimmed.isNotEmpty() && validationError == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.docklet_new_folder)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (parentPath.isNotBlank()) {
                    Text(
                        text = tr(R.string.docklet_create_in, parentPath),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    singleLine = true,
                    label = { Text(tr(R.string.docklet_folder_name)) },
                    placeholder = { Text(tr(R.string.docklet_for_example_my_project)) },
                    isError = validationError != null,
                    supportingText = validationError?.let { msg -> { Text(msg) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = { onSubmit(trimmed, true) },
                    enabled = validName,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp),
                ) {
                    Text(tr(R.string.docklet_create_and_select_as_workspace))
                }
                OutlinedButton(
                    onClick = { onSubmit(trimmed, false) },
                    enabled = validName,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp),
                ) {
                    Text(tr(R.string.docklet_create_and_enter_only))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr(R.string.docklet_cancel))
            }
        },
    )
}
