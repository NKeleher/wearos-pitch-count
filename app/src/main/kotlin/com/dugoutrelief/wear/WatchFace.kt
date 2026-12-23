package com.dugoutrelief.wear

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status

/**
 * The game on the watch face, one tap from the count, and what keeps the app in
 * view when the watch dims. Needs no service: every pitch is saved as it
 * happens. Without the coach's permission it isn't there, and nothing else changes.
 */
class WatchFace(
    private val context: Context,
) {
    private val notifications = NotificationManagerCompat.from(context)
    private val channel by lazy {
        notifications.createNotificationChannel(
            NotificationChannelCompat
                .Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW) // no sound or buzz of its own
                .setName(context.getString(R.string.channel))
                .build(),
        )
        CHANNEL
    }

    // What it says now, and how old the game was then.
    private var said: String? = null
    private var saidAt = 0L

    /** "#12: 18 of 85", so never a name; null takes it away, and so do 6 hours without a change. */
    fun show(
        count: String?,
        changedAt: Long,
    ) {
        val left = changedAt + GAME_MS - System.currentTimeMillis()
        if (count == null || left <= 0) {
            said = null
            return notifications.cancel(ID)
        }
        // The same words again, for an undo or an inning: only its 6 hours need moving on, and not each time.
        if (count == said && changedAt - saidAt < REFRESH_MS) return
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat
                .Builder(context, channel)
                .setSmallIcon(R.drawable.ic_watch_face)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(count)
                .setContentIntent(open)
                .setCategory(NotificationCompat.CATEGORY_WORKOUT) // it sets how high the watch ranks it
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(left)
        OngoingActivity
            .Builder(context, ID, notification)
            .setStatus(Status.Builder().addTemplate(count).build())
            .build()
            .apply(context)
        notifications.notify(ID, notification.build())
        said = count
        saidAt = changedAt
    }

    private companion object {
        const val ID = 1
        const val CHANNEL = "game"
        const val REFRESH_MS = 15 * 60 * 1000L
        const val GAME_MS = 6 * 60 * 60 * 1000L // the game is probably over
    }
}
