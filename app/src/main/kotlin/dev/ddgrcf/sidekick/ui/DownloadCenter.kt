package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Check
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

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
                val p = item.progress
                val progressModifier = Modifier.size(24.dp).semantics { contentDescription = tr(R.string.docklet_view_download_progress) }
                if (p.total > 0) CircularProgressIndicator(
                    progress = { p.percent / 100f }, modifier = progressModifier, strokeWidth = 2.dp,
                ) else CircularProgressIndicator(progressModifier, strokeWidth = 2.dp)
            }
            saved -> Icon(Icons.Rounded.Check, tr(R.string.docklet_saved_view_file), tint = MaterialTheme.colorScheme.primary)
            item != null -> Icon(ActionIcons.Refresh, tr(R.string.docklet_view_unfinished_downloads))
            else -> Icon(Icons.Rounded.Download, tr(R.string.docklet_download_to_phone), tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (show && item != null) DownloadSheet(store, item) { show = false }
}

data class DownloadNotice(val row: DownloadRow, val message: String? = null) {
    val text: String get() {
        message?.let { return it }
        val name = safeDisplayName(row.request.name).take(48)
        val error = row.progress.error ?: return tr(R.string.docklet_saved_2, name)
        return "$name · ${humanizeTransferError(error).take(72)}"
    }
    val action: String? get() = when {
        message != null -> null
        row.progress.error == null -> tr(R.string.docklet_view)
        row.record.outsideWorkspace -> tr(R.string.docklet_please_resend)
        else -> tr(R.string.docklet_retry)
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
                item.record.outsideWorkspace -> requestResend(tr(R.string.docklet_place_in_the_current_workspace_and, item.request.name))
                item.progress.error != null -> store?.start(item.request)
                else -> details = item
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadSheet(store: Downloads, item: DownloadRow, dismiss: () -> Unit) {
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
    val mime = inferMediaMime(req.name, req.mime)
    val contract = remember(mime) { androidx.activity.result.contract.ActivityResultContracts.CreateDocument(mime) }
    val saveCopy = androidx.activity.compose.rememberLauncherForActivityResult(
        contract,
    ) { destination -> if (destination != null) store.saveCopy(item, destination, notifyUser) }
    val scope = rememberCoroutineScope()
    var preview by remember(item.key) { mutableStateOf<AttachmentSource?>(null) }
    preview?.let { source -> AttachmentPreview(source) { preview = null } }
    fun launch(share: Boolean) {
        scope.launch resolve@{
            val local = store.localUri(item.record)
            if (store.rows.value.none { it.record == item.record }) return@resolve
            if (local == null) {
                notifyUser(tr(R.string.docklet_file_expired_download_it_again))
                return@resolve
            }
            val source = AttachmentSource(local, req.name, mime)
            if (share) source.share(context)?.let(notifyUser) else preview = source
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Text(
            if (item.phase == DownloadPhase.DOWNLOADING) transferProgressLabel(p.bytes, p.total, p.bytesPerSec) else item.status,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = if (p.error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
        if (p.active) TransferProgressBar(p.bytes, p.total, modifier = Modifier.fillMaxWidth())
        if (expanded && item.record.uri.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Button({ launch(false) }, Modifier.fillMaxWidth()) {
                Text(if (isApkMedia(mime, req.name)) tr(R.string.docklet_install) else tr(R.string.docklet_open_file))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ launch(true) }, Modifier.weight(1f)) { Text(tr(R.string.docklet_share)) }
                OutlinedButton({ saveCopy.launch(safeDisplayName(req.name)) }, Modifier.weight(1f)) { Text(tr(R.string.docklet_save_as)) }
            }
            if (isApkMedia(mime, req.name)) {
                TextButton({ store.start(req) }, Modifier.fillMaxWidth()) { Text(tr(R.string.docklet_download_again)) }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            when {
                p.active -> {
                    if (item.phase != DownloadPhase.SAVING) {
                        TextButton({ store.pause(item) }) { Text(tr(R.string.docklet_pause)) }
                        TextButton({ store.remove(item) }) { Text(tr(R.string.docklet_cancel)) }
                    }
                }
                item.record.uri.isNotEmpty() -> {
                    if (isApkMedia(mime, req.name)) {
                        TextButton({ store.start(req) }) { Text(tr(R.string.docklet_download_again)) }
                    }
                    TextButton({ launch(false) }) { Text(if (isApkMedia(mime, req.name)) tr(R.string.docklet_install) else tr(R.string.docklet_open)) }
                    TextButton({ launch(true) }) { Text(tr(R.string.docklet_share)) }
                    TextButton({ saveCopy.launch(safeDisplayName(req.name)) }) { Text(tr(R.string.docklet_save_as)) }
                }
                item.progress.localPath.isNotEmpty() -> {
                    TextButton({ launch(false) }) { Text(if (isApkMedia(mime, req.name)) tr(R.string.docklet_install) else tr(R.string.docklet_open)) }
                    TextButton({ saveCopy.launch(safeDisplayName(req.name)) }) { Text(tr(R.string.docklet_choose_save_location)) }
                }
                else -> {
                    if (!item.record.outsideWorkspace) {
                        TextButton({ store.start(req) }) { Text(if (p.error == null) tr(R.string.docklet_resume) else tr(R.string.docklet_retry)) }
                    }
                    TextButton({ store.remove(item) }) { Text(tr(R.string.docklet_remove)) }
                }
            }
        }
    }
}

private enum class DownloadFilter(val label: Int) {
    ALL(R.string.docklet_all),
    SESSION(R.string.docklet_this_session),
    DOWNLOADING(R.string.docklet_downloading),
    PENDING(R.string.docklet_pending),
    COMPLETED(R.string.docklet_completed),
}

@Composable
internal fun ColumnScope.DownloadList() {
    val session = LocalDownloads.current ?: return
    val store = session.store
    val rows by store.rows.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(DownloadFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    val visible = rows.filter {
        it.request.name.contains(query.trim(), true) && when (filter) {
            DownloadFilter.SESSION -> it.request.session == session.session && it.request.bridge == session.bridge
            DownloadFilter.DOWNLOADING -> it.progress.active
            DownloadFilter.COMPLETED -> it.record.uri.isNotEmpty()
            DownloadFilter.PENDING -> !it.progress.active && it.record.uri.isEmpty()
            DownloadFilter.ALL -> true
        }
    }
    SidekickSearchField(
        value = query,
        onValueChange = { query = it },
        placeholder = tr(R.string.docklet_search_filenames),
        modifier = Modifier.fillMaxWidth(),
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(DownloadFilter.entries.toList()) {
            FilterChip(filter == it, { filter = it }, { Text(tr(it.label)) })
        }
    }
    val pausable = visible.filter { it.progress.active && it.phase != DownloadPhase.SAVING }
    val resumable = visible.filter { !it.record.outsideWorkspace && !it.progress.active && it.record.uri.isEmpty() && it.progress.localPath.isBlank() }
    val completed = visible.filter { it.record.uri.isNotEmpty() }
    if (pausable.size > 1 || resumable.size > 1 || completed.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (pausable.size > 1) item {
                TextButton(
                    onClick = { pausable.forEach(store::pause) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) { Text(quantity(R.plurals.docklet_pause_items, pausable.size)) }
            }
            if (resumable.size > 1) item {
                TextButton(
                    onClick = { resumable.forEach { store.start(it.request) } },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) { Text(quantity(R.plurals.docklet_resume_items, resumable.size)) }
            }
            if (completed.isNotEmpty()) item {
                TextButton(
                    onClick = { store.clearCompleted(completed.map { it.key }.toSet()) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text(quantity(R.plurals.docklet_clear_completed_records, completed.size))
                }
            }
        }
    }
    if (visible.isEmpty()) Text(if (rows.isEmpty()) tr(R.string.docklet_no_download_history) else tr(R.string.docklet_no_matching_downloads), Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally).padding(vertical = 32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    LazyColumn(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(visible, key = { it.key }) { item ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(item.request.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (item.request.path.isNotEmpty() && !item.progress.active &&
                            (item.record.uri.isNotBlank() || item.record.cache.isNotBlank())
                        ) {
                            IconButton({ store.start(item.request) }) {
                                Icon(ActionIcons.Refresh, contentDescription = tr(R.string.docklet_download_again))
                            }
                        }
                    }
                    DownloadControls(store, item)
                }
            }
        }
    }
}
