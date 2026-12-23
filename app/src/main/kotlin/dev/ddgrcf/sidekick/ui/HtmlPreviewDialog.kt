package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

internal fun isPreviewableHtmlBlock(lang: String, code: String): Boolean {
    val trimmed = code.trim()
    if (trimmed.isEmpty()) return false
    val l = lang.trim().lowercase()
    if (l == "html" || l == "htm" || l == "svg") return true
    if (l.isEmpty() || l == "xml") {
        val head = trimmed.take(64).lowercase()
        return head.startsWith("<!doctype html") ||
            head.startsWith("<html") ||
            head.startsWith("<svg")
    }
    return false
}

internal fun isSvgBlock(lang: String, code: String): Boolean {
    val l = lang.trim().lowercase()
    if (l == "svg") return true
    return code.trimStart().take(32).lowercase().startsWith("<svg")
}

internal fun buildSandboxedHtmlDocument(
    code: String,
    isSvg: Boolean,
    isDark: Boolean,
): String {
    val trimmed = code.trim()
    val bgHex = if (isDark) "#0D1117" else "#FFFFFF"
    val fgHex = if (isDark) "#E6EDF3" else "#1F2328"
    val lower = trimmed.lowercase()
    val isFullDoc = !isSvg && (lower.contains("<html") || lower.startsWith("<!doctype"))
    if (isFullDoc) {
        if (lower.contains("name=\"viewport\"") || lower.contains("name='viewport'")) {
            return trimmed
        }
        val viewportMeta = """<meta name="viewport" content="width=device-width, initial-scale=1.0">"""
        val headIdx = lower.indexOf("<head>")
        return if (headIdx >= 0) {
            trimmed.substring(0, headIdx + 6) + "\n" + viewportMeta + trimmed.substring(headIdx + 6)
        } else {
            viewportMeta + "\n" + trimmed
        }
    }
    val bodyStyle = if (isSvg) {
        "margin:0;padding:16px;min-height:100vh;display:flex;align-items:center;justify-content:center;background:$bgHex;color:$fgHex;box-sizing:border-box;"
    } else {
        "margin:0;padding:16px;background:$bgHex;color:$fgHex;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;line-height:1.6;box-sizing:border-box;"
    }
    return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <style>
            * { box-sizing: border-box; }
            img, svg, canvas, video { max-width: 100%; height: auto; }
            body { $bodyStyle }
          </style>
        </head>
        <body>
        $trimmed
        </body>
        </html>
    """.trimIndent()
}

@Composable
internal fun HtmlPreviewDialog(
    lang: String,
    code: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
    downloadAction: (@Composable () -> Unit)? = null,
) {
    val extras = SidekickThemeExtras.colors
    val svgMode = remember(lang, code) { isSvgBlock(lang, code) }
    val dark = extras.isDark
    val structured = lang in setOf("md", "json", "csv", "tsv")
    var source by remember { mutableStateOf(false) }
    var reloadGen by remember { mutableIntStateOf(0) }
    val document by produceState("", code, svgMode, dark, structured) {
        if (!structured) value = withContext(Dispatchers.Default) {
            offlineDocument(buildSandboxedHtmlDocument(code, svgMode, dark))
        }
    }

    DisposableEffect(Unit) {
        fullPreviewCount.intValue++
        onDispose { fullPreviewCount.intValue-- }
    }
    androidx.compose.foundation.text.selection.DisableSelection {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        SessionNoticeLayer {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("html_preview_dialog"),
                color = MaterialTheme.colorScheme.background,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = tr(R.string.docklet_close_preview),
                            )
                        }
                        Text(
                            text = when { lang == "md" -> "Markdown"; structured -> lang.uppercase(); svgMode -> "SVG"; else -> "HTML" },
                            maxLines = 1,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { source = !source }) {
                            Text(if (source) tr(R.string.docklet_preview) else tr(R.string.docklet_source))
                        }
                        IconButton(onClick = onCopy) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = tr(R.string.docklet_copy_source),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (downloadAction != null) {
                            downloadAction()
                        } else if (!source && !structured) IconButton(onClick = { reloadGen++ }) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = tr(R.string.docklet_refresh_preview),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
                    when {
                        source -> DocumentSource(code)
                        structured -> StructuredPreview(lang, code)
                        document.isNotEmpty() -> androidx.compose.runtime.key(document, reloadGen) {
                            AndroidView(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                factory = { ctx ->
                                    offlineWebView(ctx, true, dark).apply {
                                        loadDataWithBaseURL("about:blank", document, "text/html", "UTF-8", null)
                                    }
                                },
                                onRelease = { view -> view.stopLoading(); view.destroy() },
                                update = {},
                            )
                        }
                    }
                }

            }
        }
    }
}
}

@Composable
internal fun DocumentSource(code: String) {
    val extras = SidekickThemeExtras.colors
    val lines by produceState(emptyList<String>(), code) {
        value = withContext(Dispatchers.Default) {
            // Bound both the layout of a long line and the number of objects for newline-heavy files.
            buildList {
                var start = 0
                var rows = 0
                for (i in code.indices) {
                    if (code[i] == '\n') rows++
                    if (rows >= 32 || i - start >= 4095) {
                        add(code.substring(start, i + 1).removeSuffix("\n"))
                        start = i + 1
                        rows = 0
                    }
                }
                if (start < code.length) add(code.substring(start))
            }
        }
    }
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp).testTag("document_source")) {
            items(lines.size) { index ->
                Text(lines[index], fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall, color = extras.codeText)
            }
        }
    }
}
