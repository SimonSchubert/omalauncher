package dev.omalauncher.system

import dev.omalauncher.R
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dev.omalauncher.voice.HasVoiceHost

fun Context.postNotification(
    channel: String,
    channelName: String,
    title: String,
    text: String?,
): Boolean {
    val nm = getSystemService(NotificationManager::class.java)
    if (!nm.areNotificationsEnabled()) return false
    nm.createNotificationChannel(NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_DEFAULT))
    if (nm.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return false
    val open = PendingIntent.getActivity(this, 0, Intent(this, (applicationContext as HasVoiceHost).homeScreen), PendingIntent.FLAG_IMMUTABLE)
    val n =
        Notification
            .Builder(this, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(text?.let { Notification.BigTextStyle().bigText(it) })
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
    nm.notify(channel, NotificationIds.next(), n)
    return true
}

private object NotificationIds {
    private var last = 0

    @Synchronized
    fun next(): Int {
        last = maxOf(last + 1, (System.currentTimeMillis() / 1000 % Int.MAX_VALUE).toInt())
        return last
    }
}

fun Context.postLinuxNotification(
    title: String,
    text: String?,
) = postNotification("linux", getString(R.string.linux_notify_channel), title, text)
