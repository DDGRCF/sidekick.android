package dev.ddgrcf.sidekick.ui

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dev.ddgrcf.sidekick.MainActivity

private const val TRANSFER_CHANNEL_ID = "transfers"

private val transferNotifIds = mutableMapOf<String, Int>()
private val nextTransferNotifId = java.util.concurrent.atomic.AtomicInteger(10_000)

/** Stable per-transfer notification id (hash collisions would merge distinct transfers). */
private fun transferNotifId(transferId: String): Int =
    synchronized(transferNotifIds) {
        transferNotifIds.getOrPut(transferId) { nextTransferNotifId.incrementAndGet() }
    }

/**
 * Ongoing progress notification for a single transfer, keyed by [transferId]. Posted from the
 * download loops (throttled by the callers) so a transfer stays visible while the app is
 * backgrounded; cancelled as soon as the transfer settles. No-ops without the notifications
 * permission or a notification manager, matching the foreground service's framework style.
 */
internal fun notifyTransferProgress(
    context: Context,
    transferId: String,
    title: String,
    bytes: Long,
    total: Long,
    speedPerSec: Long = 0L,
) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return
    }
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        nm.getNotificationChannel(TRANSFER_CHANNEL_ID) == null
    ) {
        nm.createNotificationChannel(
            NotificationChannel(TRANSFER_CHANNEL_ID, "传输下载", NotificationManager.IMPORTANCE_LOW).apply {
                description = "文件下载进度"
            },
        )
    }
    val openApp = PendingIntent.getActivity(
        context,
        transferNotifId(transferId),
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val builder = Notification.Builder(context, TRANSFER_CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(title.ifBlank { "文件下载" })
        .setContentText(transferProgressLabel(bytes, total, speedPerSec))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(openApp)
    if (total > 0L) {
        val pct = ((bytes * 100) / total).toInt().coerceIn(0, 100)
        builder.setProgress(100, pct, false)
    } else {
        builder.setProgress(0, 0, true)
    }
    runCatching { nm.notify(transferNotifId(transferId), builder.build()) }
}

internal fun cancelTransferNotification(context: Context, transferId: String) {
    val id = synchronized(transferNotifIds) { transferNotifIds.remove(transferId) }
    runCatching {
        context.getSystemService(NotificationManager::class.java)?.cancel(id ?: transferId.hashCode())
    }
}
