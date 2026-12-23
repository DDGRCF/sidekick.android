package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun SessionRowDivider(last: Boolean = false) {
    val inset = ProjectInset + ProjectIconSlot + ProjectGap
    HairlineDivider(if (last) Modifier else Modifier.padding(start = inset))
}

/** 关联会话和后台任务共用标题、分组与列表布局，点击行为由各行决定。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> ConversationListSheet(
    title: String,
    sessionTitle: String,
    closeLabel: String,
    onDismiss: () -> Unit,
    sections: List<Pair<String, List<T>>>,
    key: (T) -> String,
    row: @Composable (T) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                if (sessionTitle.isNotBlank()) {
                    Text(sessionTitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, closeLabel) }
        }
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 16.dp)) {
            for ((label, entries) in sections) {
                if (entries.isEmpty()) continue
                item {
                    Text("$label · ${entries.size}", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                itemsIndexed(entries, key = { _, entry -> key(entry) }) { index, entry ->
                    if (index > 0) SessionRowDivider()
                    row(entry)
                }
            }
        }
    }
}
