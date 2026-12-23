package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

internal fun documentType(name: String, mime: String = ""): String? =
    when (val ext = name.substringAfterLast('.', "").lowercase()) {
        "svg", "json", "csv", "tsv" -> ext
        "md", "markdown" -> "md"
        "html", "htm", "xhtml" -> "html"
        else -> when (mime.substringBefore(';').trim().lowercase()) {
            "image/svg+xml" -> "svg"
            "text/html", "application/xhtml+xml" -> "html"
            "text/markdown" -> "md"
            "text/csv" -> "csv"
            "text/tab-separated-values" -> "tsv"
            "application/json", "text/json" -> "json"
            else -> null
        }
    }

internal fun offlineDocument(html: String): String {
    val policy = """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; connect-src 'none'; img-src data: blob:; style-src 'unsafe-inline'; font-src data:; script-src 'unsafe-inline'; frame-src 'none'; form-action 'none'; base-uri 'none'">"""
    val start = Regex("""^\s*<!doctype\s+html\s*>""", RegexOption.IGNORE_CASE).find(html)?.range?.last?.plus(1) ?: 0
    // A transparent root lets Chromium propagate the body's gradient to the viewport.
    // Keep it on the body layer in both capture and interactive WebViews. Author CSS wins.
    val backdrop = if (html.contains("gradient(", ignoreCase = true)) {
        "<style>:where(html){background-color:Canvas}:where(body){min-height:100vh}</style>"
    } else ""
    return html.substring(0, start) + policy + backdrop + html.substring(start)
}

// Some Android compositors drop the background image even when the computed CSS is
// correct. Only back a single fully opaque gradient with its first opaque color.
// Never flatten transparent gradients, photos or layered author backgrounds.
internal const val GRADIENT_FALLBACK = """
    (() => {
        const body = document.body;
        if (!body) return;
        const style = getComputedStyle(body);
        if (style.backgroundColor !== 'rgba(0, 0, 0, 0)') return;
        const image = style.backgroundImage;
        if (!/^(linear|radial|conic)-gradient[(]/.test(image)) return;
        const colors = image.match(/rgb[(][0-9., ]+[)]/g);
        if (!colors || colors.length < 2 || /[a-z(]/i.test(
            image.slice(image.indexOf('(')+1).replace(/rgb[(][0-9., ]+[)]|deg|px/g, '')
        )) return;
        body.style.backgroundColor = colors[0];
    })()
"""

@Suppress("SetJavaScriptEnabled")
internal fun offlineWebView(context: Context, interactive: Boolean, dark: Boolean, ready: () -> Unit = {}): WebView =
    WebView(context).apply {
        setBackgroundColor(if (dark) 0xff0d1117.toInt() else android.graphics.Color.WHITE)
        settings.apply {
            blockNetworkLoads = true
            javaScriptEnabled = interactive
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            builtInZoomControls = interactive
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mediaPlaybackRequiresUserGesture = true
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true
            override fun onPageFinished(view: WebView?, url: String?) {
                if (interactive) view?.evaluateJavascript(GRADIENT_FALLBACK, null)
                ready()
            }
        }
    }

// 仅在生成静态缩略图期间创建 WebView。同一进程最多一个生成任务，列表只持有位图。
internal val fullPreviewCount = mutableIntStateOf(0)
private val snapshotLock = Mutex()

private suspend fun capture(
    context: Context, source: String, svg: Boolean, dark: Boolean, width: Int, height: Int,
): ImageBitmap? {
    val key = withContext(Dispatchers.Default) {
        "doc:$svg:$dark:$width:$height:${UUID.nameUUIDFromBytes(source.toByteArray())}"
    }
    RenderCaches.getBitmap(key)?.let { return it }
    delay(280)
    return snapshotLock.withLock {
        RenderCaches.getBitmap(key)?.let { return@withLock it }
        val html = withContext(Dispatchers.Default) {
            offlineDocument(buildSandboxedHtmlDocument(source, svg, dark))
        }
        val loaded = CompletableDeferred<Unit>()
        val view = offlineWebView(context, false, dark) { loaded.complete(Unit) }
        try {
            view.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, width, height)
            view.loadDataWithBaseURL("about:blank", html, "text/html", "UTF-8", null)
            withTimeoutOrNull(3000) {
                loaded.await()
                delay(100)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                bitmap.asImageBitmap().also { RenderCaches.putBitmap(key, it) }
            }
        } finally {
            view.stopLoading()
            view.destroy()
        }
    }
}

