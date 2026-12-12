package dev.ddgrcf.sidekick.ui

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.MediaKind
import dev.ddgrcf.sidekick.vm.PendingAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ChatFileSource(val label: String) {
    ALL("全部"),
    WECHAT("微信"),
    QQ("QQ"),
    FEISHU("飞书"),
    DOWNLOADS("下载"),
}

data class DiscoveredChatFile(
    val id: String,
    val name: String,
    val uri: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mimeType: String,
    val kind: MediaKind,
    val source: ChatFileSource,
    val dirHint: String,
)

data class ChatFileScanResult(
    val files: List<DiscoveredChatFile> = emptyList(),
)

private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic")
private val VIDEO_EXTS = setOf("mp4", "mov", "webm", "mkv", "avi", "3gp")
private val AUDIO_EXTS = setOf("mp3", "m4a", "wav", "ogg", "opus", "aac", "flac")

fun inferMediaKind(mimeType: String, filename: String): MediaKind {
    val m = mimeType.lowercase(Locale.ROOT)
    val ext = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return when {
        m.startsWith("image/") || ext in IMAGE_EXTS -> MediaKind.IMAGE
        m.startsWith("video/") || ext in VIDEO_EXTS -> MediaKind.VIDEO
        m.startsWith("audio/") || ext in AUDIO_EXTS -> MediaKind.AUDIO
        else -> MediaKind.FILE
    }
}

fun inferMimeTypeFromName(filename: String, fallback: String = "application/octet-stream"): String {
    return when (filename.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "mp4" -> "video/mp4"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "pdf" -> "application/pdf"
        "txt", "log", "py", "go", "kt", "ts", "js", "lua", "sh", "rs", "c", "cpp", "java" -> "text/plain"
        "md" -> "text/markdown"
        "json" -> "application/json"
        "yaml", "yml" -> "text/yaml"
        "csv" -> "text/csv"
        "xml" -> "application/xml"
        "html", "htm" -> "text/html"
        "zip" -> "application/zip"
        "tar" -> "application/x-tar"
        "gz" -> "application/gzip"
        "7z" -> "application/x-7z-compressed"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        else -> fallback
    }
}

fun classifyChatFileSource(pathOrRelative: String): ChatFileSource {
    val norm = pathOrRelative.replace('\\', '/').lowercase(Locale.ROOT)
    return when {
        norm.contains("/weixin") || norm.contains("com.tencent.mm") || norm.contains("micromsg") || norm.contains("wechat") ->
            ChatFileSource.WECHAT
        norm.contains("/qq") || norm.contains("qqfile_recv") || norm.contains("com.tencent.mobileqq") || norm.contains("timfile_recv") ->
            ChatFileSource.QQ
        norm.contains("/lark") || norm.contains("/feishu") || norm.contains("com.ss.android.lark") ->
            ChatFileSource.FEISHU
        else -> ChatFileSource.DOWNLOADS
    }
}

/**
 * Persisted SAF directory grants (ACTION_OPEN_DOCUMENT_TREE). The user explicitly
 * grants access to one directory at a time (e.g. Download/WeiXin) — the app never
 * requests MANAGE_EXTERNAL_STORAGE, because scanning every file on the phone is
 * wildly disproportionate for picking an attachment and is a Google Play policy risk.
 */
object SafTreeGrants {
    private const val PREFS = "chat_file_explorer_grants"
    private const val KEY_TREES = "tree_uris"

    fun list(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_TREES, emptySet())
            ?.toList()
            .orEmpty()

    fun add(context: Context, treeUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cur = prefs.getStringSet(KEY_TREES, emptySet())?.toMutableSet() ?: mutableSetOf()
        cur.add(treeUri.toString())
        prefs.edit().putStringSet(KEY_TREES, cur).apply()
    }
}

fun buildSafInitialUri(source: ChatFileSource): Uri {
    val rel = when (source) {
        ChatFileSource.WECHAT -> "primary:Download/WeiXin"
        ChatFileSource.QQ -> "primary:Download/QQ"
        ChatFileSource.FEISHU -> "primary:Download/Lark"
        ChatFileSource.ALL, ChatFileSource.DOWNLOADS -> "primary:Download"
    }
    return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", rel)
}

private val childColumns = arrayOf(
    Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
    Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
)

private data class GrantedFolder(val id: String, val name: String, val depth: Int)

