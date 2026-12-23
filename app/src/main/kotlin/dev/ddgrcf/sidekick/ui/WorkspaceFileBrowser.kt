package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

import android.graphics.BitmapFactory
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image as ImageIcon
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.FileDownloadUi
import dev.ddgrcf.sidekick.vm.WorkspaceFileBrowserUi
import dev.ddgrcf.sidekick.vm.WorkspaceFileViewerUi
import dev.ddgrcf.sidekick.vm.ChangedFileUi
import dev.ddgrcf.sidekick.vm.WorkspaceTreeNode
import dev.ddgrcf.sidekick.vm.isImageRelPath
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.BoldHighlight
import dev.snipme.highlights.model.CodeHighlight
import dev.snipme.highlights.model.ColorHighlight
import dev.snipme.highlights.model.SyntaxLanguage
import dev.snipme.highlights.model.SyntaxThemes
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Text longer than this is rendered as plain monospace: highlighting it would stall the UI. */
private const val HIGHLIGHT_MAX_CHARS = 200 * 1024

private const val MAX_IMAGE_DIM = 2048

private val videoExtensions = setOf("mp4", "mov", "mkv", "webm", "avi", "m4v")
private val audioExtensions = setOf("mp3", "wav", "m4a", "flac", "ogg", "aac", "opus")

private fun formatWorkspaceFileSize(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KiB"
    else -> String.format(Locale.US, "%.1f MiB", bytes / (1024.0 * 1024.0))
}

/** Extensions the highlighter understands; everything else (lua, yaml, json, md, …) stays plain. */
private fun syntaxLanguageFor(relPath: String): SyntaxLanguage? {
    val ext = relPath.substringAfterLast('.', "").lowercase()
    if (ext.isBlank()) return null
    return when (ext) {
        "c", "h" -> SyntaxLanguage.C
        "cpp", "cc", "cxx", "hpp", "hh", "hxx" -> SyntaxLanguage.CPP
        "dart" -> SyntaxLanguage.DART
        "java" -> SyntaxLanguage.JAVA
        "kt", "kts" -> SyntaxLanguage.KOTLIN
        "rs" -> SyntaxLanguage.RUST
        "cs" -> SyntaxLanguage.CSHARP
        "coffee" -> SyntaxLanguage.COFFEESCRIPT
        "js", "jsx", "mjs", "cjs" -> SyntaxLanguage.JAVASCRIPT
        "pl", "pm" -> SyntaxLanguage.PERL
        "py" -> SyntaxLanguage.PYTHON
        "rb" -> SyntaxLanguage.RUBY
        "sh", "bash", "zsh" -> SyntaxLanguage.SHELL
        "swift" -> SyntaxLanguage.SWIFT
        "ts", "tsx" -> SyntaxLanguage.TYPESCRIPT
        "go" -> SyntaxLanguage.GO
        "php" -> SyntaxLanguage.PHP
        else -> null
    }
}

internal fun humanSize(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    bytes < 1024L * 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}

/** Per-extension icon so an APK never looks like a plain text file. */
internal fun iconForFilename(name: String): ImageVector {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        ext == "apk" -> Icons.Rounded.Android
        ext == "pdf" -> Icons.Rounded.PictureAsPdf
        ext in setOf("zip", "tar", "gz", "7z", "rar") -> Icons.Rounded.FolderZip
        ext in setOf("html", "htm", "svg", "xml") -> Icons.Rounded.Language
        ext in setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "md", "txt", "csv") -> Icons.Rounded.Article
        ext in videoExtensions -> Icons.Rounded.Videocam
        ext in audioExtensions -> Icons.Rounded.AudioFile
        isImageRelPath(name) -> Icons.Rounded.ImageIcon
        syntaxLanguageFor(name) != null -> Icons.Rounded.Code
        else -> Icons.Rounded.Description
    }
}

private fun decodeUtf8(data: ByteArray): String {
    val text = String(data, Charsets.UTF_8)
    return if (text.isNotEmpty() && text[0] == '\uFEFF') text.substring(1) else text
}

