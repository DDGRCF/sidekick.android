package dev.ddgrcf.sidekick.ui

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun HtmlPreviewDialog(
    lang: String,
    code: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val svgMode = remember(lang, code) { isSvgBlock(lang, code) }
    val document = remember(code, svgMode, extras.isDark) {
        buildSandboxedHtmlDocument(code = code, isSvg = svgMode, isDark = extras.isDark)
    }
    var reloadGen by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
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
                            contentDescription = "关闭预览",
                        )
                    }
                    Text(
                        text = if (svgMode) "SVG 预览" else "HTML 预览",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { reloadGen++ }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新预览",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = onCopy) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "复制源码",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(if (extras.isDark) AndroidColor.parseColor("#0D1117") else AndroidColor.WHITE)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            settings.allowUniversalAccessFromFileURLs = false
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                    // Block external navigations inside the sandboxed preview.
                                    return scheme != "about" && scheme != "data"
                                }
                            }
                            webViewRef = this
                            loadDataWithBaseURL("about:blank", document, "text/html", "UTF-8", null)
                        }
                    },
                    update = { wv ->
                        if (wv.tag != reloadGen) {
                            wv.tag = reloadGen
                            wv.loadDataWithBaseURL("about:blank", document, "text/html", "UTF-8", null)
                        }
                    },
                )
            }
        }
    }
}
