package io.github.wolvie1975.tvdash.display

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import io.github.wolvie1975.tvdash.R
import io.github.wolvie1975.tvdash.tv.TvActivity

/**
 * Low-importance ongoing notification shown while the TV is connected.
 * Tapping it (or its action) opens [TvActivity] on the external display via a
 * PendingIntent, which is exempt from Android's background-activity launch block.
 */
object TvReturnNotification {
    private const val TAG = "tvdash-return-notif"
    private const val CHANNEL_ID = "tv_return"
    private const val NOTIFICATION_ID = 4102

    fun show(context: Context, displayId: Int) {
        if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "TV connection",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Quick way back to tvdash on the TV"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
            val intent = Intent(context, TvActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
            val pending = PendingIntent.getActivity(
                context,
                displayId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                options
            )
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("tvdash is on the TV")
                .setContentText("Tap to bring tvdash back to the front")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pending)
                .addAction(Notification.Action.Builder(null, "Back to tvdash", pending).build())
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        }.onFailure {
            Log.w(TAG, "could not post return notification: $it")
        }
    }

    fun cancel(context: Context) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }
}