/**
 * Turns the highlighter output into one [AnnotatedString] per line, prefixed with a dim line
 * number. Plain text is used when the language is unknown, the file is large, or highlighting
 * throws.
 */
private fun buildCodeLines(
    text: String,
    language: SyntaxLanguage?,
    dark: Boolean,
    numberColor: Color,
): List<AnnotatedString> {
    val source = if (language != null && text.length <= HIGHLIGHT_MAX_CHARS) {
        runCatching {
            val highlights: List<CodeHighlight> = Highlights.fromBuilder(
                Highlights.Builder()
                    .code(text)
                    .language(language)
                    .theme(SyntaxThemes.darcula(dark)),
            ).getHighlights()
            buildAnnotatedString {
                append(text)
                highlights.forEach { highlight ->
                    val start = highlight.location.start.coerceIn(0, text.length)
                    val end = highlight.location.end.coerceIn(0, text.length)
                    if (start >= end) return@forEach
                    when (highlight) {
                        is ColorHighlight ->
                            addStyle(SpanStyle(color = Color(highlight.rgb or 0xFF000000.toInt())), start, end)
                        is BoldHighlight ->
                            addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                    }
                }
            }
        }.getOrNull()
    } else {
        null
    } ?: AnnotatedString(text)

    var lineCount = 1
    for (c in text) if (c == '\n') lineCount++
    val numberWidth = lineCount.toString().length

    val lines = ArrayList<AnnotatedString>(lineCount)
    var start = 0
    var lineNo = 1
    while (true) {
        val newline = text.indexOf('\n', start)
        val rawEnd = if (newline < 0) text.length else newline
        val end = if (rawEnd > start && text[rawEnd - 1] == '\r') rawEnd - 1 else rawEnd
        lines += buildAnnotatedString {
            pushStyle(SpanStyle(color = numberColor))
            append(lineNo.toString().padStart(numberWidth))
            append("  ")
            pop()
            append(source.subSequence(start, end))
        }
        if (newline < 0) break
        start = newline + 1
        lineNo++
    }
    return lines
}

internal fun codeSearchHits(lines: List<AnnotatedString>, query: String): List<Int> {
    if (query.isBlank()) return emptyList()
    val line = query.takeIf { it.startsWith('#') }?.drop(1)?.toIntOrNull()
    if (line != null) return listOfNotNull((line - 1).takeIf { it in lines.indices })
    // buildCodeLines adds a fixed-width line number and two spaces before each source line.
    val start = lines.size.toString().length + 2
    return lines.indices.filter { lines[it].text.indexOf(query, startIndex = start, ignoreCase = true) >= 0 }
}

private fun decodePreviewBitmap(data: ByteArray): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > MAX_IMAGE_DIM || bounds.outHeight / sample > MAX_IMAGE_DIM) {
        sample *= 2
    }
    BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?.asImageBitmap()
}.getOrNull()

/** Wraps a decode result so "still decoding" and "failed to decode" stay distinguishable. */
private data class DecodedPreview(val bitmap: ImageBitmap?)

/** Horizontal indent per tree level, in dp. */
private const val TREE_INDENT_DP = 16

private enum class WorkspaceTreeRowKind { NODE, EMPTY, TRUNCATED }

/**
 * One visible row of the tree. [node] is null for the notices that sit under a directory
 * ("此目录为空" / "仅显示前 1000 项").
 */
private data class WorkspaceTreeRow(
    val key: String,
    val node: WorkspaceTreeNode?,
    val depth: Int,
    val kind: WorkspaceTreeRowKind = WorkspaceTreeRowKind.NODE,
    /** Filtered rows show a directory expanded even when the tree node is collapsed. */
    val forcedExpanded: Boolean = false,
)