// Read names, types, sizes and timestamps together. DocumentFile getters each issue
// a separate provider query, including for files we will eventually filter out.
internal suspend fun scanSafTree(
    context: Context,
    tree: Uri,
    maxBytes: Long,
    out: LinkedHashMap<String, DiscoveredChatFile>,
    onDirectory: suspend () -> Unit,
) {
    val rootId = DocumentsContract.getTreeDocumentId(tree)
    val queue = ArrayDeque<GrantedFolder>()
    queue.add(GrantedFolder(rootId, rootId.substringAfterLast('/').substringAfterLast(':'), 0))
    val visited = mutableSetOf<String>()
    val job = currentCoroutineContext()
    while (queue.isNotEmpty()) {
        job.ensureActive()
        val folder = queue.removeFirst()
        if (!visited.add(folder.id)) continue
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder.id)
        try {
            context.contentResolver.query(children, childColumns, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
                val typeCol = cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(Document.COLUMN_SIZE)
                val timeCol = cursor.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    job.ensureActive()
                    val name = cursor.getString(nameCol) ?: continue
                    if (name.isBlank() || name.startsWith(".")) continue
                    val id = cursor.getString(idCol) ?: continue
                    val type = cursor.getString(typeCol).orEmpty()
                    if (type == Document.MIME_TYPE_DIR) {
                        if (folder.depth < 3) queue.add(GrantedFolder(id, name, folder.depth + 1))
                        continue
                    }
                    val size = cursor.getLong(sizeCol)
                    if (size !in 1..maxBytes) continue
                    val key = "${name.lowercase(Locale.ROOT)}::$size"
                    if (key in out) continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()
                    val mime = type.ifBlank { inferMimeTypeFromName(name) }
                    val src = classifyChatFileSource("/$id/$name")
                    out[key] = DiscoveredChatFile(
                        id = uri, name = name, uri = uri, sizeBytes = size,
                        lastModifiedMs = if (timeCol >= 0) cursor.getLong(timeCol) else 0L,
                        mimeType = mime, kind = inferMediaKind(mime, name), source = src,
                        dirHint = folder.name.ifBlank { src.label },
                    )
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            // One missing or revoked child directory need not hide the other grants.
            continue
        }
        onDirectory()
    }
}

suspend fun scanChatAppFiles(
    context: Context,
    maxBytes: Long = 16L * 1024 * 1024,
    onFirstPage: suspend (ChatFileScanResult) -> Unit = {},
): ChatFileScanResult = withContext(Dispatchers.IO) {
    val results = LinkedHashMap<String, DiscoveredChatFile>()
    val job = currentCoroutineContext()

    // 1. MediaStore: files the IM apps exported into shared storage (Download/WeiXin,
    //    Pictures/QQ, ...). Needs no permissions on the Downloads collection and is
    //    the common path for received documents on Android 10+.
    runCatching {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            MediaStore.MediaColumns.DATA
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            relCol,
        )
        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
            val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
            val relIdx = cursor.getColumnIndex(relCol)
            var count = 0
            while (count < 250 && cursor.moveToNext()) {
                job.ensureActive()
                count++
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                if (name.isBlank() || name.startsWith(".")) continue
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                if (size <= 0L || size > maxBytes) continue
                val relPath = if (relIdx >= 0) cursor.getString(relIdx).orEmpty() else ""
                val src = classifyChatFileSource(relPath)
                val dedupKey = "${name.lowercase(Locale.ROOT)}::$size"
                if (dedupKey in results) continue
                val rowId = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                val itemUri = ContentUris.withAppendedId(collection, rowId).toString()
                val modSec = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                val rawMime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                val mime = rawMime.ifBlank { inferMimeTypeFromName(name) }
                results[dedupKey] = DiscoveredChatFile(
                    id = itemUri,
                    name = name,
                    uri = itemUri,
                    sizeBytes = size,
                    lastModifiedMs = modSec * 1000L,
                    mimeType = mime,
                    kind = inferMediaKind(mime, name),
                    source = src,
                    dirHint = relPath.trimEnd('/').substringAfterLast('/', src.label),
                )
            }
        }
    }

    job.ensureActive()
    fun page() = ChatFileScanResult(results.values.sortedByDescending { it.lastModifiedMs }.take(200))
    var published = false
    suspend fun publishOnce() {
        if (published || results.isEmpty()) return
        published = true
        onFirstPage(page())
    }
    val grants = SafTreeGrants.list(context)
    if (grants.isNotEmpty()) publishOnce()
    for (treeStr in grants) {
        val tree = Uri.parse(treeStr)
        if (DocumentsContract.isTreeUri(tree)) scanSafTree(context, tree, maxBytes, results, ::publishOnce)
    }
    page()
}

