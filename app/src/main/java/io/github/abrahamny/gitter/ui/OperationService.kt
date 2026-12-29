package io.github.abrahamny.gitter.ui

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.*

/** Keeps the process and CPU awake, and shows progress, while an operation runs. */
class OperationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "cancel") {
            Operations.cancel()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("git", "Git operations", NotificationManager.IMPORTANCE_LOW))
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, notice(Operations.task.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(1, notice(Operations.task.value))
        if (lock == null) lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gitter:operation").apply { acquire(60 * 60 * 1000L) }
        watching?.cancel()
        watching = scope.launch {
            Operations.task.collect {
                if (it == null || it.finished) stopSelf() else manager.notify(1, notice(it))
            }
        }
        return START_NOT_STICKY
    }

    private fun notice(task: Task?): Notification {
        val cancel = PendingIntent.getService(this, 0,
            Intent(this, OperationService::class.java).setAction("cancel"), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "git")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(task?.title ?: "Gitter")
            .setContentText(task?.detail)
            .setProgress(100, ((task?.fraction ?: 0f) * 100).toInt(), task?.fraction == null)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Cancel", cancel).build())
            .build()
    }

    /** Android 15 limits how long this kind of service may run. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Operations.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        lock?.let { if (it.isHeld) it.release() }
        scope.cancel()
    }
}
