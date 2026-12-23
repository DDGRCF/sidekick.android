package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Exporting a fetched media file out of the app cache: save into the public Pictures/Sidekick
 * (images) or Download/Sidekick (everything else) collections, or share through the system
 * chooser. Returns a user-facing message to toast (or null when there is nothing to report).
 */
internal fun safeDisplayName(name: String): String =
    name.substringAfterLast('/').substringAfterLast('\\').trim()
        .filterNot { it.isISOControl() }.takeUnless { it.isBlank() || it == "." || it == ".." } ?: "attachment"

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
    if (fallback.isNotBlank() && fallback != "application/octet-stream") return fallback
    return when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "html", "htm" -> "text/html"
        "xhtml" -> "application/xhtml+xml"
        "md", "markdown" -> "text/markdown"
        "csv" -> "text/csv"
        "tsv" -> "text/tab-separated-values"
        "json" -> "application/json"
        "txt", "log" -> "text/plain"
        "avif" -> "image/avif"
        "mov" -> "video/quicktime"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "opus" -> "audio/opus"
        "svg" -> "image/svg+xml"
        "pdf" -> "application/pdf"
        "apk" -> "application/vnd.android.package-archive"
        "zip" -> "application/zip"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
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
        return@withContext tr(R.string.docklet_file_not_ready_download_it_again) to null
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        return@withContext tr(R.string.docklet_this_system_version_cannot_save_directly) to null
    }
    val (collection, relativePath) = when {
        mimeType.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "Pictures/Sidekick"
        mimeType.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "Movies/Sidekick"
        mimeType.startsWith("audio/") -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "Music/Sidekick"
        else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to "Download/Sidekick"
    }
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
    val uniqueName = uniqueMediaFilename(safeDisplayName(displayName), existing::contains)
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
        ?: return@withContext tr(R.string.docklet_save_failed_unable_to_create_file) to null
    try {
        val copied = resolver.openOutputStream(uri)?.use { out ->
            src.inputStream().use { input ->
                val buffer = ByteArray(65536)
                var written = 0L
                while (true) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    written += count
                }
                written
            }
        } ?: error("output stream unavailable")
        check(copied > 0L && copied == src.length()) { "empty output" }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        check(resolver.update(uri, values, null, null) == 1)
        tr(R.string.docklet_saved_to, relativePath) to uri.toString()
    } catch (t: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        if (t is kotlinx.coroutines.CancellationException) throw t
        tr(R.string.docklet_save_failed, humanizeTransferError(t.message?.takeIf { it.isNotBlank() } ?: tr(R.string.docklet_unknown_error))) to null
    }
}

internal fun shareMediaFile(
    context: Context,
    src: File,
    mimeType: String,
    title: String,
): String? {
    if (!src.exists() || src.length() <= 0L) return tr(R.string.docklet_file_not_ready_download_it_again)
    val uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", src)
    }.getOrElse { return tr(R.string.docklet_could_not_create_a_secure_file, it.message ?: tr(R.string.docklet_unknown_error)) }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType.ifBlank { "application/octet-stream" }
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return runCatching {
        context.startActivity(
            Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.fold({ null }, { tr(R.string.docklet_no_app_available_for_sharing) })
}
