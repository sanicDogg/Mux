package com.example.mux.fcm

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.mux.MuxApplication
import java.util.concurrent.TimeUnit

/**
 * Publishes the current FCM registration token to the backend, so the server can
 * address this device without a manual token paste.
 *
 * The endpoint and its credential are read at run time rather than at enqueue
 * time: a token that rotates while the device is offline still lands on
 * whatever endpoint is configured when the network comes back.
 *
 * Progress is recorded as a fingerprint of (token, endpoint, API key), so editing
 * the server URL or credential re-publishes an unchanged token to the new
 * destination instead of being deduplicated away.
 */
class FcmTokenSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as MuxApplication

        // A manual "send now" bypasses the dedupe a matching fingerprint would apply.
        val force = inputData.getBoolean(KEY_FORCE_SYNC, false)

        return when (val outcome = app.syncFcmToken(force)) {
            SyncOutcome.Synced, SyncOutcome.AlreadySynced, SyncOutcome.NoToken -> Result.success()

            is SyncOutcome.Failed -> {
                Log.w(
                    TAG,
                    "Attempt ${runAttemptCount + 1}/$MAX_ATTEMPTS failed: " +
                        "${outcome.error::class.simpleName}",
                )
                when {
                    outcome.error.isPermanentSyncFailure() -> Result.failure()
                    runAttemptCount + 1 >= MAX_ATTEMPTS -> Result.failure()
                    else -> Result.retry()
                }
            }
        }
    }

    companion object {
        /** Replacement collapses queued work, so only the newest token is published. */
        const val UNIQUE_WORK_NAME = "fcm_sync_token"

        private const val KEY_FORCE_SYNC = "force_sync"
        private const val TAG = "FCM/Sync"
        private const val MAX_ATTEMPTS = 5

        /**
         * Replaces any queued sync: a newer token or endpoint invalidates the old one.
         *
         * @param force re-publish even when this token already reached this endpoint
         *   with this credential, so Settings can offer a manual retry.
         */
        fun enqueue(context: Context, force: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<FcmTokenSyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(workDataOf(KEY_FORCE_SYNC to force))
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
