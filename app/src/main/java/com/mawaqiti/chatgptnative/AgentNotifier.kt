package com.mawaqiti.chatgptnative

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Sends agent results and discoveries to the phone's notification shade.
 * The chat remains the primary record; notifications are short pointers to it.
 */
object AgentNotifier {
    const val CHANNEL_ID = "agent_updates"
    const val PERMISSION_REQUEST = 7104
    const val NOTIFY_ANSWER = 8201
    const val NOTIFY_FAILURE = 8202
    private const val MAX_TITLE = 80
    private const val MAX_TEXT = 240

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "تحديثات الوكيل", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "نتائج المهام واكتشافات الوكيل من الإنترنت"
            }
        )
    }

    /** Asks for the runtime notification permission on Android 13+. Call from an Activity. */
    fun requestPermissionIfNeeded(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), PERMISSION_REQUEST)
    }

    fun notify(context: Context, id: Int, title: String, text: String) {
        try {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            ensureChannel(context)
            val open = PendingIntent.getActivity(
                context, id,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle(title.take(MAX_TITLE))
                .setContentText(text.take(MAX_TEXT))
                .setStyle(NotificationCompat.BigTextStyle().bigText(text.take(1000)))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission was revoked between the check and the call; the chat still holds the result.
        }
    }
}
