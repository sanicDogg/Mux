package com.example.mux.service

import android.app.Application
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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.mux.MainActivity
import com.example.mux.MuxApplication
import com.example.mux.R
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Collections

interface ServerHost {
    val restartRequired: StateFlow<Boolean>
    fun start(tag: ProcessTag)
    fun stop(tag: ProcessTag)
    fun clearRestartRequired()
}

class ServiceBackedServerHost(private val app: Application) : ServerHost {
    override val restartRequired: StateFlow<Boolean> get() = ProcessServerService.restartRequired

    override fun start(tag: ProcessTag) = ProcessServerService.start(app, tag)

    override fun stop(tag: ProcessTag) = ProcessServerService.stop(app, tag)

    override fun clearRestartRequired() = ProcessServerService.clearRestartRequired()
}

class ProcessServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val processManager: NativeProcessManager
        get() = (application as MuxApplication).nativeProcessManager

    /** Tags this service was explicitly asked to host. */
    private val hosted: MutableSet<ProcessTag> = Collections.synchronizedSet(mutableSetOf())

    /** Tags observed running at least once, so a later disappearance means "crashed". */
    private val everRan: MutableSet<ProcessTag> = Collections.synchronizedSet(mutableSetOf())

    /** Set once `startForeground` succeeded; gates every `stopSelf` decision. */
    @Volatile
    private var isForeground = false

    /** Per-tag startup watchdogs, so a repeat request replaces rather than stacks them. */
    private val watchdogs: MutableMap<ProcessTag, Job> = Collections.synchronizedMap(mutableMapOf<ProcessTag, Job>())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        serviceScope.launch {
            processManager.processStatuses.collect { statuses ->
                statuses.values.filter { it.isRunning }.forEach { everRan.add(it.tag) }
                val crashed = synchronized(hosted) {
                    hosted.filter { tag -> tag in everRan && statuses[tag]?.isRunning == false }
                }
                if (crashed.isNotEmpty()) {
                    hosted.removeAll(crashed.toSet())
                }

                updateNotification(statuses)

                if (isForeground && hosted.isEmpty()) {
                    teardown()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SERVER -> {
                val tag = intent.processTag() ?: ProcessTag.RCLONE
                hosted.add(tag)
                // Must be promoted within ~5s of startForegroundService().
                goForeground(buildNotification(processManager.processStatuses.value))
                watchStartup(tag)
            }

            ACTION_STOP_PROCESS -> {
                val tag = intent.processTag()
                serviceScope.launch {
                    if (tag != null) {
                        processManager.stopProcess(tag)
                        hosted.remove(tag)
                        if (isForeground && hosted.isEmpty()) teardown()
                    }
                }
            }

            ACTION_STOP_ALL -> serviceScope.launch {
                processManager.stopAllProcesses()
                teardown()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        restartRequiredFlag.value = true
        processManager.stopAllProcessesAsync()
        teardown()
    }

    override fun onDestroy() {
        // Safety net: never leave an orphaned child holding the SFTP port after the
        // service is torn down (swipe-away, system reclaim, app upgrade).
        processManager.stopAllProcessesAsync()
        cancelWatchdogs()
        hosted.clear()
        everRan.clear()
        isForeground = false
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Releases the foreground when [tag] never actually starts.
     *
     * `ACTION_START_SERVER` only *requests* that this service host a tag — it cannot start the
     * child itself. Without this, a request whose spawn failed (denied permission, missing
     * binary, rejected config) leaves `hosted` non-empty forever, so the teardown in the status
     * collector never fires and the notification sticks on "Starting…". The everRan-based
     * crash detection cannot help here either: the process never ran, so it can never disappear.
     */
    private fun watchStartup(tag: ProcessTag) {
        cancelWatchdog(tag)
        watchdogs[tag] = serviceScope.launch {
            delay(STARTUP_GRACE_MS)
            if (processManager.processStatuses.value[tag]?.isRunning == true) return@launch

            Log.w(TAG, "$tag never started; releasing the foreground")
            hosted.remove(tag)
            if (isForeground && hosted.isEmpty()) teardown()
        }
    }

    private fun cancelWatchdog(tag: ProcessTag) {
        watchdogs.remove(tag)?.cancel()
    }

    private fun cancelWatchdogs() {
        val pending = synchronized(watchdogs) { watchdogs.values.toList() }
        pending.forEach { it.cancel() }
        watchdogs.clear()
    }

    private fun teardown() {
        isForeground = false
        cancelWatchdogs()
        hosted.clear()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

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
        isForeground = true
    }

    private fun updateNotification(statuses: Map<ProcessTag, ProcessStatus>) {
        if (!isForeground) return
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, buildNotification(statuses))
    }

    private fun buildNotification(statuses: Map<ProcessTag, ProcessStatus>): Notification {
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
            .setContentText(describe(statuses))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.service_notification_action_stop), stopIntent)
            .build()
    }

    private fun describe(statuses: Map<ProcessTag, ProcessStatus>): String {
        val running = synchronized(hosted) { hosted.toSet() }
            .mapNotNull { statuses[it] }
            .filter { it.isRunning }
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

    private fun Intent.processTag(): ProcessTag? =
        getStringExtra(EXTRA_PROCESS_TAG)
            ?.let { name -> ProcessTag.entries.firstOrNull { it.name == name } }

    companion object {
        private const val TAG = "ProcessServer"

        private const val STARTUP_GRACE_MS = 15_000L

        const val ACTION_START_SERVER = "com.example.mux.action.START_SERVER"
        const val ACTION_STOP_ALL = "com.example.mux.action.STOP_SERVER"
        const val ACTION_STOP_PROCESS = "com.example.mux.action.STOP_PROCESS"
        const val EXTRA_PROCESS_TAG = "com.example.mux.extra.PROCESS_TAG"

        private const val CHANNEL_ID = "mux_process_server"
        private const val NOTIFICATION_ID = 4201

        private val restartRequiredFlag = MutableStateFlow(false)

        val restartRequired: StateFlow<Boolean> = restartRequiredFlag.asStateFlow()

        fun clearRestartRequired() {
            restartRequiredFlag.value = false
        }

        fun start(context: Context, tag: ProcessTag) {
            val intent = Intent(context, ProcessServerService::class.java)
                .setAction(ACTION_START_SERVER)
                .putExtra(EXTRA_PROCESS_TAG, tag.name)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context, tag: ProcessTag) {
            val intent = Intent(context, ProcessServerService::class.java)
                .setAction(ACTION_STOP_PROCESS)
                .putExtra(EXTRA_PROCESS_TAG, tag.name)
            context.startService(intent)
        }

        fun stopAll(context: Context) {
            context.startService(
                Intent(context, ProcessServerService::class.java).setAction(ACTION_STOP_ALL)
            )
        }
    }
}
