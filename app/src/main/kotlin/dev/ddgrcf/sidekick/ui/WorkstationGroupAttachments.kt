package dev.ddgrcf.sidekick.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.data.GroupUploadReceipt
import dev.ddgrcf.sidekick.data.toUiMedia
import dev.ddgrcf.sidekick.groups.GroupAttachments
import dev.ddgrcf.sidekick.groups.R as GroupR
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.proto.v1.MediaPart
import dev.ddgrcf.sidekick.vm.MediaKind
import dev.ddgrcf.sidekick.vm.PendingAttachment
import kotlinx.coroutines.*
import java.io.File

/** 每次进入一个群创建一份。只在发送时上传，未发送的草稿留在手机本地。 */
internal class WorkstationGroupAttachments(
    private val sendItem: suspend (PendingAttachment, GroupUploadReceipt, (Int) -> Unit) -> String,
    private val fetchItem: suspend (MediaPart, (Long, Long) -> Unit) -> File,
) : GroupAttachments {
    private val items = mutableStateListOf<PendingAttachment>()
    private val receipts = mutableMapOf<String, GroupUploadReceipt>()
    override val draftKeys get() = items.map { it.id }
    override var selecting by mutableStateOf(false)
        private set

    @Composable override fun Picker(enabled: Boolean) {
        val context = LocalContext.current
        val notice = rememberSessionNotice()
        val scope = rememberCoroutineScope()
        var open by remember { mutableStateOf(false) }
        val launcher = rememberLauncherForActivityResult(remember { ActivityResultContracts.StartActivityForResult() }) { result ->
            val uris = ActivityResultContracts.OpenMultipleDocuments().parseResult(result.resultCode, result.data)
                .distinct().filterNot { uri -> items.any { it.uri == uri.toString() } }
            if (items.size + uris.size > 6) {
                notice(tr(GroupR.string.group_attachment_limit))
            } else if (uris.isNotEmpty()) {
                selecting = true
                scope.launch {
                    try {
                        val picked = withContext(Dispatchers.IO) {
                            uris.map { resolvePendingAttachment(context, it, null, "application/octet-stream") }
                        }
                        addPicked(picked)?.let { notice(tr(it)) }
                    } finally { selecting = false }
                }
            }
        }
        Box {
            IconButton({ open = true }, enabled = enabled && !selecting && items.size < 6) {
                Icon(Icons.Rounded.Add, tr(R.string.docklet_add_attachment))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                MediaKind.entries.forEach { kind ->
                    DropdownMenuItem(text = { Text(kind.label) }, leadingIcon = { Icon(kind.icon, null) }, onClick = {
                        open = false
                        selecting = true
                        scope.launch {
                            try {
                                val intent = withContext(Dispatchers.IO) { visualPickerIntent(context, kind) }
                                launcher.launch(intent)
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { notice(tr(R.string.docklet_could_not_open_picker_check_your)) }
                            finally { selecting = false }
                        }
                    })
                }
            }
        }
    }

    @Composable override fun Draft(enabled: Boolean) {
        var preview by remember { mutableStateOf<AttachmentSource?>(null) }
        if (items.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, top = 8.dp, end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEach { file ->
                    key(file.id) {
                        PendingAttachmentChip(file, enabled = enabled, onRemove = { remove(file) }, onPreview = {
                            preview = AttachmentSource(Uri.parse(file.uri), file.name, file.mimeType)
                        })
                    }
                }
            }
        }
        preview?.let { AttachmentPreview(it) { preview = null } }
    }

    internal fun addPicked(picked: List<PendingAttachment>): Int? {
        if (items.size + picked.size > 6) return GroupR.string.group_attachment_limit
        if (picked.any { it.sizeBytes > 16L * 1024 * 1024 }) return R.string.docklet_attachments_must_be_16_mib_or
        items.addAll(picked)
        return null
    }

    internal fun remove(file: PendingAttachment) {
        items.removeAll { it.id == file.id }
        receipts.remove(file.id)
    }

    override suspend fun upload(): List<String> {
        val ids = items.toList().mapIndexed { index, item ->
            currentCoroutineContext().ensureActive()
            val receipt = receipts.getOrPut(item.id) { GroupUploadReceipt() }
            try {
                items[index] = item.copy(uploadPercent = 0, uploadFailed = false)
                sendItem(item, receipt) { percent ->
                    items[index] = item.copy(uploadPercent = percent, uploadFailed = false)
                }.also { items[index] = item.copy(uploadPercent = null, uploadFailed = false) }
            } catch (e: Exception) {
                items[index] = item.copy(uploadPercent = null, uploadFailed = e !is CancellationException)
                throw e
            }
        }
        // 大文件上传期间，排在前面的回执也可能过期。下一次只需补传失效的项。
        check(receipts.values.all { it.valid })
        return ids
    }

    override fun invalidateReceipts() = receipts.clear()

    override fun clear() {
        invalidateReceipts()
        items.clear()
    }

    @Composable override fun Message(part: MediaPart) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        if (!part.media_id.startsWith("agf-") || part.size_bytes !in 1L..(16L * 1024 * 1024)) {
            Text(part.filename)
            return
        }
        val media = remember(part) { part.toUiMedia() }
        val notice = rememberSessionNotice()
        var file by remember { mutableStateOf<File?>(null) }
        var progress by remember { mutableStateOf<Pair<Long, Long>?>(null) }
        var failed by remember { mutableStateOf<String?>(null) }
        var preview by remember { mutableStateOf<AttachmentSource?>(null) }
        var job by remember { mutableStateOf<Job?>(null) }
        var open by remember { mutableStateOf(false) }
        fun fetch(show: Boolean) {
            if (show) open = true
            if (job?.isActive == true) return
            failed = null
            job = scope.launch {
                progress = 0L to part.size_bytes
                try {
                    val local = file?.takeIf { it.exists() } ?: fetchItem(part) { n, total -> progress = n to total }
                    file = local
                    if (open) preview = checkNotNull(localAttachment(context, local, media.name, media.mimeType))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    failed = tr(R.string.docklet_download_failed)
                    if (open) notice(tr(R.string.docklet_download_failed))
                } finally { progress = null; open = false }
            }
        }
        MediaPartCard(media, file?.absolutePath, progress, failed, onAutoFetch = { fetch(false) },
            onOpenImage = { fetch(true) }, onOpenVideo = { fetch(true) }, onOpenFile = { fetch(true) },
            onDismissDownloadError = { failed = null }, onCancelFileDownload = { job?.cancel() },
            onMediaSaved = { message, _, _ -> notice(message) })
        if (open && progress != null && media.kind in listOf("image", "video")) LinearProgressIndicator(Modifier.fillMaxWidth())
        preview?.let { AttachmentPreview(it) { preview = null } }
    }
}
