package com.jarvis.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R

class JarvisForegroundService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var taskRunning = false

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        createChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_TASK -> {
                onStopTaskAction?.invoke()
                taskRunning = false
                updateNotification()
                return START_STICKY
            }
            ACTION_SET_TASK_RUNNING -> {
                taskRunning = intent.getBooleanExtra(EXTRA_TASK_RUNNING, false)
                updateNotification()
                return START_STICKY
            }
            ACTION_STOP_SERVICE -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        onServiceStarted?.invoke()
        return START_STICKY
    }

    override fun onDestroy() {
        isServiceRunning = false
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (taskRunning) {
            "running task"
        } else {
            "listening for hey jarvis"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Jarvis")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_jarvis_notif)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)

        if (taskRunning) {
            val stopIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, JarvisForegroundService::class.java).apply {
                    action = ACTION_STOP_TASK
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Stop", stopIntent)
        }

        return builder.build()
    }

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Jarvis",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "jarvis_background"
        private const val NOTIFICATION_ID = 1001
        private const val WAKE_LOCK_TAG = "Jarvis::WakeLock"

        private const val ACTION_START = "com.jarvis.assistant.action.START"
        private const val ACTION_STOP_SERVICE = "com.jarvis.assistant.action.STOP_SERVICE"
        private const val ACTION_STOP_TASK = "com.jarvis.assistant.action.STOP_TASK"
        private const val ACTION_SET_TASK_RUNNING = "com.jarvis.assistant.action.SET_TASK_RUNNING"
        private const val EXTRA_TASK_RUNNING = "task_running"

        @Volatile
        private var isServiceRunning = false

        @Volatile
        var onStopTaskAction: (() -> Unit)? = null

        @Volatile
        var onServiceStarted: (() -> Unit)? = null

        fun start(context: Context) {
            val intent = Intent(context, JarvisForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            if (!isServiceRunning) return
            val intent = Intent(context, JarvisForegroundService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching { context.startService(intent) }
        }

        fun updateTaskRunning(context: Context, running: Boolean) {
            if (!isServiceRunning) return
            val intent = Intent(context, JarvisForegroundService::class.java).apply {
                action = ACTION_SET_TASK_RUNNING
                putExtra(EXTRA_TASK_RUNNING, running)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}