/** Flattens the loaded tree into the rows the list renders; [query] filters loaded nodes only. */
private fun flattenWorkspaceTree(root: WorkspaceTreeNode?, query: String): List<WorkspaceTreeRow> {
    val rows = mutableListOf<WorkspaceTreeRow>()
    val node = root ?: return rows
    val needle = query.trim()
    if (needle.isNotBlank()) {
        appendFilteredRows(node, needle, rows)
        return rows
    }
    appendVisibleRows(node, rows)
    if (node.truncated) {
        // The root row itself is not drawn, so its notice goes at the end of the top level.
        rows += WorkspaceTreeRow(
            key = "truncated:",
            node = null,
            depth = 1,
            kind = WorkspaceTreeRowKind.TRUNCATED,
        )
    }
    return rows
}

private fun appendVisibleRows(parent: WorkspaceTreeNode, rows: MutableList<WorkspaceTreeRow>) {
    for (child in parent.children) {
        rows += WorkspaceTreeRow(key = "node:${child.relPath}", node = child, depth = child.depth)
        if (!child.isDir || !child.expanded) continue
        if (child.loaded) {
            if (child.children.isEmpty()) {
                rows += WorkspaceTreeRow(
                    key = "empty:${child.relPath}",
                    node = null,
                    depth = child.depth + 1,
                    kind = WorkspaceTreeRowKind.EMPTY,
                )
            } else {
                appendVisibleRows(child, rows)
            }
        }
        if (child.truncated) {
            rows += WorkspaceTreeRow(
                key = "truncated:${child.relPath}",
                node = null,
                depth = child.depth + 1,
                kind = WorkspaceTreeRowKind.TRUNCATED,
            )
        }
    }
}

/**
 * Keeps every loaded node whose name matches, plus its ancestor directories, which are drawn
 * expanded so the match stays visible. Returns true when the subtree produced rows.
 */
private fun appendFilteredRows(
    parent: WorkspaceTreeNode,
    needle: String,
    rows: MutableList<WorkspaceTreeRow>,
): Boolean {
    var matched = false
    for (child in parent.children) {
        val start = rows.size
        val descendantMatched =
            if (child.isDir && child.loaded) appendFilteredRows(child, needle, rows) else false
        if (child.name.contains(needle, ignoreCase = true) || descendantMatched) {
            rows.add(
                start,
                WorkspaceTreeRow(
                    key = "node:${child.relPath}",
                    node = child,
                    depth = child.depth,
                    // Only dirs that actually show matching descendants are drawn open.
                    forcedExpanded = descendantMatched,
                ),
            )
            matched = true
        } else {
            while (rows.size > start) rows.removeAt(rows.size - 1)
        }
    }
    return matched
}

/** Read-only workspace directory tree; directories expand in place and load lazily. */
@Composable
fun WorkspaceFileBrowser(
    state: WorkspaceFileBrowserUi,
    onToggleDir: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onRetryDir: (String) -> Unit,
    onReloadRoot: () -> Unit,
    onCollapseLastDir: () -> Boolean,
    onBackAtRoot: () -> Unit,
    modifier: Modifier = Modifier,
    changedFiles: List<ChangedFileUi> = emptyList(),
) {
    val changes = remember(changedFiles) { gitTreeStatus(changedFiles) }
    var query by remember { mutableStateOf("") }
    val filtering = query.isNotBlank()
    val rows = remember(state.root, query) { flattenWorkspaceTree(state.root, query) }

    // System back unwinds the most recently expanded directory and only closes the panel when
    // nothing is expanded.
    BackHandler(enabled = true) {
        if (!onCollapseLastDir()) onBackAtRoot()
    }

    Column(
        modifier = modifier.testTag("workspace_files_tree"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SidekickSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = tr(R.string.docklet_filter_loaded_files_and_directories),
            clearContentDescription = tr(R.string.docklet_clear_filter),
            fieldTestTag = "workspace_files_filter",
        )

        when {
            state.root == null && state.error == null -> WorkspaceBrowserStatus(
                title = tr(R.string.docklet_reading_directory),
                showProgress = true,
            )

            state.root == null -> WorkspaceBrowserStatus(
                title = state.error.orEmpty(),
                subtitle = tr(R.string.docklet_try_again),
                actionLabel = tr(R.string.docklet_retry),
                onAction = onReloadRoot,
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("workspace_files_list"),
            ) {
                if (rows.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = if (filtering) tr(R.string.docklet_no_matching_files) else tr(R.string.docklet_this_directory_is_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (filtering) {
                                Text(
                                    text = tr(R.string.docklet_search_expanded_directories_only),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                )
                            }
                        }
                    }
                }
                itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                    val node = row.node
                    if (node == null) {
                        WorkspaceTreeNoticeRow(
                            text = if (row.kind == WorkspaceTreeRowKind.EMPTY) tr(R.string.docklet_this_directory_is_empty) else tr(R.string.docklet_showing_only_the_first_1000_items),
                            depth = row.depth,
                        )
                    } else {
                        WorkspaceTreeNodeRow(
                            node = node,
                            depth = row.depth,
                            expanded = node.expanded || row.forcedExpanded,
                            status = changes[node.relPath],
                            onClick = { if (node.isDir) onToggleDir(node.relPath) else onOpenFile(node.relPath) },
                            onRetry = { onRetryDir(node.relPath) },
                        )
                        if (index < rows.lastIndex) {
                            HairlineDivider(Modifier.padding(start = treeIndent(row.depth) + 46.dp))
                        }
                    }
                }
            }
        }
    }
}

