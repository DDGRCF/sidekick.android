package dev.ddgrcf.sidekick.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.sidekick.data.UiPart
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// 只栅格化当前页。长边有固定像素上限，避免超大页面按纸张尺寸分配位图。
private fun renderPage(file: File, index: Int, edge: Int): Pair<Int, ImageBitmap> {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { pdf ->
            val key = "pdf:${file.path}:${file.lastModified()}:$index:$edge"
            RenderCaches.getBitmap(key)?.let { return pdf.pageCount to it }
            pdf.openPage(index).use { page ->
                val scale = edge.toDouble() / maxOf(page.width, page.height)
                val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                    (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return pdf.pageCount to bitmap.asImageBitmap().also { RenderCaches.putBitmap(key, it) }
            }
        }
    }
}

@Composable
internal fun PdfPreview(file: File, media: UiPart.Media, dismiss: () -> Unit) {
    val context = LocalContext.current
    val notifyUser = rememberSessionNotice()
    var page by remember(file) { mutableIntStateOf(0) }
    var count by remember(file) { mutableIntStateOf(0) }
    var failed by remember(file, page) { mutableStateOf(false) }
    val image by produceState<ImageBitmap?>(null, file, page) {
        value = null
        try {
            val (total, bitmap) = withContext(Dispatchers.IO) { renderPage(file, page, 1920) }
            count = total
            value = bitmap
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        }
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SessionNoticeLayer {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.systemBarsPadding()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(dismiss) { Icon(Icons.Rounded.Close, "关闭预览") }
                        Text(media.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        DownloadAction(media)
                    }
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        val rendered = image
                        when {
                            failed -> TextButton({
                                openOrInstallMediaFile(context, file, "application/pdf", media.name)?.let { notifyUser(it) }
                            }) { Text("无法预览，使用其他应用打开") }
                            rendered == null -> CircularProgressIndicator()
                            else -> {
                                var scale by remember(page) { mutableFloatStateOf(1f) }
                                var offset by remember(page) { mutableStateOf(Offset.Zero) }
                                val transform = rememberTransformableState { zoom, pan, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 5f)
                                    offset = if (scale > 1f) offset + pan else Offset.Zero
                                }
                                Image(rendered, "第 ${page + 1} 页", Modifier.fillMaxSize().graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offset.x
                                    translationY = offset.y
                                }.transformable(transform))
                            }
                        }
                    }
                    if (count > 1) Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                        TextButton({ page-- }, enabled = page > 0) { Text("上一页") }
                        Text("${page + 1} / $count")
                        TextButton({ page++ }, enabled = page + 1 < count) { Text("下一页") }
                    }
                }
            }
        }
    }
}
