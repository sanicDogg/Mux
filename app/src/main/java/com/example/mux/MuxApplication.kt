package com.example.mux

import android.app.Application
import com.example.mux.data.forwarder.DataForwarder
import com.example.mux.data.forwarder.KtorDataForwarder
import com.example.mux.data.repository.NotificationLogRepository
import com.example.mux.data.repository.SettingsRepository
import com.example.mux.data.repository.SettingsRepositoryImpl
import com.example.mux.fcm.FcmTokenStore
import com.example.mux.fcm.FcmTokenSyncWorker
import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RcloneProcessController
import com.example.mux.process.repository.DefaultProcessLogRepository
import com.example.mux.process.repository.ProcessLogRepository
import com.example.mux.process.rsync.RsyncDaemonController
import com.example.mux.process.tuna.TunaProcessController
import com.example.mux.service.AppNotificationListenerService
import com.example.mux.service.DeviceStateEngine
import com.example.mux.service.DeviceStateTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class MuxApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val ioDispatcher = Dispatchers.IO

    val processLogRepository: ProcessLogRepository by lazy {
        DefaultProcessLogRepository()
    }

    val nativeProcessManager: NativeProcessManager by lazy {
        NativeProcessManager(processLogRepository, this)
    }

    val binaryManager: BinaryManager by lazy {
        BinaryManager(this)
    }

    val rcloneConfigManager: RcloneConfigManager by lazy {
        RcloneConfigManager(filesDir)
    }

    val rcloneProcessController: RcloneProcessController by lazy {
        RcloneProcessController(
            processManager = nativeProcessManager,
            binaryManager = binaryManager,
            configManager = rcloneConfigManager,
            logRepository = processLogRepository,
            ioDispatcher = ioDispatcher,
        )
    }

    val rsyncDaemonController: RsyncDaemonController by lazy {
        RsyncDaemonController(
            processManager = nativeProcessManager,
            binaryManager = binaryManager,
            configManager = rcloneConfigManager,
            logRepository = processLogRepository,
            ioDispatcher = ioDispatcher,
        )
    }

    val tunaProcessController: TunaProcessController by lazy {
        TunaProcessController(nativeProcessManager, binaryManager, processLogRepository)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepositoryImpl(this)
    }

    val notificationLogRepository: NotificationLogRepository by lazy {
        AppNotificationListenerService.logRepository
    }

    val dataForwarder: DataForwarder by lazy {
        KtorDataForwarder(settingsRepository)
    }

    val deviceStateEngine: DeviceStateEngine by lazy {
        DeviceStateEngine(
            context = this,
            settingsRepository = settingsRepository,
            dataForwarder = dataForwarder,
            scope = applicationScope,
        )
    }

    val deviceStateTracker: DeviceStateTracker by lazy { deviceStateEngine }

    val fcmTokenStore: FcmTokenStore by lazy { FcmTokenStore(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this

        applicationScope.launch {
            settingsRepository.isDeviceStateForwardingEnabled
                .distinctUntilChanged()
                .collect { enabled ->
                    if (enabled) deviceStateEngine.start() else deviceStateEngine.stop()
                }
        }

        // The FCM token is only useful to the server that owns the current endpoint and
        // API key, so any change to them re-publishes it.
        applicationScope.launch {
            combine(
                settingsRepository.serverUrl,
                settingsRepository.apiKey,
            ) { url, key -> url to key }
                .distinctUntilChanged()
                .collect { FcmTokenSyncWorker.enqueue(this@MuxApplication) }
        }
    }

    companion object {
        lateinit var instance: MuxApplication
            private set
    }
}