internal fun gitTreeStatus(files: List<ChangedFileUi>): Map<String, String> {
    val result = mutableMapOf<String, String>()
    val counts = mutableMapOf<String, Int>()
    for (file in files) {
        val path = file.path.trimEnd('/')
        result[path] = file.status
        var slash = path.indexOf('/')
        while (slash > 0) {
            val folder = path.substring(0, slash)
            counts[folder] = (counts[folder] ?: 0) + 1
            slash = path.indexOf('/', slash + 1)
        }
    }
    counts.forEach { (path, count) -> result.putIfAbsent(path, quantity(R.plurals.docklet_items, count)) }
    return result
}

@Composable
private fun WorkspaceTreeNodeRow(
    node: WorkspaceTreeNode,
    depth: Int,
    expanded: Boolean,
    status: String?,
    onClick: () -> Unit,
    onRetry: () -> Unit,
) {
    WorkspaceEntryRow(
        name = node.name,
        icon = when {
            !node.isDir -> iconForFilename(node.name)
            expanded -> Icons.Rounded.FolderOpen
            else -> Icons.Rounded.Folder
        },
        onClick = onClick,
        highlighted = node.isDir && expanded,
        indent = treeIndent(depth),
        folder = node.isDir,
        expanded = expanded,
    ) {
        if (!node.loading && node.error == null) {
            if (node.isGitRepo) {
                HostDirBadge("Git", MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.outlineVariant)
            }
            if (!status.isNullOrBlank()) {
                val tone = when (status) {
                    "D", "UU", "AA", "DD", "AU", "UA", "UD", "DU" -> MaterialTheme.colorScheme.error
                    "A", "??" -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.primary
                }
                HostDirBadge(status, tone.copy(alpha = 0.09f), tone, tone.copy(alpha = 0.25f))
            }
        }
        when {
            node.loading -> CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
            )
            node.isDir && node.error != null && expanded -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = node.error,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 120.dp),
                )
                TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 32.dp),
                ) {
                    Text(tr(R.string.docklet_retry))
                }
            }
            node.isDir -> DirectoryArrow(if (expanded) tr(R.string.docklet_collapse) else tr(R.string.docklet_expand), expanded)
            else -> Text(
                text = formatWorkspaceFileSize(node.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun treeIndent(depth: Int) = ((depth - 1).coerceIn(0, 5) * TREE_INDENT_DP).dp

@Composable
private fun WorkspaceTreeNoticeRow(text: String, depth: Int) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = treeIndent(depth) + 46.dp,
                top = 4.dp,
                bottom = 4.dp,
            ),
    )
}

