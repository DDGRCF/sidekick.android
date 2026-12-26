package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import java.io.File
import kotlinx.coroutines.withContext

@Composable
internal fun FileAttachmentCard(
    media: UiPart.Media,
    resolvedPath: String?,
    downloadProgress: Pair<Long, Long>?,
    downloadError: String?,
    downloadSpeed: Long,
    onOpenFile: () -> Unit,
    onCancelFileDownload: () -> Unit,
    onDismissDownloadError: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val notifyUser = rememberSessionNotice()
    val isApk = remember(media.mimeType, media.name) {
        isApkMedia(media.mimeType, media.name)
    }
    val context = LocalContext.current
    val isDownloading = downloadProgress != null
    val downloadedBytes = downloadProgress?.first ?: 0L
    val totalBytes = downloadProgress?.second ?: media.sizeBytes
    var showCancelConfirm by remember { mutableStateOf(false) }
    val isCached = !resolvedPath.isNullOrBlank()
    val session = LocalDownloads.current
    var confirmInstall by remember(media.mediaId) { mutableStateOf(false) }
    if (confirmInstall && session != null) {
        val request = remember(media, session) { session.request(media) }
        val rows by session.store.rows.collectAsStateWithLifecycle()
        val existing = rows.firstOrNull { it.key == request.key }
        if (!isCached && existing != null) {
            DownloadSheet(session.store, existing) { confirmInstall = false }
        } else androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmInstall = false },
            title = { Text(media.name) },
            text = { Text(tr(R.string.docklet_android_package, formatByteSize(media.sizeBytes))) },
            confirmButton = {
                TextButton({
                    confirmInstall = false
                    if (isCached) onOpenFile() else session.store.start(request)
                }) { Text(if (isCached) tr(R.string.docklet_install) else tr(R.string.docklet_download_to_phone)) }
            },
            dismissButton = { TextButton({ confirmInstall = false }) { Text(tr(R.string.docklet_cancel)) } },
        )
    }

    Surface(
        onClick = {
            if (!isDownloading) {
                if (session != null && isApk && media.mediaId.isNotBlank()) confirmInstall = true else onOpenFile()
            }
        },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("media_file_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FileThumbnail(media, resolvedPath, isApk)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = media.caption.ifBlank { media.name.ifBlank { tr(R.string.docklet_file_attachment) } },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val format = media.name.substringAfterLast('.', "").takeIf {
                        media.caption.isNotBlank() && it.length in 1..8 && it.all(Char::isLetterOrDigit)
                    }?.uppercase()
                    val subtitle = when {
                        downloadError != null && !isDownloading -> formatByteSize(media.sizeBytes).takeIf { media.sizeBytes > 0 }.orEmpty()
                        isDownloading -> compactProgressLabel(downloadedBytes, totalBytes, downloadSpeed)
                        isCached -> buildList {
                            format?.let { add(it) }
                            if (media.sizeBytes > 0L) add(formatByteSize(media.sizeBytes))
                            add(tr(R.string.docklet_cached))
                        }.joinToString(" · ")
                        else -> buildList {
                            format?.let { add(it) }
                            if (media.sizeBytes > 0L) add(formatByteSize(media.sizeBytes))
                            if (isApk) add(tr(R.string.docklet_installation_package))
                        }.joinToString(" · ")
                    }
                    if (subtitle.isNotBlank()) Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when {
                    isDownloading -> IconButton(
                        onClick = {
                            if (shouldConfirmTransferCancel(downloadedBytes, totalBytes)) showCancelConfirm = true
                            else onCancelFileDownload()
                        },
                        modifier = Modifier.testTag("media_file_cancel"),
                    ) { Icon(Icons.Rounded.Close, tr(R.string.docklet_cancel_download), Modifier.size(18.dp)) }
                    downloadError != null -> Unit
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!resolvedPath.isNullOrBlank()) {
                                IconButton(onClick = {
                                    shareMediaFile(
                                        context, File(resolvedPath), inferMediaMime(media.name, media.mimeType),
                                        media.name.ifBlank { tr(R.string.docklet_share_file) },
                                    )?.let { notifyUser(it) }
                                }) { Icon(ActionIcons.Share, tr(R.string.docklet_share_file), Modifier.size(18.dp)) }
                            }
                            if (session != null && media.mediaId.isNotBlank()) DownloadAction(media)
                            else Text(
                                when {
                                    isApk && isCached -> tr(R.string.docklet_install)
                                    isApk -> tr(R.string.docklet_download_and_install_2)
                                    else -> tr(R.string.docklet_open)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            if (isDownloading) {
                TransferProgressBar(
                    bytes = downloadedBytes,
                    total = totalBytes,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (downloadError != null) {
                TransferProgressRow(
                    bytes = downloadedBytes,
                    total = media.sizeBytes,
                    error = downloadError,
                    onRetry = onOpenFile,
                    onDismiss = onDismissDownloadError,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (showCancelConfirm) {
                ConfirmCancelTransferDialog(
                    bytes = downloadedBytes,
                    onDismiss = { showCancelConfirm = false },
                    onConfirm = {
                        showCancelConfirm = false
                        onCancelFileDownload()
                    },
                )
            }
        }
    }
}

@Composable
private fun FileThumbnail(media: UiPart.Media, path: String?, isApk: Boolean) {
    val pdf = !path.isNullOrBlank() && (media.name.endsWith(".pdf", true) || media.mimeType == "application/pdf")
    var visible by remember(path) { mutableStateOf(false) }
    var bitmap by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path, visible, pdf) {
        if (pdf && visible && bitmap == null && path != null) {
            bitmap = withContext(imagePreviewDispatcher) { firstPage(File(path)) }
        }
    }
    Surface(
        modifier = Modifier.size(40.dp).then(
            if (pdf) Modifier.onVisibilityChanged(minDurationMs = 180L, minFractionVisible = 0.1f) { visible = it }
            else Modifier,
        ),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            val page = bitmap
            if (page != null) Image(page, tr(R.string.docklet_pdf_first_page), Modifier.fillMaxSize())
            else Icon(
                if (isApk) Icons.Rounded.Android else DocumentIcon,
                null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp),
            )
        }
    }
}

// Only render an existing local copy. A failed or password-protected PDF keeps the file icon.
private fun firstPage(file: File): ImageBitmap? {
    val size = file.length()
    if (size !in 1L..(16L shl 20)) return null
    val key = "pdf:${file.path}:$size:${file.lastModified()}"
    RenderCaches.getBitmap(key)?.let { return it }
    return runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                renderer.openPage(0).use { page ->
                    val scale = 160f / maxOf(page.width, page.height).coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(
                        (page.width * scale).toInt().coerceIn(1, 160),
                        (page.height * scale).toInt().coerceIn(1, 160),
                        Bitmap.Config.ARGB_8888,
                    )
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap.asImageBitmap()
                }
            }
        }
    }.getOrNull()?.also { RenderCaches.putBitmap(key, it) }
}
