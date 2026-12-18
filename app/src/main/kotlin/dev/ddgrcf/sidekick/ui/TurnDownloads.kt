package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.vm.FileDownloadUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Link parsing depends on the turn and working directory, never on bytes downloaded. */
@Composable
internal fun rememberTurnDownloads(
    items: List<ChatItem>, downloads: Map<String, FileDownloadUi>, cwd: String,
): Map<String?, List<FileDownloadUi>> {
    if (downloads.values.none { it.active }) return emptyMap()
    val locations by produceState<Map<String, String>>(emptyMap(), items, cwd) {
        value = withContext(Dispatchers.Default) {
            val index = mutableMapOf<String, String>()
            for (item in items) {
                ensureActive()
                val (text, paths) = turnTextAndMediaPaths(item)
                for (path in paths) index[path] = item.key
                for (path in downloadLinks(text, cwd)) index[path] = item.key
            }
            index
        }
    }
    return remember(locations, downloads, cwd) {
        downloads.values.filter { it.active }.groupBy { locations[absoluteDownloadPath(it.relPath, cwd)] }
    }
}

private fun turnTextAndMediaPaths(item: ChatItem): Pair<String, List<String>> = when (item) {
    is ChatItem.Turn -> when (val turn = item.turn) {
        is ChatTurn.User -> turn.textParts.joinToString("\n") { it.text } to turn.mediaParts.map { it.path }
        is ChatTurn.Assistant -> turn.textBlocks.joinToString("\n") to turn.mediaParts.map { it.path }
        is ChatTurn.SystemEvent -> turn.detail to emptyList()
    }
    ChatItem.Live -> "" to emptyList()
    is ChatItem.Optimistic -> item.message.text to emptyList()
}

@Composable
internal fun DownloadProgressUnderTurn(
    downloads: List<FileDownloadUi>,
    onCancel: (String) -> Unit,
) {
    for (download in downloads) {
        androidx.compose.runtime.key(download.relPath) {
            TransferProgressRow(
                bytes = download.bytes,
                total = download.total,
                title = if (downloads.size > 1) download.name.ifBlank { download.relPath.substringAfterLast('/') } else null,
                onCancel = { onCancel(download.relPath) },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
    }
}
