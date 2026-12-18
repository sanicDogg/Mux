package com.example.mux.fcm

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.mux.MuxApplication

/**
 * Runs the device-state capture + forwarding off the FCM callback, so the
 * messaging service can return immediately and the work survives process death.
 */
class DeviceStateCaptureWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val tracker = (applicationContext as MuxApplication).deviceStateTracker
        return tracker.captureAndSend().fold(
            onSuccess = {
                Log.i(TAG, "Remote device-state capture forwarded")
                Result.success()
            },
            onFailure = { error ->
                Log.w(
                    TAG,
                    "Remote capture failed (attempt ${runAttemptCount + 1}/$MAX_ATTEMPTS): " +
                        "${error::class.simpleName}",
                )
                if (runAttemptCount + 1 >= MAX_ATTEMPTS) Result.failure() else Result.retry()
            },
        )
    }

    companion object {
        /** Unique name, so repeated commands collapse instead of queueing duplicates. */
        const val UNIQUE_WORK_NAME = "fcm_capture_device_state"

        private const val TAG = "FCM/Capture"
        private const val MAX_ATTEMPTS = 3
    }
}
