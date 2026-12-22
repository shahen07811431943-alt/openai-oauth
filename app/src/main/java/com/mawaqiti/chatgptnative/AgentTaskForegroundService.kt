package com.mawaqiti.chatgptnative

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Keeps the user-visible agent task monitor alive while Termux jobs are active.
 * Termux remains the process executor; this service monitors the durable task journal.
 */
class AgentTaskForegroundService : Service() {
    private val monitor = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var stopping = false
    @Volatile private var monitorScheduled = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val taskId = intent?.getStringExtra(EXTRA_TASK_ID).orEmpty()
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "مهمة الوكيل قيد التنفيذ" }
        startForeground(NOTIFICATION_ID, notification(title))
        if (monitor.isShutdown) return START_NOT_STICKY
        if (!monitorScheduled) {
            monitorScheduled = true
            monitor.scheduleWithFixedDelay({
            if (stopping) return@scheduleWithFixedDelay
            try {
                // Reconcile Termux's on-disk job journal before deciding whether
                // the foreground monitor can stop. This prevents completed jobs
                // from remaining "running" when the chat UI is no longer polling.
                CodexToolRuntime.recoverPersistedJobs(this)
                val active = AgentTaskStore(this).activeTaskCount()
                if (active <= 0) {
                    stopping = true
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    val text = if (taskId.isBlank()) "هناك $active مهام نشطة أو بانتظار التنفيذ"
                        else "هناك $active مهام نشطة — تتم متابعة سجل التنفيذ"
                    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.notify(NOTIFICATION_ID, notification(text))
                }
            } catch (_: Exception) {
                // Keep the foreground notification visible if the task journal is temporarily unavailable.
            }
            }, 5, 8, TimeUnit.SECONDS)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopping = true
        monitor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("مساعد ChatGPT يعمل")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "مهام الوكيل", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "إشعار مستمر أثناء تنفيذ مهام الوكيل في Termux"
                    setShowBadge(false)
                }
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "agent_tasks"
        private const val NOTIFICATION_ID = 7401
        private const val EXTRA_TASK_ID = "task_id"
        private const val EXTRA_TITLE = "task_title"

        fun start(context: Context, taskId: String, title: String = "تنفيذ مهمة في Termux") {
            val intent = Intent(context, AgentTaskForegroundService::class.java)
                .putExtra(EXTRA_TASK_ID, taskId)
                .putExtra(EXTRA_TITLE, title)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }
}
