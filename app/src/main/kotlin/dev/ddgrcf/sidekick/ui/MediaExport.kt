package dev.ddgrcf.sidekick.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Exporting a fetched media file out of the app cache: save into the public Pictures/Sidekick
 * (images) or Download/Sidekick (everything else) collections, or share through the system
 * chooser. Returns a user-facing message to toast (or null when there is nothing to report).
 */
internal fun uniqueMediaFilename(desired: String, exists: (String) -> Boolean): String {
    if (!exists(desired)) return desired
    val ext = desired.substringAfterLast('.', "")
    val stem = if (ext.isEmpty()) desired else desired.dropLast(ext.length + 1)
    var i = 1
    while (true) {
        val candidate = if (ext.isEmpty()) "$stem ($i)" else "$stem ($i).$ext"
        if (!exists(candidate)) return candidate
        i++
    }
}

internal fun inferMediaMime(name: String, fallback: String): String {
    if (fallback.isNotBlank()) return fallback
    return when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        else -> "application/octet-stream"
    }
}

internal suspend fun saveMediaToPublicStorage(
    context: Context,
    src: File,
    mimeType: String,
    displayName: String,
): String = saveMediaToPublicStorageResult(context, src, mimeType, displayName).first

/** Like [saveMediaToPublicStorage] but also returns the public uri on success (for a View action). */
internal suspend fun saveMediaToPublicStorageResult(
    context: Context,
    src: File,
    mimeType: String,
    displayName: String,
): Pair<String, String?> = withContext(Dispatchers.IO) {
    if (!src.exists() || src.length() <= 0L) {
        return@withContext "文件尚未就绪，请重新下载" to null
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        return@withContext "系统版本不支持直接保存，请使用分享保存" to null
    }
    val isImage = mimeType.startsWith("image/")
    val collection = if (isImage) {
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    } else {
        MediaStore.Downloads.EXTERNAL_CONTENT_URI
    }
    val relativePath = if (isImage) "Pictures/Sidekick" else "Download/Sidekick"
    val resolver = context.contentResolver
    val existing = mutableSetOf<String>()
    runCatching {
        resolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            // MediaStore stores RELATIVE_PATH with a trailing slash; without it the
            // existing-names query matches nothing and dedup never engages.
            arrayOf("$relativePath/"),
            null,
        )?.use { cursor ->
            val idx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                cursor.getString(idx)?.let(existing::add)
            }
        }
    }
    val uniqueName = uniqueMediaFilename(displayName, existing::contains)
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
        ?: return@withContext "保存失败：无法创建文件" to null
    try {
        val copied = resolver.openOutputStream(uri)?.use { out ->
            src.inputStream().use { input -> input.copyTo(out) }
        } ?: error("output stream unavailable")
        check(copied > 0L) { "empty output" }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        "已保存到 $relativePath" to uri.toString()
    } catch (t: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        "保存失败：${humanizeTransferError(t.message?.takeIf { it.isNotBlank() } ?: "未知错误")}" to null
    }
}

internal fun shareMediaFile(
    context: Context,
    src: File,
    mimeType: String,
    title: String,
): String? {
    if (!src.exists() || src.length() <= 0L) return "文件尚未就绪，请重新下载"
    val uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", src)
    }.getOrElse { return "无法生成安全文件访问地址: ${it.message ?: "未知错误"}" }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType.ifBlank { "application/octet-stream" }
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return runCatching {
        context.startActivity(
            Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.fold({ null }, { "没有可分享的应用" })
}
