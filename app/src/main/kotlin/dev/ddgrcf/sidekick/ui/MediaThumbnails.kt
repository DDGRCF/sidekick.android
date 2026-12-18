package dev.ddgrcf.sidekick.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.Base64
import kotlinx.coroutines.Dispatchers

internal val imagePreviewDispatcher = Dispatchers.IO.limitedParallelism(2)

private fun sampleOptions(bounds: BitmapFactory.Options, maxDim: Int) = BitmapFactory.Options().apply {
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    inSampleSize = 1
    while (inSampleSize < (1 shl 30) && longest / inSampleSize > maxDim) inSampleSize *= 2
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
    if (maxDim <= 0) return null
    val cacheKey = mediaBitmapCacheKey(localPath, localUri, thumbnailB64, maxDim)
    if (cacheKey != null) {
        RenderCaches.getBitmap(cacheKey)?.let { return it }
    }
    val filePath = localPath ?: localUri?.takeIf { it.startsWith("/") }
    if (!filePath.isNullOrBlank()) {
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, opts)
            val decodeOpts = sampleOptions(opts, maxDim)
            BitmapFactory.decodeFile(filePath, decodeOpts)?.asImageBitmap()
        }.getOrNull()?.let { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
            return bmp
        }
    }
    if (!thumbnailB64.isNullOrBlank()) {
        return runCatching {
            val raw = Base64.getDecoder().decode(thumbnailB64)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
            BitmapFactory.decodeByteArray(raw, 0, raw.size, sampleOptions(bounds, maxDim))?.asImageBitmap()
        }.getOrNull()?.also { bmp ->
            cacheKey?.let { RenderCaches.putBitmap(it, bmp) }
        }
    }
    return null
}

// Keep native video decoders out of concurrent list composition.
internal val videoPosterDispatcher = Dispatchers.IO.limitedParallelism(1)

private fun MediaMetadataRetriever.posterFrame(): ImageBitmap? {
    if (android.os.Build.VERSION.SDK_INT < 27) return getFrameAtTime(0)?.asImageBitmap()
    return getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 960, 960)?.asImageBitmap()
}

internal fun videoPosterCacheKey(
    localPath: String?,
    localUri: String?,
    thumbnailB64: String?,
): String? {
    val id = localPath ?: localUri ?: thumbnailB64?.let { "${it.hashCode()}:${it.length}" }
    return id?.let { "vid:$it" }
}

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
                r.posterFrame()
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
                r.posterFrame()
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

internal fun decodeUriImage(context: Context, uri: Uri, maxDim: Int): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val resolver = context.contentResolver
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth < 1 || bounds.outHeight < 1) return null
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, sampleOptions(bounds, maxDim)) }?.asImageBitmap()
}.getOrNull()
