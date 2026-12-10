package dev.ddgrcf.sidekick.ui

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image as ImageIcon
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.rotate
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
import dev.ddgrcf.sidekick.vm.WorkspaceFileBrowserUi
import dev.ddgrcf.sidekick.vm.WorkspaceFileViewerUi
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

private fun workspaceFileIcon(name: String, isDir: Boolean): ImageVector {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        isDir -> Icons.Rounded.Folder
        isImageRelPath(name) -> Icons.Rounded.ImageIcon
        ext in videoExtensions -> Icons.Rounded.Videocam
        ext in audioExtensions -> Icons.Rounded.AudioFile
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
) {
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
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("workspace_files_filter"),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            placeholder = { Text("过滤已加载的节点") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清除过滤")
                    }
                }
            } else {
                null
            },
        )

        when {
            state.root == null && state.error == null -> WorkspaceBrowserStatus(
                title = "正在读取目录…",
                showProgress = true,
            )

            state.root == null -> WorkspaceBrowserStatus(
                title = state.error.orEmpty(),
                subtitle = "请重试",
                actionLabel = "重试",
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
                                text = if (filtering) "无匹配文件" else "此目录为空",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (filtering) {
                                Text(
                                    text = "仅搜索已展开目录",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                )
                            }
                        }
                    }
                }
                items(items = rows, key = { it.key }) { row ->
                    val node = row.node
                    if (node == null) {
                        WorkspaceTreeNoticeRow(
                            text = if (row.kind == WorkspaceTreeRowKind.EMPTY) "此目录为空" else "仅显示前 1000 项",
                            depth = row.depth,
                        )
                    } else {
                        WorkspaceTreeNodeRow(
                            node = node,
                            depth = row.depth,
                            expanded = node.expanded || row.forcedExpanded,
                            onClick = { if (node.isDir) onToggleDir(node.relPath) else onOpenFile(node.relPath) },
                            onRetry = { onRetryDir(node.relPath) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceTreeNodeRow(
    node: WorkspaceTreeNode,
    depth: Int,
    expanded: Boolean,
    onClick: () -> Unit,
    onRetry: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The root node itself is not drawn, so top-level rows start at depth 1.
            Spacer(modifier = Modifier.width(((depth - 1).coerceAtLeast(0) * TREE_INDENT_DP).dp))
            if (node.isDir) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(if (expanded) 90f else 0f),
                )
            } else {
                Spacer(modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = workspaceFileIcon(node.name, node.isDir),
                contentDescription = null,
                tint = if (node.isDir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = node.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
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
                        Text("重试")
                    }
                }

                !node.isDir -> Text(
                    text = formatWorkspaceFileSize(node.sizeBytes),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WorkspaceTreeNoticeRow(text: String, depth: Int) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ((depth - 1).coerceAtLeast(0) * TREE_INDENT_DP).dp + 24.dp,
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

/** Full-screen read-only viewer, drawn above the workspace panel. */
@Composable
fun WorkspaceFileViewerDialog(
    state: WorkspaceFileViewerUi,
    onClose: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    if (!state.visible) return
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

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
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
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "关闭文件")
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
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(decodeUtf8(state.data)))
                                copied = true
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = if (copied) "已复制" else "复制全部内容",
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when {
                        state.loading -> WorkspaceBrowserStatus(
                            title = "正在读取文件…",
                            showProgress = true,
                            modifier = Modifier.align(Alignment.Center),
                        )

                        state.error != null && state.data.isEmpty() -> WorkspaceBrowserStatus(
                            title = state.error.orEmpty(),
                            subtitle = "请重试",
                            actionLabel = "重试",
                            onAction = onRetry,
                            modifier = Modifier.align(Alignment.Center),
                        )

                        isImage -> WorkspaceImageContent(
                            data = state.data,
                            modifier = Modifier.fillMaxSize(),
                        )

                        state.isBinary -> WorkspaceBinaryNotice(
                            totalSize = state.totalSize,
                            modifier = Modifier.align(Alignment.Center),
                        )

                        else -> WorkspaceCodeContent(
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
                        text = "文件超过 2 MiB，仅显示前 2 MiB",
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
                            Text("正在加载…")
                        } else {
                            Text("加载更多")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceCodeContent(data: ByteArray, relPath: String, modifier: Modifier = Modifier) {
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

    Surface(
        modifier = modifier,
        color = extras.codeBg,
        border = BorderStroke(0.5.dp, extras.codeBorder),
    ) {
        LazyColumn(
            // One scroll container for the whole file. Attaching it to every row made each row
            // measure its own range, so short lines clamped the shared offset back to 0 and long
            // lines could not be panned at all (same bug as the full-screen diff).
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(horizontalScroll),
        ) {
            items(count = lines.size, key = { it }) { idx ->
                Text(
                    text = lines[idx],
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = baseColor,
                    softWrap = false,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 1.dp),
                )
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
                text = "无法解码该图片",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            else -> Image(
                bitmap = bitmap,
                contentDescription = "图片预览",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun WorkspaceBinaryNotice(totalSize: Long, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Text(
            text = "无法预览二进制文件",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "文件大小：${formatWorkspaceFileSize(totalSize)}",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
    }
}
