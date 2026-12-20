package com.example.mux.fcm

import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.mux.MuxApplication
import com.example.mux.R
import com.example.mux.service.ServiceBackedServerHost
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives silent, data-only messages from FCM and turns them into commands.
 *
 * Never post a notification from here: data-only payloads are meant to be
 * handled silently, and the system delivers them only when the app is not
 * force-stopped.
 *
 * This class does only the two things that are bound to the messaging callback:
 * promoting the foreground service, and enqueueing the work. Everything slow or
 * retryable happens in a worker — including acknowledging a `ping`, which is an HTTP POST.
 */
class RemoteCommandService : FirebaseMessagingService() {

    private val tokenStore: FcmTokenStore
        get() = (application as MuxApplication).fcmTokenStore

    private val serverHost by lazy { ServiceBackedServerHost(application) }

    /**
     * Called when a new registration token is issued (first launch, app restore,
     * token rotation). Persists it and hands it to the backend via work.
     */
    // onNewToken is deprecated in firebase-messaging 26.x in favour of onRegistered(FID);
    // it is still delivered on token creation/rotation, which is what we need here.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        tokenStore.save(token)
        // Hand the token to the backend; NetworkType.CONNECTED keeps it queued until online.
        FcmTokenSyncWorker.enqueue(this)
        // Redacted: the raw token is a durable device identifier, and logcat is not private.
        Log.i(TAG, "New FCM token: …${token.takeLast(TOKEN_TAIL)}")
    }

    /** Invoked on the Firebase messaging thread (~20s budget); must not block. */
    override fun onMessageReceived(message: RemoteMessage) {
        if (!isTrustedSender(message.from)) {
            Log.w(TAG, "Ignoring message from untrusted sender: ${message.from}")
            return
        }

        val command = RemoteCommand.from(message.data)
        if (command == null) {
            Log.w(TAG, "Ignoring unrecognised payload: ${message.data.keys}")
            return
        }
        Log.i(TAG, "Received $command from ${message.from}")
        execute(command)
    }

    private fun execute(command: RemoteCommand) {
        when {
            command == RemoteCommand.CaptureDeviceState -> enqueueCapture()

            // Long-running or IO-bound work goes to WorkManager: the service can be
            // torn down at any moment, but the work request survives. Ping belongs here too,
            // because acknowledging it is a network POST that the ~20s messaging budget
            // cannot be trusted to absorb.
            command.isDeferredToWorker -> {
                if (command is RemoteCommand.StartServer) {
                    runCatching { serverHost.start(command.tag) }
                        .onFailure { error ->
                            Log.w(TAG, "Foreground promotion refused for ${command.tag}", error)
                        }
                }
                RemoteCommandWorker.enqueue(this, command)
            }

            else -> Log.w(TAG, "No handler for $command")
        }
    }

    private fun isTrustedSender(from: String?): Boolean {
        val expected = runCatching {
            getString(R.string.gcm_defaultSenderId)
        }.getOrNull()

        return FcmSenderVerification.isTrusted(from, expected)
    }

    private fun enqueueCapture() {
        val request = OneTimeWorkRequestBuilder<DeviceStateCaptureWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
            DeviceStateCaptureWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private companion object {
        const val TAG = "FCM/Service"

        /** Enough of the token to correlate two log lines, not enough to reuse it. */
        private const val TOKEN_TAIL = 6
    }
}
