package dev.ddgrcf.sidekick.ui

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import java.io.File

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Android
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Base64

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaPartCard(
    media: UiPart.Media,
    resolvedPath: String?,
    downloadProgress: Pair<Long, Long>? = null,
    downloadError: String? = null,
    downloadSpeed: Long = 0L,
    onDismissDownloadError: () -> Unit = {},
    onMediaSaved: (String, String, String) -> Unit = { _, _, _ -> },
    onAutoFetch: () -> Unit,
    onOpenImage: () -> Unit,
    onOpenVideo: () -> Unit,
    onOpenFile: () -> Unit = {},
    onCancelFileDownload: () -> Unit = {},
) {
    val notifyUser = rememberSessionNotice()
    val extras = SidekickThemeExtras.colors

    val doc = remember(media.name, media.mimeType) { documentType(media.name, media.mimeType) }
    if (doc != null) {
        DocumentAttachment(media, doc, resolvedPath, downloadProgress != null, downloadError, onAutoFetch, onOpenFile)
        return
    }
    val mediaContext = LocalContext.current
    LaunchedEffect(media.mediaId) {
        if (media.kind.equals("image", ignoreCase = true) &&
            (media.thumbnailB64.isNullOrBlank() || mediaContext.downloadOptions().getBoolean("original", false)) &&
            resolvedPath == null &&
            media.localUri == null &&
            media.mediaId.isNotBlank()
        ) {
            onAutoFetch()
        }
    }

    when (media.kind.lowercase()) {
        "image" -> {
            val cachedBmp = remember(resolvedPath, media.localUri, media.thumbnailB64) {
                peekMediaBitmapCache(resolvedPath, media.localUri, media.thumbnailB64, maxDim = 1080)
            }
            val previewBmp by produceState<ImageBitmap?>(
                initialValue = cachedBmp,
                resolvedPath,
                media.localUri,
                media.thumbnailB64,
            ) {
                if (cachedBmp != null) {
                    value = cachedBmp
                } else {
                    value = withContext(Dispatchers.IO) {
                        decodeMediaBitmap(resolvedPath, media.localUri, media.thumbnailB64, maxDim = 1080)
                    }
                }
            }
            val context = LocalContext.current
            val exportScope = rememberCoroutineScope()
            val session = LocalDownloads.current
            var showImageMenu by remember { mutableStateOf(false) }
            var pendingExport by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(resolvedPath) {
                val pending = pendingExport ?: return@LaunchedEffect
                val path = resolvedPath ?: return@LaunchedEffect
                if (!File(path).exists()) return@LaunchedEffect
                pendingExport = null
                val mime = inferMediaMime(media.name, media.mimeType)
                if (pending == "save") {
                    exportScope.launch {
                        val (msg, uri) = saveMediaToPublicStorageResult(
                            context, File(path), mime, media.name.ifBlank { "sidekick-image" },
                        )
                        if (uri != null) {
                            onMediaSaved(msg, uri, mime)
                        } else {
                            notifyUser(msg)
                        }
                    }
                } else {
                    shareMediaFile(context, File(path), mime, media.name.ifBlank { "分享图片" })
                        ?.let { notifyUser(it) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (previewBmp != null) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .combinedClickable(
                                    onClick = onOpenImage,
                                    onLongClick = { showImageMenu = true },
                                ),
                        ) {
                            Image(
                                bitmap = previewBmp!!,
                                contentDescription = media.name,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 88.dp, max = 260.dp),
                            )
                            val detail = when {
                                resolvedPath == null && media.localUri == null && !media.thumbnailB64.isNullOrBlank() -> "缩略图"
                                media.sizeBytes > 0L -> formatByteSize(media.sizeBytes)
                                else -> null
                            }
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                                    .padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = media.name.ifBlank { "图片" },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (detail != null) {
                                    Text(detail, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
                                }
                            }
                        }
                        // The menu must be anchored to a Box wrapping only the button;
                        // as a child of the full-image Box it positioned from the image corner.
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.45f),
                                modifier = Modifier.size(36.dp),
                            ) {
                                IconButton(
                                    onClick = { showImageMenu = true },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "更多操作",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            DropdownMenu(expanded = showImageMenu, onDismissRequest = { showImageMenu = false }) {
                                val publicSave = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                                if (publicSave || (session != null && media.mediaId.isNotBlank())) {
                                    DropdownMenuItem(
                                        text = { Text(if (publicSave) "保存到相册" else "下载到应用") },
                                        onClick = {
                                            showImageMenu = false
                                            if (session != null && media.mediaId.isNotBlank()) {
                                                session.store.start(session.request(media))
                                                return@DropdownMenuItem
                                            }
                                            val path = resolvedPath
                                            if (path != null && File(path).exists()) {
                                                exportScope.launch {
                                                    val mime = inferMediaMime(media.name, media.mimeType)
                                                    val (msg, uri) = saveMediaToPublicStorageResult(
                                                        context, File(path), mime, media.name.ifBlank { "sidekick-image" },
                                                    )
                                                    if (uri != null) {
                                                        onMediaSaved(msg, uri, mime)
                                                    } else {
                                                        notifyUser(msg)
                                                    }
                                                }
                                            } else {
                                                pendingExport = "save"
                                                onAutoFetch()
                                                notifyUser("正在拉取原图，完成后自动保存")
                                            }
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("分享") },
                                    onClick = {
                                        showImageMenu = false
                                        val path = resolvedPath
                                        if (path != null && File(path).exists()) {
                                            shareMediaFile(
                                                context, File(path),
                                                inferMediaMime(media.name, media.mimeType),
                                                media.name.ifBlank { "分享图片" },
                                            )?.let { notifyUser(it) }
                                        } else {
                                            pendingExport = "share"
                                            onAutoFetch()
                                            notifyUser("正在拉取原图，完成后自动分享")
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("查看原图") },
                                    onClick = {
                                        showImageMenu = false
                                        onOpenImage()
                                    },
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        onClick = onOpenImage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 64.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = media.name.ifBlank { null },
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = media.name.ifBlank { "图片" },
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = buildList {
                                    if (media.width > 0 && media.height > 0) add("${media.width}×${media.height}")
                                    if (media.sizeBytes > 0) add(formatByteSize(media.sizeBytes))
                                }.joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        "video" -> {
            val context = LocalContext.current
            val cachedPoster = remember(resolvedPath, media.localUri, media.thumbnailB64) {
                peekVideoPosterBitmapCache(resolvedPath, media.localUri, media.thumbnailB64)
            }
            val videoThumb by produceState<ImageBitmap?>(
                initialValue = cachedPoster,
                resolvedPath,
                media.localUri,
                media.thumbnailB64,
            ) {
                if (cachedPoster != null) {
                    value = cachedPoster
                } else {
                    value = withContext(Dispatchers.IO) {
                        decodeVideoPosterBitmap(context, resolvedPath, media.localUri, media.thumbnailB64)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    onClick = onOpenVideo,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = extras.terminalBg,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (videoThumb != null) {
                            Image(
                                bitmap = videoThumb!!,
                                contentDescription = media.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.58f),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "视频预览",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        if (media.durationMs > 0L) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Black.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp),
                            ) {
                                Text(
                                    text = formatDuration(media.durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = media.name.ifBlank { "视频" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    DownloadAction(media)
                    if (media.sizeBytes > 0) {
                        Text(
                            text = formatByteSize(media.sizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        "audio" -> {
            val context = LocalContext.current
            val audioPath = resolvedPath ?: media.localUri?.takeIf { it.startsWith("/") }
            val audioUri = media.localUri?.takeIf { it.startsWith("content://") }?.let { Uri.parse(it) }
            val hasSource = !audioPath.isNullOrBlank() || audioUri != null
            var isPlaying by remember(media.mediaId) { mutableStateOf(false) }
            var pendingPlay by remember(media.mediaId) { mutableStateOf(false) }
            var totalMs by remember(media.mediaId) { mutableStateOf(media.durationMs) }
            var positionMs by remember(media.mediaId) { mutableStateOf(0L) }
            var player by remember(media.mediaId) { mutableStateOf<MediaPlayer?>(null) }

            DisposableEffect(audioPath, audioUri) {
                var created: MediaPlayer? = null
                if (hasSource) {
                    runCatching {
                        val mp = MediaPlayer().apply {
                            when {
                                !audioPath.isNullOrBlank() -> setDataSource(audioPath)
                                audioUri != null -> setDataSource(context, audioUri)
                            }
                            setOnPreparedListener { ready ->
                                val d = ready.duration.toLong()
                                if (d > 0L) totalMs = d
                                if (pendingPlay) {
                                    pendingPlay = false
                                    isPlaying = true
                                    runCatching { ready.start() }
                                }
                            }
                            setOnCompletionListener {
                                isPlaying = false
                                positionMs = 0L
                            }
                            setOnErrorListener { _, _, _ ->
                                isPlaying = false
                                pendingPlay = false
                                true
                            }
                            prepareAsync()
                        }
                        created = mp
                        player = mp
                    }.onFailure {
                        pendingPlay = false
                        isPlaying = false
                    }
                }
                onDispose {
                    isPlaying = false
                    player = null
                    runCatching {
                        created?.stop()
                    }
                    runCatching {
                        created?.release()
                    }
                }
            }

            LaunchedEffect(isPlaying, player) {
                while (isPlaying) {
                    delay(150L)
                    val mp = player ?: break
                    val active = runCatching { mp.isPlaying }.getOrDefault(false)
                    val cur = runCatching { mp.currentPosition.toLong() }.getOrDefault(positionMs)
                    positionMs = cur
                    if (!active && cur >= totalMs && totalMs > 0L) {
                        isPlaying = false
                    }
                }
            }

            val progress = if (totalMs > 0L) (positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) else 0f

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (!hasSource) {
                                    pendingPlay = true
                                    onAutoFetch()
                                    return@clickable
                                }
                                val mp = player ?: return@clickable
                                if (isPlaying) {
                                    runCatching { mp.pause() }
                                    isPlaying = false
                                } else {
                                    runCatching { mp.start() }
                                    isPlaying = true
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (pendingPlay && !hasSource) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "暂停音频" else "播放音频",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = media.name.ifBlank { "语音" },
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isPlaying) player?.let { PlaybackSpeed(it, MaterialTheme.colorScheme.primary) }
                        AudioWaveformBars(
                            accent = MaterialTheme.colorScheme.primary,
                            track = MaterialTheme.colorScheme.surfaceContainerHighest,
                            active = isPlaying,
                            progress = progress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp),
                        )
                    }
                    DownloadAction(media)
                    Text(
                        text = when {
                            isPlaying && totalMs > 0L -> "${formatDuration(positionMs)} / ${formatDuration(totalMs)}"
                            totalMs > 0L -> formatDuration(totalMs)
                            else -> formatByteSize(media.sizeBytes)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        else -> {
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
            if (confirmInstall) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmInstall = false },
                    title = { Text(media.name) },
                    text = { Text("Android 安装包 · ${formatByteSize(media.sizeBytes)}") },
                    confirmButton = {
                        TextButton({
                            confirmInstall = false
                            if (isCached) onOpenFile() else session?.store?.start(session.request(media))
                        }) { Text(if (isCached) "安装" else "下载到手机") }
                    },
                    dismissButton = { TextButton({ confirmInstall = false }) { Text("取消") } },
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
                    .alpha(if (isDownloading) 0.6f else 1f)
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
                        Icon(
                            imageVector = if (isApk) Icons.Rounded.Android else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = media.name.ifBlank { "文件附件" },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = when {
                                downloadError != null && !isDownloading -> "下载失败，点击重试"
                                isDownloading -> transferProgressLabel(downloadedBytes, totalBytes, downloadSpeed)
                                isCached -> buildList {
                                    if (media.sizeBytes > 0L) add(formatByteSize(media.sizeBytes))
                                    add(if (isApk) "已缓存 · 点击安装" else "已缓存 · 点击打开")
                                }.joinToString(" · ")
                                else -> buildList {
                                    if (media.sizeBytes > 0L) add(formatByteSize(media.sizeBytes))
                                    add(if (isApk) "安装包" else "点击预览或打开")
                                }.joinToString(" · ")
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isDownloading) {
                            TextButton(
                                onClick = {
                                    if (shouldConfirmTransferCancel(downloadedBytes, totalBytes)) {
                                        showCancelConfirm = true
                                    } else {
                                        onCancelFileDownload()
                                    }
                                },
                                modifier = Modifier.testTag("media_file_cancel"),
                            ) {
                                Text("取消")
                            }
                        } else {
                            if (session != null && media.mediaId.isNotBlank()) DownloadAction(media) else {
                            val actionLabel = when {
                                downloadError != null -> "重试"
                                isCached && isApk -> "安装"
                                isCached -> "打开"
                                isApk -> "下载安装"
                                else -> "打开"
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                            }
                        }
                    }
                    if (isCached && !isDownloading && downloadError == null && !resolvedPath.isNullOrBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    val path = resolvedPath ?: return@TextButton
                                    shareMediaFile(
                                        context, File(path),
                                        inferMediaMime(media.name, media.mimeType),
                                        media.name.ifBlank { "分享文件" },
                                    )?.let { notifyUser(it) }
                                },
                            ) { Text("分享", style = MaterialTheme.typography.labelSmall) }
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionAttachmentsSheet(
    attachments: List<SessionAttachmentEntry>,
    fetchedMediaPaths: Map<String, String>,
    onLocate: (SessionAttachmentEntry) -> Unit,
    onOpenMedia: (UiPart.Media) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var downloads by rememberSaveable { mutableStateOf(false) }
    val tabState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var filterKind by rememberSaveable { mutableStateOf("all") }
    var query by rememberSaveable { mutableStateOf("") }
    val session = LocalDownloads.current
    val reversed = remember(attachments, query) {
        val term = query.trim()
        val newestFirst = attachments.asReversed()
        if (term.isEmpty()) newestFirst else newestFirst.filter {
            it.media.name.contains(term, true) || it.contextExcerpt.contains(term, true)
        }
    }
    val filtered = remember(reversed, filterKind) {
        when (filterKind) {
            "all" -> reversed
            "image" -> reversed.filter { it.media.kind.equals("image", ignoreCase = true) }
            "video" -> reversed.filter { it.media.kind.equals("video", ignoreCase = true) }
            "audio" -> reversed.filter { it.media.kind.equals("audio", ignoreCase = true) }
            else -> reversed.filter {
                val k = it.media.kind.lowercase()
                k != "image" && k != "video" && k != "audio"
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        SessionNoticeLayer {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(560.dp)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (attachments.isEmpty()) "附件" else "附件 (${attachments.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                }

                if (session != null) {
                    PrimaryTabRow(selectedTabIndex = if (downloads) 1 else 0) {
                        Tab(selected = !downloads, onClick = { downloads = false }, text = { Text("本会话") })
                        Tab(selected = downloads, onClick = { downloads = true }, text = { Text("下载记录") })
                    }
                }
                val showDownloads = session != null && downloads
                tabState.SaveableStateProvider(showDownloads) {
                    if (showDownloads) {
                        DownloadList()
                        return@SaveableStateProvider
                    }
                    if (attachments.isNotEmpty()) {
                        androidx.compose.material3.OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            placeholder = { Text("搜索文件名或消息") }, modifier = Modifier.fillMaxWidth(),
                        )
                        val filterOptions = listOf(
                            "all" to "全部",
                            "image" to "图片",
                            "video" to "视频",
                            "audio" to "音频",
                            "file" to "文件",
                        )
                        val candidates = remember(filtered, session) {
                            if (session == null) emptyList() else filtered.asSequence()
                                .map { it.media }.filter { it.mediaId.isNotBlank() }
                                .map(session::request).distinctBy { it.key }.toList()
                        }
                        val records = session?.store?.rows?.collectAsStateWithLifecycle()
                        val missing by remember(records, candidates) {
                            derivedStateOf {
                                val known = records?.value.orEmpty().mapTo(hashSetOf()) { it.key }
                                candidates.filterNot { it.key in known }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (session != null && missing.isNotEmpty()) item {
                                TextButton(onClick = { missing.forEach(session.store::start) }) {
                                    Text("下载未保存项 (${missing.size})")
                                }
                            }
                            items(filterOptions, key = { it.first }) { (key, label) ->
                                FilterChip(
                                    selected = filterKind == key,
                                    onClick = { filterKind = key },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when {
                                    attachments.isEmpty() -> "当前已加载的对话中暂无附件"
                                    query.isNotBlank() -> "未找到匹配的附件"
                                    else -> "该分类下暂无附件"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                filtered,
                                key = { idx, e -> "${e.turnKey}-${e.media.mediaId}-$idx" },
                            ) { _, entry ->
                                val media = entry.media
                                val isImage = media.kind.equals("image", ignoreCase = true)
                                val isVideo = media.kind.equals("video", ignoreCase = true)
                                val isAudio = media.kind.equals("audio", ignoreCase = true)
                                val icon = when {
                                    isImage -> Icons.Rounded.Image
                                    isVideo -> Icons.Rounded.Videocam
                                    isAudio -> Icons.Rounded.AudioFile
                                    isApkMedia(media.mimeType, media.name) -> Icons.Rounded.Android
                                    else -> Icons.Rounded.Description
                                }
                                val thumbPath = fetchedMediaPaths[media.mediaId]
                                val thumbBmp by produceState<ImageBitmap?>(
                                    initialValue = null,
                                    thumbPath,
                                    media.localUri,
                                    media.thumbnailB64,
                                    isImage,
                                ) {
                                    value = if (isImage) {
                                        withContext(Dispatchers.IO) {
                                            decodeMediaBitmap(thumbPath, media.localUri, media.thumbnailB64, maxDim = 256)
                                        }
                                    } else {
                                        null
                                    }
                                }

                                Surface(
                                    onClick = { onOpenMedia(media) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier.size(44.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (thumbBmp != null) {
                                                    Image(
                                                        bitmap = thumbBmp!!,
                                                        contentDescription = media.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = icon,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(22.dp),
                                                    )
                                                }
                                            }
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = media.name.ifBlank {
                                                    when {
                                                        isImage -> "图片"
                                                        isVideo -> "视频"
                                                        isAudio -> "语音"
                                                        else -> "文件"
                                                    }
                                                },
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val meta = buildList {
                                                add(entry.senderLabel)
                                                if (media.sizeBytes > 0L) add(formatByteSize(media.sizeBytes))
                                                if (media.durationMs > 0L) add(formatDuration(media.durationMs))
                                            }.joinToString(" · ")
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (entry.contextExcerpt.isNotBlank()) {
                                                Text(
                                                    text = entry.contextExcerpt,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }

                                        if (session != null && media.mediaId.isNotBlank()) {
                                            DownloadAction(media)
                                        }
                                        IconButton(
                                            onClick = { onLocate(entry) },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MyLocation,
                                                contentDescription = "定位原消息",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AudioWaveformBars(
    accent: Color,
    track: Color,
    active: Boolean,
    progress: Float = 0.5f,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val heights = floatArrayOf(0.35f, 0.7f, 0.5f, 0.95f, 0.6f, 0.8f, 0.4f, 0.9f, 0.55f, 0.75f, 0.45f, 0.65f, 0.35f)
        val count = heights.size
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2.dp.toPx())
        heights.forEachIndexed { idx, ratio ->
            val h = size.height * ratio
            val x = idx * (barWidth + gap)
            val y = (size.height - h) / 2f
            val threshold = (idx + 1).toFloat() / count
            val barColor = if (active) {
                if (threshold <= progress + 0.04f) accent else track
            } else {
                if (progress > 0.01f && threshold <= progress + 0.04f) accent else track
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
internal fun VideoPlayerDialog(
    media: UiPart.Media,
    resolvedPath: String?,
    isLoading: Boolean,
    isDemo: Boolean,
    progress: Pair<Long, Long>?,
    downloadError: String?,
    onRetryDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val localPath = resolvedPath?.takeIf { it.isNotBlank() } ?: media.localUri?.takeIf { it.startsWith("/") }
    val source = remember(localPath, media.localUri) {
        localPath?.let { Uri.fromFile(File(it)) }
            ?: media.localUri?.takeIf { it.startsWith("content://") || it.startsWith("file://") }?.let(Uri::parse)
    }
    var attempt by remember(media.mediaId) { mutableStateOf(0) }
    var playbackError by remember(media.mediaId, source, attempt) { mutableStateOf<String?>(null) }
    var activePlayer by remember(media.mediaId, source, attempt) { mutableStateOf<MediaPlayer?>(null) }
    val bookmarks = remember { context.getSharedPreferences("video_positions", Context.MODE_PRIVATE) }
    val status = videoPreviewStatus(source != null, activePlayer != null, playbackError, isLoading, progress, downloadError, isDemo)

    LaunchedEffect(media.mediaId, source, attempt, activePlayer, playbackError) {
        if (source != null && activePlayer == null && playbackError == null) {
            delay(VIDEO_PREPARE_TIMEOUT_MS)
            if (activePlayer == null) playbackError = "视频打开超时"
        }
    }

    val posterBmp by produceState<ImageBitmap?>(
        initialValue = null,
        localPath,
        media.localUri,
        media.thumbnailB64,
    ) {
        value = withContext(Dispatchers.IO) {
            decodeVideoPosterBitmap(context, localPath, media.localUri, media.thumbnailB64)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        SessionNoticeLayer {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 72.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (source != null && playbackError == null) {
                        key(media.mediaId, source, attempt) {
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        setMediaController(MediaController(ctx))
                                        setOnPreparedListener { mp ->
                                            runCatching {
                                                val position = bookmarks.getInt(media.mediaId, 0)
                                                if (position in 1 until mp.duration - 2000) seekTo(position)
                                                start()
                                                activePlayer = mp
                                            }.onFailure { playbackError = "无法开始播放" }
                                        }
                                        setOnErrorListener { _, _, _ ->
                                            activePlayer = null
                                            playbackError = "无法播放视频，请检查文件或编码格式"
                                            true
                                        }
                                        runCatching { setVideoURI(source) }
                                            .onFailure { playbackError = "无法打开视频文件" }
                                    }
                                },
                                // 由 AndroidView 释放自己创建的实例，避免重组时停止新播放器。
                                onRelease = { view ->
                                    view.setOnPreparedListener(null)
                                    view.setOnErrorListener(null)
                                    if (activePlayer != null && media.mediaId.isNotBlank()) {
                                        runCatching {
                                            bookmarks.edit().putInt(media.mediaId, view.currentPosition).apply()
                                        }
                                    }
                                    view.setMediaController(null)
                                    runCatching { view.stopPlayback() }
                                },
                                update = {},
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
                            )
                        }
                    }

                    if (status != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (posterBmp != null) {
                                Image(
                                    bitmap = posterBmp!!,
                                    contentDescription = media.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 20.dp),
                            ) {
                                if (status.busy) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.5.dp,
                                        color = Color.White,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                                Text(
                                    text = status.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                )
                                if (status.retry) {
                                    Button(onClick = {
                                        if (source == null) onRetryDownload() else attempt++
                                    }) { Text("重试") }
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    activePlayer?.let { PlaybackSpeed(it, Color.White) }
                    Text(
                        text = media.name.ifBlank { "视频播放" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Text(
                        text = listOfNotNull(
                            media.mimeType.ifBlank { null },
                            if (media.durationMs > 0) formatDuration(media.durationMs) else null,
                            if (media.sizeBytes > 0) formatByteSize(media.sizeBytes) else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭视频", tint = Color.White)
                }
            }
        }
    }
}

/** Collapse a cached summary into a one-paragraph snippet for the handover sheet. */
internal fun handoverSummarySnippet(markdown: String): String =
    markdown.lineSequence()
        .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .joinToString(" ")
        .take(240)

/** The same summary, trimmed for prefilling the handover note. */
internal fun handoverSummaryNote(markdown: String): String =
    markdown.lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .joinToString("\n")
        .take(1200)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HandoverBottomSheet(
    sourceTool: String,
    sourceSessionId: String,
    sourceTitle: String,
    sourceSummary: String,
    sourceCwd: String,
    availableTools: List<ToolInfo>,
    otherSessions: List<SessionEntity>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (targetTool: String, targetSid: String?, note: String, includeContext: Boolean) -> Unit,
) {
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selectableTools = remember(availableTools, otherSessions) {
        if (availableTools.isNotEmpty()) availableTools
        else otherSessions.map { it.tool }.distinct().map { ToolInfo(name = it, structured_history = true) }
    }
    var selectedTool by remember(sourceTool, selectableTools) {
        mutableStateOf(
            selectableTools.firstOrNull { !it.name.equals(sourceTool, ignoreCase = true) }?.name
                ?: selectableTools.firstOrNull()?.name.orEmpty(),
        )
    }
    var selectedTargetSid by remember { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var includeContext by rememberSaveable { mutableStateOf(false) }
    val extras = SidekickThemeExtras.colors

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("移交给同机其他 Agent", style = MaterialTheme.typography.titleLarge)

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.5.dp, extras.hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "来源会话",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ToolIcon(tool = sourceTool, size = 22.dp, contentDescription = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sourceTitle.ifBlank { ToolVisuals.label(sourceTool) },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    ToolVisuals.label(sourceTool),
                                    sourceSessionId.takeIf { it.isNotBlank() }?.take(8),
                                    sourceCwd.takeIf { it.isNotBlank() },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    val snippet = handoverSummarySnippet(sourceSummary)
                    if (snippet.isNotBlank()) {
                        Text(
                            text = snippet,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (selectableTools.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "新建同目录会话",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(selectableTools, key = { it.name }) { t ->
                            val isSelected = selectedTargetSid == null && selectedTool.equals(t.name, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedTargetSid = null
                                    selectedTool = t.name
                                },
                                label = { Text(ToolVisuals.label(t.name)) },
                                leadingIcon = { ToolIcon(tool = t.name, size = 18.dp, contentDescription = null) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }
            }

            if (otherSessions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "注入运行中会话",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(otherSessions, key = { it.sid }) { sess ->
                            val isSelected = selectedTargetSid == sess.sid
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (isSelected) {
                                        selectedTargetSid = null
                                    } else {
                                        selectedTargetSid = sess.sid
                                        selectedTool = sess.tool
                                    }
                                },
                                label = {
                                    val title = sess.title?.takeIf { it.isNotBlank() }?.take(24) ?: "未命名会话"
                                    Column {
                                        Text(
                                            text = "${ToolVisuals.label(sess.tool)} · $title",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                sess.cwd.takeIf { it.isNotBlank() }?.substringAfterLast('/'),
                                                sess.sid.take(6),
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall
                                                .copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                },
                                leadingIcon = { ToolIcon(tool = sess.tool, size = 18.dp, contentDescription = null) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }
            }

            val targetSession = otherSessions.firstOrNull { it.sid == selectedTargetSid }
            if (selectedTool.isNotBlank()) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.size(26.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDownward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "将移交给",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ToolIcon(tool = selectedTool, size = 22.dp, contentDescription = null)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (targetSession != null) {
                                        val targetDesc = targetSession.title?.takeIf { it.isNotBlank() }
                                            ?: targetSession.sid.take(8)
                                        "${ToolVisuals.label(selectedTool)} · $targetDesc"
                                    } else {
                                        "${ToolVisuals.label(selectedTool)} · 新建会话"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (targetSession != null) {
                                        listOfNotNull(
                                            targetSession.sid.take(8),
                                            targetSession.cwd.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ")
                                    } else {
                                        sourceCwd.ifBlank { "同一工作区" }
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            HandoverContextChip("来源 Agent")
                            HandoverContextChip("SID")
                            HandoverContextChip("工作区")
                            if (includeContext) {
                                HandoverContextChip("+ 最近对话上下文", highlighted = true)
                            }
                        }
                    }
                }
            }

            if (sourceSummary.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            val insert = handoverSummaryNote(sourceSummary)
                            note = if (note.isBlank()) insert else "$note\n\n$insert"
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("插入会话简介")
                    }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("移交内容与指令") },
                placeholder = { Text("当前进展、待办或需关注的文件…") },
                minLines = 2,
                maxLines = 5,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable {
                        SidekickHaptics.tick(view)
                        includeContext = !includeContext
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("附带最近对话上下文", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "同步发送近期对话或终端输出",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = includeContext,
                    onCheckedChange = {
                        SidekickHaptics.tick(view)
                        includeContext = it
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("取消")
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onSubmit(selectedTool, selectedTargetSid, note.trim(), includeContext) },
                    enabled = !busy && selectedTool.isNotBlank() && (note.isNotBlank() || includeContext),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (selectedTool.isNotBlank()) "移交给 ${ToolVisuals.label(selectedTool)}" else "确认移交",
                    )
                }
            }
        }
    }
}

@Composable
private fun HandoverContextChip(
    label: String,
    highlighted: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
internal fun MediaLightboxDialog(
    onNavigate: (Int) -> Unit = {},
    media: UiPart.Media,
    resolvedPath: String?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onMediaSaved: (String, String, String) -> Unit = { _, _, _ -> },
) {
    val notifyUser = rememberSessionNotice()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 4f)
        offset = if (scale > 1f) offset + panChange else Offset.Zero
    }
    val fullBmp by produceState<ImageBitmap?>(
        initialValue = null,
        resolvedPath,
        media.localUri,
        media.thumbnailB64,
    ) {
        value = withContext(Dispatchers.IO) {
            decodeMediaBitmap(resolvedPath, media.localUri, media.thumbnailB64, maxDim = 2048)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        SessionNoticeLayer {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.95f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 72.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                scale = if (scale > 1f) 1f else 2.5f
                                offset = Offset.Zero
                            })
                        }
                        .pointerInput(scale == 1f) {
                            if (scale == 1f) {
                                var drag = Offset.Zero
                                detectDragGestures(
                                    onDragStart = { drag = Offset.Zero },
                                    onDragEnd = {
                                        if (kotlin.math.abs(drag.x) > kotlin.math.abs(drag.y)) {
                                            if (kotlin.math.abs(drag.x) > 72.dp.toPx()) onNavigate(if (drag.x < 0) 1 else -1)
                                        } else if (drag.y > 100.dp.toPx()) onDismiss()
                                    },
                                ) { change, delta -> if (change.pressed) drag += delta }
                            }
                        }
                        .transformable(state = transformState, canPan = { scale > 1f }),
                    contentAlignment = Alignment.Center,
                ) {
                    if (fullBmp != null) {
                        Image(
                            bitmap = fullBmp!!,
                            contentDescription = media.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = media.name,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(72.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = media.name.ifBlank { "图片预览" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Text(
                        text = listOfNotNull(
                            media.mimeType.ifBlank { null },
                            if (media.width > 0 && media.height > 0) "${media.width}×${media.height}" else null,
                            if (media.sizeBytes > 0) formatByteSize(media.sizeBytes) else null,
                            if (resolvedPath != null) "原图已解密" else if (isLoading) "正在拉取原图…" else "双指缩放",
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1),
                    )
                    val session = LocalDownloads.current
                    val exportFile = resolvedPath?.let { File(it) }
                    val canExport = exportFile != null && exportFile.exists() && !isLoading
                    val exportMime = inferMediaMime(media.name, media.mimeType)
                    val exportName = media.name.ifBlank { "sidekick-image" }
                    var pendingSave by remember { mutableStateOf(false) }
                    LaunchedEffect(resolvedPath, isLoading) {
                        val path = resolvedPath
                        if (pendingSave && path != null && !isLoading) {
                            pendingSave = false
                            scope.launch {
                                val (msg, uri) = saveMediaToPublicStorageResult(context, File(path), exportMime, exportName)
                                if (uri != null) {
                                    onMediaSaved(msg, uri, exportMime)
                                } else {
                                    notifyUser(msg)
                                }
                            }
                        }
                    }
                    val actionColor = if (canExport) Color.White else Color.White.copy(alpha = 0.38f)
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            TextButton(
                                enabled = canExport || isLoading,
                                onClick = {
                                    if (session != null && media.mediaId.isNotBlank()) {
                                        session.store.start(session.request(media))
                                        return@TextButton
                                    }
                                    val file = exportFile
                                    if (file != null && canExport) {
                                        scope.launch {
                                            val (msg, uri) = saveMediaToPublicStorageResult(context, file, exportMime, exportName)
                                            if (uri != null) {
                                                onMediaSaved(msg, uri, exportMime)
                                            } else {
                                                notifyUser(msg)
                                            }
                                        }
                                    } else {
                                        pendingSave = true
                                    }
                                },
                            ) { Text(if (pendingSave) "保存中…" else "保存", color = actionColor) }
                        }
                        TextButton(
                            enabled = canExport,
                            onClick = {
                                val file = exportFile ?: return@TextButton
                                shareMediaFile(context, file, exportMime, media.name.ifBlank { "分享图片" })
                                    ?.let { notifyUser(it) }
                            },
                        ) { Text("分享", color = actionColor) }
                        TextButton(
                            enabled = canExport,
                            onClick = {
                                val file = exportFile ?: return@TextButton
                                openOrInstallMediaFile(context, file, exportMime, exportName)?.let { notifyUser(it) }
                            },
                        ) { Text("打开方式", color = actionColor) }
                    }
                }

                if (isLoading) {
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(20.dp)
                            .size(22.dp),
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭预览", tint = Color.White)
                }
            }
        }
    }
}

internal fun mediaBitmapCacheKey(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
    maxDim: Int,
): String? {
    val filePath = localPath ?: localUri?.takeIf { it.startsWith("/") }
    if (!filePath.isNullOrBlank()) return "img:f:$filePath:$maxDim"
    if (!thumbnailB64.isNullOrBlank()) return "img:b:${thumbnailB64.hashCode()}:${thumbnailB64.length}:$maxDim"
    return null
}

internal fun peekMediaBitmapCache(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
    maxDim: Int,
): ImageBitmap? = mediaBitmapCacheKey(localPath, localUri, thumbnailB64, maxDim)?.let(RenderCaches::getBitmap)

internal fun decodeMediaBitmap(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
    maxDim: Int,
): ImageBitmap? {
    val cacheKey = mediaBitmapCacheKey(localPath, localUri, thumbnailB64, maxDim)
    if (cacheKey != null) {
        RenderCaches.getBitmap(cacheKey)?.let { return it }
    }
    val filePath = localPath ?: localUri?.takeIf { it.startsWith("/") }
    if (!filePath.isNullOrBlank()) {
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, opts)
            var sample = 1
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(filePath, decodeOpts)?.asImageBitmap()
        }.getOrNull()?.let { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
            return bmp
        }
    }
    if (!thumbnailB64.isNullOrBlank()) {
        return runCatching {
            val raw = Base64.getDecoder().decode(thumbnailB64)
            BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap()
        }.getOrNull()?.also { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
        }
    }
    return null
}

internal fun videoPosterCacheKey(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
): String? {
    val id = localPath ?: localUri ?: thumbnailB64?.let { "${it.hashCode()}:${it.length}" }
    return id?.let { "vid:$it" }
}

internal fun peekVideoPosterBitmapCache(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
): ImageBitmap? = videoPosterCacheKey(localPath, localUri, thumbnailB64)?.let(RenderCaches::getBitmap)

internal fun decodeVideoPosterBitmap(
    context: Context,
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
): ImageBitmap? {
    val cacheKey = videoPosterCacheKey(localPath, localUri, thumbnailB64)
    if (cacheKey != null) {
        RenderCaches.getBitmap(cacheKey)?.let { return it }
    }
    decodeMediaBitmap(localPath = null, localUri = null, thumbnailB64 = thumbnailB64, maxDim = 960)?.let { bmp ->
        cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
        return bmp
    }
    val path = localPath ?: localUri?.takeIf { it.startsWith("/") }
    if (!path.isNullOrBlank()) {
        runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(path)
                r.getFrameAtTime(0)?.asImageBitmap()
            } finally {
                r.release()
            }
        }.getOrNull()?.let { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
            return bmp
        }
    }
    if (!localUri.isNullOrBlank() && localUri.startsWith("content://")) {
        runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, Uri.parse(localUri))
                r.getFrameAtTime(0)?.asImageBitmap()
            } finally {
                r.release()
            }
        }.getOrNull()?.let { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
            return bmp
        }
    }
    return null
}


@Composable
private fun PlaybackSpeed(player: MediaPlayer, color: Color) {
    var rate by remember(player) { mutableStateOf(1f) }
    val notifyUser = rememberSessionNotice()
    TextButton(onClick = {
        val next = when (rate) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> 1f }
        runCatching {
            val playing = player.isPlaying
            player.playbackParams = player.playbackParams.setSpeed(next)
            if (!playing) player.pause()
            rate = next
        }.onFailure { notifyUser("当前设备不支持倍速") }
    }) { Text("${rate}×", color = color) }
}
