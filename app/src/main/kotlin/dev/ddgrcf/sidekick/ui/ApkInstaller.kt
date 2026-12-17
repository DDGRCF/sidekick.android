package dev.ddgrcf.sidekick.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

internal const val APK_MIME_TYPE = "application/vnd.android.package-archive"

internal fun isApkMedia(mimeType: String, filename: String): Boolean =
    mimeType.equals(APK_MIME_TYPE, ignoreCase = true) ||
        filename.endsWith(".apk", ignoreCase = true)

/**
 * Opens or installs a downloaded workspace media file via [FileProvider].
 * Returns a short user-facing status/error hint if user action is needed, or null when launched.
 */
internal fun openOrInstallMediaFile(
    context: Context,
    file: File,
    mimeType: String,
    filename: String = file.name,
): String? {
    if (!file.exists() || file.length() <= 0L) {
        return "文件尚未就绪，请重新下载"
    }
    val uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrElse {
        return "无法生成安全文件访问地址: ${it.message ?: "未知错误"}"
    }

    return openOrInstallMediaUri(context, uri, mimeType, filename)
}

internal fun openOrInstallMediaUri(context: Context, uri: Uri, mimeType: String, filename: String): String? {
    if (isApkMedia(mimeType, filename) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !context.packageManager.canRequestPackageInstalls()
    ) {
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(settingsIntent) }
        return "请先开启“允许安装未知应用”，授权后再点安装"
    }

    val resolvedMime = when {
        isApkMedia(mimeType, filename) -> APK_MIME_TYPE
        mimeType.isNotBlank() -> mimeType
        else -> "*/*"
    }
    return openWithFallback(context, uri, resolvedMime)
}
