package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.i18n.tr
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
import dev.ddgrcf.sidekick.R

private const val TRANSFER_CHANNEL_ID = "transfers"

private val transferNotifIds = mutableMapOf<String, Int>()
private val lastPosted = mutableMapOf<String, Long>()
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
    bridge: String,
    session: String,
) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return
    }
    if (!context.downloadOptions().getBoolean("notify", true)) return
    val now = android.os.SystemClock.elapsedRealtime()
    synchronized(transferNotifIds) {
        val last = lastPosted[transferId]
        if (last != null && now - last < 1000L) return
        lastPosted[transferId] = now
    }
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        nm.getNotificationChannel(TRANSFER_CHANNEL_ID) == null
    ) {
        nm.createNotificationChannel(
            NotificationChannel(TRANSFER_CHANNEL_ID, tr(R.string.docklet_transfer_downloads), NotificationManager.IMPORTANCE_LOW).apply {
                description = tr(R.string.docklet_file_download_progress)
            },
        )
    }
    val openApp = PendingIntent.getActivity(
        context,
        transferNotifId(transferId),
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (bridge.isNotBlank() && session.isNotBlank()) {
                putExtra(MainActivity.EXTRA_NAV_BRIDGE_ID, bridge)
                putExtra(MainActivity.EXTRA_NAV_SESSION_ID, session)
            }
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val builder = Notification.Builder(context, TRANSFER_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_sidekick)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setSubText(tr(R.string.docklet_downloading_3))
        .setContentTitle(title.ifBlank { tr(R.string.docklet_attachment) })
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
    val id = synchronized(transferNotifIds) {
        lastPosted.remove(transferId)
        transferNotifIds.remove(transferId)
    } ?: return
    runCatching {
        context.getSystemService(NotificationManager::class.java)?.cancel(id)
    }
}
