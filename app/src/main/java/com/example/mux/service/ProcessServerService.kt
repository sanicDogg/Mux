package com.example.mux.service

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.mux.MainActivity
import com.example.mux.MuxApplication
import com.example.mux.R
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.mux.app.process.manager.NativeProcessManager

/**
 * Keeps native servers alive while the app is backgrounded.
 *
 * An application-scoped child process is a prime Low Memory Killer candidate and gets
 * reclaimed with its process group. Running under a foreground service with a persistent
 * notification keeps the app process alive and gives the user an explicit Stop action.
 *
 * The service owns the *service* lifecycle only; process state stays in
 * [NativeProcessManager], which runs on its own `SupervisorJob() + Dispatchers.IO` scope.
 */
class ProcessServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val processManager: NativeProcessManager
        get() = (application as MuxApplication).nativeProcessManager

    /** Becomes `true` once a process has been observed running under this service. */
    @Volatile
    private var hasHostedProcess = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        serviceScope.launch {
            processManager.processStatuses.collect { statuses ->
                val running = statuses.values.filter { it.isRunning }
                if (running.isNotEmpty()) hasHostedProcess = true
                updateNotification(running)

                // Every hosted server is gone (crash or user stop): release the
                // foreground state so the notification does not linger.
                if (running.isEmpty() && hasHostedProcess) {
                    ServiceCompat.stopForeground(this@ProcessServerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // Must be promoted within ~5s of startForegroundService().
                goForeground(buildNotification(runningStatuses()))
            }

            ACTION_STOP_ALL -> serviceScope.launch {
                processManager.stopAllProcesses()
                ServiceCompat.stopForeground(this@ProcessServerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }

            ACTION_STOP_PROCESS -> {
                val tag = intent.getStringExtra(EXTRA_PROCESS_TAG)
                    ?.let { name -> ProcessTag.entries.firstOrNull { it.name == name } }
                if (tag != null) {
                    serviceScope.launch { processManager.stopProcess(tag) }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        // Safety net: never leave an orphaned child holding the SFTP port after the
        // service is torn down (swipe-away, system reclaim, app upgrade).
        processManager.stopAllProcessesAsync()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun runningStatuses(): List<ProcessStatus> =
        processManager.processStatuses.value.values.filter { it.isRunning }

    private fun goForeground(notification: Notification) {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    private fun updateNotification(running: List<ProcessStatus>) {
        if (!hasHostedProcess) return
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(running))
    }

    private fun buildNotification(running: List<ProcessStatus>): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ProcessServerService::class.java).setAction(ACTION_STOP_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.service_notification_title))
            .setContentText(describe(running))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.service_notification_action_stop), stopIntent)
            .build()
    }

    private fun describe(running: List<ProcessStatus>): String {
        if (running.isEmpty()) return getString(R.string.service_notification_text_starting)
        return running.joinToString(", ") { status ->
            val pid = status.pid?.toString() ?: getString(R.string.process_pid_unknown)
            "${status.tag}: $pid"
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.service_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.service_notification_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "com.example.mux.action.START_SERVER"
        const val ACTION_STOP_ALL = "com.example.mux.action.STOP_SERVER"
        const val ACTION_STOP_PROCESS = "com.example.mux.action.STOP_PROCESS"
        const val EXTRA_PROCESS_TAG = "com.example.mux.extra.PROCESS_TAG"

        private const val CHANNEL_ID = "mux_process_server"
        private const val NOTIFICATION_ID = 4201

        /** Promotes the service to the foreground so the running server survives backgrounding. */
        fun start(context: Context) {
            val intent = Intent(context, ProcessServerService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        /** Stops every managed process and removes the foreground notification. */
        fun stopAll(context: Context) {
            context.startService(
                Intent(context, ProcessServerService::class.java).setAction(ACTION_STOP_ALL)
            )
        }
    }
}
