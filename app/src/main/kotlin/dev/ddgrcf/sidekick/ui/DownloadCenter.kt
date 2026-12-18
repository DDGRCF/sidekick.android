package dev.ddgrcf.sidekick.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.data.UiPart

@Composable
internal fun DownloadAction(media: UiPart.Media) {
    val session = LocalDownloads.current ?: return
    if (media.mediaId.isBlank()) return
    val req = remember(media, session) { session.request(media) }
    val key = remember(req) { req.key }
    val store = session.store
    val rows = store.rows.collectAsStateWithLifecycle()
    val row by remember(key, store) { derivedStateOf { rows.value.find { it.key == key } } }
    val item = row
    var show by remember(key) { mutableStateOf(false) }
    val saved = item?.record?.uri?.isNotEmpty() == true
    val active = item?.progress?.active == true
    IconButton(onClick = {
        if (item == null) store.start(req) else show = true
    }) {
        when {
            active -> {
                val p = item!!.progress
                val progressModifier = Modifier.size(24.dp).semantics { contentDescription = "查看下载进度" }
                if (p.total > 0) CircularProgressIndicator(
                    progress = { p.percent / 100f }, modifier = progressModifier, strokeWidth = 2.dp,
                ) else CircularProgressIndicator(progressModifier, strokeWidth = 2.dp)
            }
            saved -> Icon(Icons.Rounded.Check, "已保存，查看文件", tint = MaterialTheme.colorScheme.primary)
            item != null -> Icon(Icons.Rounded.Refresh, "查看未完成下载")
            else -> Icon(Icons.Rounded.Download, "下载到手机", tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (show && item != null) DownloadSheet(store, item) { show = false }
}

data class DownloadNotice(val row: DownloadRow, val message: String? = null) {
    val text: String get() {
        message?.let { return it }
        val name = safeDisplayName(row.request.name).take(48)
        val error = row.progress.error ?: return "已保存 $name"
        return "$name · ${humanizeTransferError(error).take(72)}"
    }
    val action: String? get() = when {
        message != null -> null
        row.progress.error == null -> "查看"
        row.record.outsideWorkspace -> "请重发"
        else -> "重试"
    }
}

@Composable
internal fun DownloadNotifications(
    events: Flow<DownloadNotice>,
    host: SnackbarHostState,
    onRequestResend: (String) -> Unit,
) {
    val session = LocalDownloads.current
    val store = session?.store
    var details by remember(session) { mutableStateOf<DownloadRow?>(null) }
    val requestResend by rememberUpdatedState(onRequestResend)
    if (store != null) details?.let { DownloadSheet(store, it) { details = null } }
    LaunchedEffect(events, host) {
        events.collectLatest { notice ->
            val item = notice.row
            val result = host.showSnackbar(
                message = notice.text,
                actionLabel = notice.action,
                duration = if (item.progress.error != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result != SnackbarResult.ActionPerformed || store?.rows?.value?.none { it === item } == true) return@collectLatest
            when {
                item.record.outsideWorkspace -> requestResend("请把「${item.request.name}」放到当前工作区内，以附件卡片重新发送。")
                item.progress.error != null -> store?.start(item.request)
                else -> details = item
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadSheet(store: Downloads, item: DownloadRow, dismiss: () -> Unit) {
    val req = item.request
    val saved = item.record.uri.isNotEmpty()
    ModalBottomSheet(
        onDismissRequest = dismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        SessionNoticeLayer {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Icon(if (saved) Icons.Rounded.Check else Icons.Rounded.Download, null, Modifier.padding(10.dp))
                    }
                    Text(req.name, style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                DownloadControls(store, item, expanded = true)
            }
        }
    }
}

@Composable
private fun DownloadControls(store: Downloads, item: DownloadRow, expanded: Boolean = false) {
    val context = LocalContext.current
    val notifyUser = rememberSessionNotice()
    val p = item.progress
    val req = item.request
    val uri = Uri.parse(item.record.uri)
    val mime = inferMediaMime(req.name, req.mime)
    val contract = remember(mime) { androidx.activity.result.contract.ActivityResultContracts.CreateDocument(mime) }
    val saveCopy = androidx.activity.compose.rememberLauncherForActivityResult(
        contract,
    ) { destination -> if (destination != null) store.saveCopy(item, destination, notifyUser) }
    val scope = rememberCoroutineScope()
    fun launch(share: Boolean) {
        if (!share && isApkMedia(mime, req.name)) {
            scope.launch install@{
                val local = store.localUri(item.record)
                if (store.rows.value.none { it.record == item.record }) return@install
                if (local == null) notifyUser("安装包已失效，请重新下载")
                else openOrInstallMediaUri(context, local, mime, req.name)?.let(notifyUser)
            }
            return
        }
        if (!share) {
            openOrInstallMediaUri(context, uri, mime, req.name)?.let(notifyUser)
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "分享文件")) }
            .onFailure { notifyUser("无法分享，请检查文件或重新下载") }
    }
    Column(Modifier.fillMaxWidth()) {
        Text(if (item.status == "下载中") transferProgressLabel(p.bytes, p.total, p.bytesPerSec) else item.status,
            style = MaterialTheme.typography.bodySmall,
            color = if (p.error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
        if (p.active) TransferProgressBar(p.bytes, p.total, modifier = Modifier.fillMaxWidth())
        if (expanded && item.record.uri.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Button({ launch(false) }, Modifier.fillMaxWidth()) {
                Text(if (isApkMedia(mime, req.name)) "安装" else "打开文件")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ launch(true) }, Modifier.weight(1f)) { Text("分享") }
                OutlinedButton({ saveCopy.launch(safeDisplayName(req.name)) }, Modifier.weight(1f)) { Text("另存为") }
            }
            if (isApkMedia(mime, req.name)) {
                TextButton({ store.start(req) }, Modifier.fillMaxWidth()) { Text("重新下载") }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            when {
                p.active -> {
                    if (item.status != "正在保存") {
                        TextButton({ store.pause(item) }) { Text("暂停") }
                        TextButton({ store.remove(item) }) { Text("取消") }
                    }
                }
                item.record.uri.isNotEmpty() -> {
                    if (isApkMedia(mime, req.name)) {
                        TextButton({ store.start(req) }) { Text("重新下载") }
                    }
                    TextButton({ launch(false) }) { Text(if (isApkMedia(mime, req.name)) "安装" else "打开") }
                    TextButton({ launch(true) }) { Text("分享") }
                    TextButton({ saveCopy.launch(safeDisplayName(req.name)) }) { Text("另存为") }
                }
                item.progress.localPath.isNotEmpty() -> {
                    TextButton({ saveCopy.launch(safeDisplayName(req.name)) }) { Text("选择保存位置") }
                }
                else -> {
                    if (!item.record.outsideWorkspace) {
                        TextButton({ store.start(req) }) { Text(if (p.error == null) "继续" else "重试") }
                    }
                    TextButton({ store.remove(item) }) { Text("移除") }
                }
            }
        }
    }
}

@Composable
internal fun ColumnScope.DownloadList() {
    val session = LocalDownloads.current ?: return
    val store = session.store
    val rows by store.rows.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("全部") }
    var query by rememberSaveable { mutableStateOf("") }
    val visible = rows.filter {
        it.request.name.contains(query.trim(), true) && when (filter) {
            "本会话" -> it.request.session == session.session && it.request.bridge == session.bridge
            "下载中" -> it.progress.active
            "已完成" -> it.record.uri.isNotEmpty()
            "待处理" -> !it.progress.active && it.record.uri.isEmpty()
            else -> true
        }
    }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("搜索文件名") })
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(listOf("全部", "本会话", "下载中", "待处理", "已完成")) {
            FilterChip(filter == it, { filter = it }, { Text(it) })
        }
    }
    val pausable = visible.filter { it.progress.active && it.status != "正在保存" }
    val resumable = visible.filter { !it.record.outsideWorkspace && !it.progress.active && it.record.uri.isEmpty() && it.progress.localPath.isBlank() }
    val completed = visible.filter { it.record.uri.isNotEmpty() }
    if (pausable.size > 1 || resumable.size > 1 || completed.isNotEmpty()) {
        LazyRow {
            if (pausable.size > 1) item {
                TextButton({ pausable.forEach(store::pause) }) { Text("暂停 ${pausable.size} 项") }
            }
            if (resumable.size > 1) item {
                TextButton({ resumable.forEach { store.start(it.request) } }) { Text("继续 ${resumable.size} 项") }
            }
            if (completed.isNotEmpty()) item {
                TextButton({ store.clearCompleted(completed.map { it.key }.toSet()) }) {
                    Text("清除 ${completed.size} 条完成记录")
                }
            }
        }
    }
    if (visible.isEmpty()) Text(if (rows.isEmpty()) "暂无下载记录" else "暂无匹配的下载", Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally).padding(vertical = 32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(visible, key = { it.key }) { item ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(item.request.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (item.request.path.isNotEmpty() && !item.progress.active &&
                            (item.record.uri.isNotBlank() || item.record.cache.isNotBlank())
                        ) {
                            IconButton({ store.start(item.request) }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "重新下载")
                            }
                        }
                    }
                    DownloadControls(store, item)
                }
            }
        }
    }
}