@Composable
internal fun DocumentThumbnail(lang: String, code: String, open: () -> Unit) {
    val context = LocalContext.current
    val dark = SidekickThemeExtras.colors.isDark
    val svg = remember(lang, code) { isSvgBlock(lang, code) }
    val inspect = LocalInspectionMode.current
    var visible by remember { mutableStateOf(false) }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(208.dp).onVisibilityChanged(minFractionVisible = 0.05f) { visible = it }.clipToBounds().clickable(onClickLabel = tr(R.string.docklet_full_screen_preview), onClick = open).testTag("document_thumbnail"),
        contentAlignment = Alignment.Center,
    ) {
        val width = constraints.maxWidth.coerceIn(1, 1080)
        val height = (width * constraints.maxHeight.toFloat() / constraints.maxWidth.coerceAtLeast(1)).toInt().coerceIn(1, 800)
        if (lang in setOf("md", "json", "csv", "tsv")) {
            // Keep the thumbnail passive. Nested links and code actions belong to the full viewer.
            val excerpt by produceState(androidx.compose.ui.text.AnnotatedString(""), lang, code, visible) {
                if (visible) value = withContext(Dispatchers.Default) {
                    if (lang == "md") markdownExcerpt(code)
                    else androidx.compose.ui.text.AnnotatedString(code.take(800))
                }
            }
            Text(
                excerpt, Modifier.fillMaxSize().padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 36.dp),
                style = MaterialTheme.typography.bodyMedium,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        } else {
            val paused = !visible || fullPreviewCount.intValue > 0
            val bitmap by produceState<ImageBitmap?>(null, code, svg, dark, width to height, paused) {
                if (paused) return@produceState
                value = null
                if (!inspect && code.length <= 512 * 1024) {
                    try {
                        value = capture(context, code, svg, dark, width, height)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: RuntimeException) {
                        // 系统 WebView 不可用时保留全屏和源码入口。
                    }
                }
            }
            val image = bitmap
            if (image != null) Image(image, tr(R.string.docklet_document_preview), Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            else Text(tr(R.string.docklet_tap_for_full_preview), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(Modifier.align(Alignment.BottomEnd).padding(8.dp), shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = .92f), tonalElevation = 2.dp) {
            Text(tr(R.string.docklet_view_full_screen), Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun DocumentAttachment(
    media: dev.ddgrcf.sidekick.data.UiPart.Media,
    lang: String,
    resolvedPath: String?,
    loading: Boolean,
    error: String?,
    request: () -> Unit,
    openFile: () -> Unit,
) {
    val notifyUser = rememberSessionNotice()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var expanded by remember(media.mediaId) { mutableStateOf(false) }
    val session = LocalDownloads.current
    val downloadKey = remember(session, media) { session?.request(media)?.key }
    val rows = session?.store?.rows?.collectAsState()
    // 只观察当前文档的下载阶段。字节进度由右侧下载按钮单独绘制。
    val saving by remember(downloadKey, rows) {
        derivedStateOf { rows?.value?.firstOrNull { it.key == downloadKey }?.progress?.active == true }
    }
    var openWhenReady by remember(media.mediaId) { mutableStateOf(false) }
    val path = resolvedPath ?: media.localUri?.takeIf { it.startsWith("/") }
    var unreadable by remember(media.mediaId, path) { mutableStateOf(false) }
    val source by produceState<String?>(null, path, media.mediaId) {
        value = null
        if (path != null) value = withContext(Dispatchers.IO) {
            val file = java.io.File(path)
            if (file.length() in 1..2097152L) runCatching {
                file.inputStream().use { readPreviewBytes(it)?.decodeToString() }
            }.getOrNull() else null
        }
        unreadable = path != null && value == null
    }
    // 下载结束后复用同一缓存。取消预览不会因为 loading 变回 false 而重试。
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(media.mediaId, path, saving, openWhenReady, error, visible) {
        if (path == null && !saving && !loading && media.mediaId.isNotBlank() && error == null &&
            (openWhenReady || (visible && media.sizeBytes in 1..524288L))
        ) {
            request()
        }
    }
    val text = source
    LaunchedEffect(text, openWhenReady, error, unreadable) {
        if (openWhenReady) {
            when {
                error != null -> openWhenReady = false
                unreadable -> {
                    openWhenReady = false
                    openFile()
                }
                text != null -> {
                    openWhenReady = false
                    expanded = true
                }
            }
        }
    }
    val open: () -> Unit = {
        when {
            text != null -> expanded = true
            unreadable || error != null || media.sizeBytes !in 1..2097152L || media.mediaId.isBlank() -> openFile()
            else -> openWhenReady = true
        }
    }
    fun copy() {
        if (text == null) return
        clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
        notifyUser(tr(R.string.docklet_source_copied))
    }
    Surface(Modifier.fillMaxWidth().onVisibilityChanged(minDurationMs = 160L, minFractionVisible = 0.05f) { visible = it },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            if (text != null) DocumentThumbnail(lang, text, open)
            else Box(Modifier.fillMaxWidth().height(104.dp).clickable(onClick = open),
                contentAlignment = Alignment.Center) {
                Text(when {
                    openWhenReady -> tr(R.string.docklet_opens_automatically_when_ready)
                    saving -> tr(R.string.docklet_preview_available_after_download)
                    loading -> tr(R.string.docklet_preparing_preview)
                    error != null -> tr(R.string.docklet_failed_to_load_tap_to_retry)
                    else -> tr(R.string.docklet_tap_to_view)
                }, style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(lang.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(media.caption.ifBlank { media.name }, Modifier.weight(1f), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                if (text != null) TextButton({ copy() }) { Text(tr(R.string.docklet_copy_source)) }
                DownloadAction(media)
            }
        }
    }
    if (expanded && text != null) {
        HtmlPreviewDialog(lang, text, { copy() }, { expanded = false }, downloadAction = {
            MediaFileMenu(media, path)
        })
    }
}