fun DiscoveredChatFile.toPendingAttachment(): PendingAttachment = PendingAttachment(
    id = UUID.randomUUID().toString(),
    uri = uri,
    name = name,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    kind = kind,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatAppFileExplorerSheet(
    onDismiss: () -> Unit,
    onSelectFiles: (List<PendingAttachment>) -> Unit,
    onOpenSystemPicker: () -> Unit,
    initialFilesForTest: ChatFileScanResult? = null,
) {
    val context = LocalContext.current
    val extras = SidekickThemeExtras.colors
    var selected by remember { mutableStateOf(emptyMap<String, DiscoveredChatFile>()) }
    var selectedSource by rememberSaveable { mutableStateOf(ChatFileSource.ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(initialFilesForTest == null) }
    var scanResult by remember(initialFilesForTest) {
        mutableStateOf(initialFilesForTest ?: ChatFileScanResult())
    }

    // Directory-scoped SAF grant picker, handled inside the sheet: the granted tree
    // is persisted and the scan refreshes, so the user never leaves the explorer.
    val scope = rememberCoroutineScope()
    val treePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            scope.launch {
                withContext(Dispatchers.IO) { SafTreeGrants.add(context, treeUri) }
                refreshNonce++
            }
        }
    }

    fun launchTreeGrant() {
        runCatching {
            treePicker.launch(buildSafInitialUri(selectedSource))
        }
    }

    LaunchedEffect(refreshNonce, initialFilesForTest) {
        if (initialFilesForTest != null) {
            scanResult = initialFilesForTest
            loading = false
            return@LaunchedEffect
        }
        loading = true
        scanResult = scanChatAppFiles(context) { first ->
            withContext(Dispatchers.Main.immediate) {
                if (scanResult.files.isEmpty()) scanResult = first
            }
        }
        loading = false
    }

    val filtered = remember(scanResult.files, selectedSource, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        scanResult.files.filter { file ->
            val srcOk = selectedSource == ChatFileSource.ALL || file.source == selectedSource
            val qOk = q.isEmpty() || file.name.lowercase(Locale.ROOT).contains(q) ||
                file.dirHint.lowercase(Locale.ROOT).contains(q)
            srcOk && qOk
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .testTag("chat_file_explorer_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "聊天与本地文件",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (selected.isNotEmpty()) {
                    Button(onClick = { onSelectFiles(selected.values.map { it.toPendingAttachment() }) }) {
                        Text("添加 (${selected.size})")
                    }
                } else if (loading && scanResult.files.isNotEmpty()) {
                    CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
                } else IconButton(onClick = { refreshNonce++ }, enabled = !loading) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新文件列表",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(ChatFileSource.entries, key = { it.name }) { src ->
                    val count = if (src == ChatFileSource.ALL) {
                        scanResult.files.size
                    } else {
                        scanResult.files.count { it.source == src }
                    }
                    FilterChip(
                        selected = selectedSource == src,
                        onClick = { selectedSource = src },
                        label = {
                            Text(if (count > 0) "${src.label} ($count)" else src.label)
                        },
                        modifier = Modifier.testTag("chat_file_source_${src.name.lowercase(Locale.ROOT)}"),
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("搜索微信 / QQ / 飞书文件名…") },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空搜索",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { launchTreeGrant() },
                    modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                ) {
                    Text(
                        text = "按目录授权更多位置",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            if (loading && filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp)
                }
            } else if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = "未找到符合条件的文件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "支持 ≤ 16 MiB 的文档与媒体，可按目录授权",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { launchTreeGrant() },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("按目录授权")
                        }
                        OutlinedButton(
                            onClick = onOpenSystemPicker,
                            enabled = selected.isEmpty(),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("系统文件选择器")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 340.dp)
                        .testTag("chat_file_explorer_list"),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(filtered, key = { it.id }) { file ->
                        val icon = when (file.kind) {
                            MediaKind.IMAGE -> Icons.Rounded.Image
                            MediaKind.VIDEO -> Icons.Rounded.Videocam
                            MediaKind.AUDIO -> Icons.Rounded.AudioFile
                            MediaKind.FILE -> Icons.Rounded.Description
                        }
                        Surface(
                            onClick = {
                                selected = if (file.uri in selected) selected - file.uri else selected + (file.uri to file)
                            },
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val timeStr = remember(file.lastModifiedMs) {
                                        if (file.lastModifiedMs > 0L) {
                                            SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
                                                .format(Date(file.lastModifiedMs))
                                        } else {
                                            ""
                                        }
                                    }
                                    val sub = buildList {
                                        add(file.source.label)
                                        if (file.dirHint.isNotBlank() && file.dirHint != file.source.label) {
                                            add(file.dirHint)
                                        }
                                        add(formatExplorerSize(file.sizeBytes))
                                        if (timeStr.isNotBlank()) add(timeStr)
                                    }.joinToString(" · ")
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                androidx.compose.material3.Checkbox(checked = file.uri in selected, onCheckedChange = null)
                            }
                        }
                        HairlineDivider(Modifier.padding(start = 34.dp))
                    }
                }
                if (selected.isEmpty()) Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onOpenSystemPicker,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("浏览其他目录…")
                    }
                }
            }
        }
    }
}

private fun formatExplorerSize(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KiB"
    else -> String.format(Locale.US, "%.1f MiB", bytes / (1024.0 * 1024.0))
}