@Composable
private fun WorkspaceBrowserStatus(
    title: String,
    subtitle: String? = null,
    showProgress: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showProgress) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction, modifier = Modifier.defaultMinSize(minHeight = 40.dp)) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun FileTransferButton(state: FileDownloadUi, download: () -> Unit, open: (String) -> Unit) {
    val saved = state.localPath.isNotEmpty()
    if (saved) {
        val context = LocalContext.current
        val source = remember(state.localPath, state.name) {
            localAttachment(context, File(state.localPath), state.name, "")
        }
        if (source != null) {
            AttachmentMenu(source)
            return
        }
    }
    IconButton(
        enabled = !state.active,
        onClick = { if (saved) open(state.localPath) else download() },
    ) {
        when {
            state.active -> androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(20.dp), strokeWidth = 2.dp,
            )
            saved -> Icon(Icons.Rounded.Check, tr(R.string.docklet_open_downloaded_file))
            state.error != null -> Icon(Icons.Rounded.Refresh, tr(R.string.docklet_retry_download))
            else -> Icon(Icons.Rounded.Download, tr(R.string.docklet_download_to_phone))
        }
    }
}

/** Full-screen read-only viewer, drawn above the workspace panel. */
@Composable
fun WorkspaceFileViewerDialog(
    state: WorkspaceFileViewerUi,
    onClose: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onDownloadFull: (String) -> Unit = {},
    downloadState: FileDownloadUi = FileDownloadUi(),
    onCancelFileDownload: () -> Unit = {},
    onOpenDownloaded: (String) -> Unit = {},
    onDismissDownloadError: () -> Unit = {},
    onMediaSaved: (String, String, String) -> Unit = { _, _, _ -> },
    fileActions: (@Composable () -> Unit)? = null,
) {
    if (!state.visible) return
    val notifyUser = rememberSessionNotice()
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val isImage = isImageRelPath(state.relPath)
    val showText = !isImage && !state.isBinary
    val fileName = remember(state.relPath) { state.relPath.substringAfterLast('/').ifBlank { "file" } }
    val previewType = remember(state.relPath) { documentType(state.relPath) }
    val canPreviewHtmlFile = showText && state.data.isNotEmpty() && previewType != null &&
        state.eof && !state.truncated
    if (canPreviewHtmlFile) {
        val htmlSource = remember(state.data) { decodeUtf8(state.data) }
        HtmlPreviewDialog(
            lang = previewType,
            downloadAction = {
                if (fileActions != null) fileActions() else FileTransferButton(downloadState, { onDownloadFull(state.relPath) }, onOpenDownloaded)
            },
            code = htmlSource,
            onCopy = {
                clipboard.setText(AnnotatedString(htmlSource))
                notifyUser(tr(R.string.docklet_source_copied))
            },
            onDismiss = onClose,
        )
        return
    }
    var find by remember(state.relPath) { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        SessionNoticeLayer {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr(R.string.docklet_close_file))
                        }
                        Text(
                            text = state.relPath.substringAfterLast('/').ifBlank { state.relPath },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (showText && state.data.isNotEmpty()) {
                            IconButton({ find = !find }) { Icon(if (find) Icons.Rounded.Close else Icons.Rounded.Search, if (find) tr(R.string.docklet_close_search_2) else tr(R.string.docklet_find_code)) }
                        }
                        if ((showText || isImage) && state.data.isNotEmpty() && !state.loading) {
                            if (!downloadState.active && downloadState.error == null) {
                                if (fileActions != null) fileActions() else FileTransferButton(downloadState, { onDownloadFull(state.relPath) }, onOpenDownloaded)
                            }
                        }
                        if (showText && state.data.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(decodeUtf8(state.data)))
                                    copied = true
                                },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                    contentDescription = when {
                                        copied -> tr(R.string.docklet_copied)
                                        state.truncated || !state.eof -> tr(R.string.docklet_copy_loaded_content)
                                        else -> tr(R.string.docklet_copy_all_content)
                                    },
                                )
                            }
                        }
                    }

                    if ((showText || isImage) && (downloadState.active || downloadState.error != null)) {
                        TransferProgressRow(downloadState.bytes, downloadState.total,
                            error = downloadState.error, onRetry = { onDownloadFull(state.relPath) },
                            onCancel = onCancelFileDownload, onDismiss = onDismissDownloadError,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        when {
                            state.loading -> WorkspaceBrowserStatus(
                                title = tr(R.string.docklet_reading_file),
                                showProgress = true,
                                modifier = Modifier.align(Alignment.Center),
                            )

                            state.error != null && state.data.isEmpty() -> WorkspaceBrowserStatus(
                                title = state.error.orEmpty(),
                                subtitle = tr(R.string.docklet_try_again),
                                actionLabel = tr(R.string.docklet_retry),
                                onAction = onRetry,
                                modifier = Modifier.align(Alignment.Center),
                            )

                            isImage -> WorkspaceImageContent(
                                data = state.data,
                                modifier = Modifier.fillMaxSize(),
                            )

                            state.isBinary -> WorkspaceBinaryNotice(
                                fileName = fileName,
                                totalSize = state.totalSize,
                                relPath = state.relPath,
                                onDownloadFull = { onDownloadFull(state.relPath) },
                                downloadState = downloadState,
                                onCancelDownload = onCancelFileDownload,
                                onOpenDownloaded = onOpenDownloaded,
                                onMediaSaved = onMediaSaved,
                                onDismissDownloadError = onDismissDownloadError,
                                modifier = Modifier.align(Alignment.Center),
                            )

                            else -> WorkspaceCodeContent(
                                find = find,
                                data = state.data,
                                relPath = state.relPath,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    if (state.error != null && state.data.isNotEmpty()) {
                        Text(
                            text = state.error.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    if (state.truncated) {
                        Text(
                            text = tr(R.string.docklet_file_exceeds_2_mib_the_preview),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    if (showText && !state.eof) {
                        Button(
                            onClick = onLoadMore,
                            enabled = !state.loadingMore,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .defaultMinSize(minHeight = 44.dp),
                        ) {
                            if (state.loadingMore) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(tr(R.string.docklet_loading))
                            } else {
                                Text(tr(R.string.docklet_load_more))
                            }
                        }
                    }
                }
            }
        }

    }
}

@Composable
internal fun WorkspaceCodeContent(find: Boolean, data: ByteArray, relPath: String, modifier: Modifier = Modifier) {
    val extras = SidekickThemeExtras.colors
    val dark = extras.isDark
    val baseColor = extras.codeText
    val numberColor = MaterialTheme.colorScheme.onSurfaceVariant
    val language = remember(relPath) { syntaxLanguageFor(relPath) }
    val lines by produceState(initialValue = emptyList<AnnotatedString>(), data, relPath, dark) {
        value = withContext(Dispatchers.Default) {
            buildCodeLines(decodeUtf8(data), language, dark, numberColor)
        }
    }
    val horizontalScroll = rememberScrollState()

    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    var term by remember(relPath) { mutableStateOf("") }
    var wrap by remember { mutableStateOf(false) }
    var index by remember(term) { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    val hits by produceState(emptyList<Int>(), find, term, lines) {
        value = emptyList()
        if (find && term.isNotBlank()) {
            delay(180)
            val snapshot = lines
            val query = term
            value = withContext(Dispatchers.Default) {
                codeSearchHits(snapshot, query)
            }
        }
    }
    fun nextHit() {
        if (hits.isNotEmpty()) index = (index + 1) % hits.size
    }
    val selected = hits.getOrNull(index)
    LaunchedEffect(selected) { if (selected != null) scroll.scrollToItem(selected) }
    Column(modifier) {
        androidx.compose.animation.AnimatedVisibility(visible = find) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LaunchedEffect(Unit) { focus.requestFocus() }
                SidekickSearchField(
                    value = term,
                    onValueChange = { term = it },
                    placeholder = tr(R.string.docklet_search_or_line_number),
                    onSearch = ::nextHit,
                    focusRequester = focus,
                    modifier = Modifier.weight(1f),
                    trailingContent = if (term.isNotBlank()) {
                        {
                            Text(
                                text = if (hits.isEmpty()) "0" else "${index + 1}/${hits.size}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
                TextButton(::nextHit, enabled = hits.isNotEmpty()) {
                    Text(tr(R.string.docklet_next_2))
                }
                TextButton({ wrap = !wrap }) { Text(if (wrap) tr(R.string.docklet_no_wrap) else tr(R.string.docklet_wrap)) }
            }
        }
        Surface(Modifier.weight(1f), color = extras.codeBg, border = BorderStroke(0.5.dp, extras.codeBorder)) {
            LazyColumn(
                state = scroll,
                modifier = Modifier.fillMaxSize().then(if (wrap) Modifier else Modifier.horizontalScroll(horizontalScroll)),
            ) {
                items(count = lines.size, key = { it }) { idx ->
                    Text(
                        text = lines[idx],
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (idx == selected) MaterialTheme.colorScheme.primary else baseColor,
                        softWrap = wrap,
                        maxLines = if (wrap) Int.MAX_VALUE else 1,
                        modifier = Modifier.then(if (idx == selected) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
                            .padding(horizontal = 12.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkspaceImageContent(data: ByteArray, modifier: Modifier = Modifier) {
    val preview by produceState<DecodedPreview?>(initialValue = null, data) {
        value = withContext(Dispatchers.Default) { DecodedPreview(decodePreviewBitmap(data)) }
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val bitmap = preview?.bitmap
        when {
            preview == null -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            bitmap == null -> Text(
                text = tr(R.string.docklet_cannot_decode_this_image),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            else -> Image(
                bitmap = bitmap,
                contentDescription = tr(R.string.docklet_image_preview),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun WorkspaceBinaryNotice(
    fileName: String,
    totalSize: Long,
    relPath: String,
    onDownloadFull: () -> Unit,
    downloadState: FileDownloadUi = FileDownloadUi(),
    onCancelDownload: () -> Unit = {},
    onOpenDownloaded: (String) -> Unit = {},
    onDismissDownloadError: () -> Unit = {},
    onMediaSaved: (String, String, String) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val mine = (downloadState.relPath.isNotBlank() && downloadState.relPath == relPath) ||
        downloadState.name == fileName
    val downloading = mine && downloadState.active
    val failed = mine && !downloadState.active && downloadState.error != null
    val completed = mine && !downloading && !failed && downloadState.localPath.isNotBlank()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FileTypeIcon(fileName, iconForFilename(fileName), size = 32.dp)
        Text(
            text = if (fileName.endsWith(".apk", ignoreCase = true)) tr(R.string.docklet_android_installation_package) else tr(R.string.docklet_cannot_preview_binary_file),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = tr(R.string.docklet_file_size, formatWorkspaceFileSize(totalSize)),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
        if (downloading) {
            TransferProgressRow(
                bytes = downloadState.bytes,
                total = downloadState.total,
                onCancel = onCancelDownload,
                modifier = Modifier.widthIn(min = 200.dp, max = 280.dp),
            )
        } else if (failed) {
            TransferProgressRow(
                bytes = downloadState.bytes,
                total = downloadState.total,
                error = downloadState.error,
                onRetry = onDownloadFull,
                onDismiss = onDismissDownloadError,
                modifier = Modifier.widthIn(min = 200.dp, max = 280.dp),
            )
        } else if (completed) {
            Text(
                text = tr(R.string.docklet_downloaded),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onOpenDownloaded(downloadState.localPath) }) {
                    Text(tr(R.string.docklet_open))
                }
                TextButton(onClick = onDownloadFull) { Text(tr(R.string.docklet_download_again)) }
                val exportContext = LocalContext.current
                val notifyUser = rememberSessionNotice()
                TextButton(
                    onClick = {
                        shareMediaFile(
                            exportContext, File(downloadState.localPath), inferMediaMime(fileName, ""), fileName,
                        )?.let { notifyUser(it) }
                    },
                ) { Text(tr(R.string.docklet_share)) }
            }
        } else {
            Button(
                onClick = onDownloadFull,
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
            ) {
                Text(tr(R.string.docklet_download_to_phone))
            }
        }
    }
}
