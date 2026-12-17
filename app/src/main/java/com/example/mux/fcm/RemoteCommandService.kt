package com.example.mux.fcm

import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.mux.MuxApplication
import com.example.mux.service.ProcessServerService
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives silent, data-only messages from FCM and turns them into commands.
 *
 * Never post a notification from here: data-only payloads are meant to be
 * handled silently, and the system delivers them only when the app is not
 * force-stopped.
 */
class RemoteCommandService : FirebaseMessagingService() {

    private val tokenStore: FcmTokenStore
        get() = (application as MuxApplication).fcmTokenStore

    /**
     * Called when a new registration token is issued (first launch, app restore,
     * token rotation). Persists it and hands it to the backend via work.
     */
    // onNewToken is deprecated in firebase-messaging 26.x in favour of onRegistered(FID);
    // it is still delivered on token creation/rotation, which is what we need here.
    @Suppress("DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        tokenStore.save(token)
        // Hand the token to the backend; NetworkType.CONNECTED keeps it queued until online.
        FcmTokenSyncWorker.enqueue(this)
        Log.i(TAG, "New FCM token: $token")
    }

    /** Invoked on the Firebase messaging thread (~20s budget); must not block. */
    override fun onMessageReceived(message: RemoteMessage) {
        val command = RemoteCommand.from(message.data)
        if (command == null) {
            Log.w(TAG, "Ignoring unrecognised payload: ${message.data.keys}")
            return
        }
        Log.i(TAG, "Received $command from ${message.from}")
        execute(command)
    }

    private fun execute(command: RemoteCommand) {
        when (command) {
            RemoteCommand.Ping -> Log.i(TAG, "Ping acknowledged")

            // Long-running or IO-bound work goes to WorkManager: the service can be
            // torn down at any moment, but the work request survives.
            RemoteCommand.CaptureDeviceState -> enqueueCapture()

            RemoteCommand.StopAllServers -> ProcessServerService.stopAll(this)

            is RemoteCommand.StartServer -> ProcessServerService.start(this, command.tag)
            is RemoteCommand.StopServer -> ProcessServerService.stop(this, command.tag)
        }
    }

    private fun enqueueCapture() {
        val request = OneTimeWorkRequestBuilder<DeviceStateCaptureWorker>().build()
        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
            DeviceStateCaptureWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    private companion object {
        const val TAG = "RemoteCommand"
    }
}
