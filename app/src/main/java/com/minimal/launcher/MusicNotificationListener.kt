package com.minimal.launcher

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

class MusicNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() { refreshBadges() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) { refreshBadges() }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { refreshBadges() }
    override fun onListenerDisconnected() { NotificationBadges.update(emptyList()) }
    override fun onDestroy() {
        NotificationBadges.update(emptyList())
        super.onDestroy()
    }

    private fun refreshBadges() {
        val entries = try {
            activeNotifications.orEmpty().map { sbn ->
                NotificationCounts.Entry(
                    NotificationCounts.App(sbn.packageName, sbn.user.hashCode()),
                    if (sbn.isGroup) sbn.groupKey else null,
                    sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                    sbn.isOngoing
                )
            }
        } catch (_: SecurityException) { emptyList() }
        NotificationBadges.update(entries)
    }

    companion object {
        fun isEnabled(ctx: Context) =
            NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
    }
}
