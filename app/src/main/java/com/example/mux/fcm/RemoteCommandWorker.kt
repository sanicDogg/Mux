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
import com.example.mux.process.model.ProcessTag
import com.example.mux.service.LocalNetworkAccess
import com.example.mux.service.ServiceBackedServerHost
import java.util.concurrent.TimeUnit

/**
 * Runs a start/stop command's *slow* half outside the FCM callback.
 *
 * Two reasons the spawn cannot happen in [RemoteCommandService]:
 *
 *  * **Time.** The messaging thread has a ~20s budget and a start can take longer than that
 *    (config validation, a bundled binary being unpacked, the 300 ms startup probe).
 *  * **Ordering.** The foreground promotion has already happened in the receiver, inside its
 *    high-priority allowlist window, which is the only place `startForegroundService` is legal.
 *    This worker therefore never promotes; it only spawns, and [RemoteServerCommands] clears the
 *    foreground again if the spawn fails.
 *
 * The command is re-decoded from [inputData] via [RemoteCommand.from], so the payload the worker
 * acts on is exactly the payload the receiver validated.
 */
class RemoteCommandWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val data = inputData.keyValueMap.toStringMap()
        val command = RemoteCommand.from(data)
        if (command == null) {
            // Either an unknown command name or a value WorkManager did not store as a String;
            // both mean this build cannot act on the request, so report the shape that arrived.
            Log.w(
                TAG,
                "Unusable command input: keys=${data.keys}, " +
                        "nonStringValues=${inputData.keyValueMap.size - data.size}",
            )
            return Result.failure()
        }

        val app = applicationContext as MuxApplication

        val outcome = when (command) {
            RemoteCommand.Ping -> {
                val acknowledgement = PingAcknowledgement(
                    dataForwarder = app.dataForwarder,
                    settingsRepository = app.settingsRepository,
                )
                acknowledgement.send()
            }

            RemoteCommand.CaptureDeviceState -> {
                // Has its own worker (DeviceStateCaptureWorker); enqueueing it here is a caller bug.
                Log.w(TAG, "Ignoring non-deferred command $command")
                return Result.failure()
            }

            else -> {
                val commands = RemoteServerCommands(
                    serverHost = ServiceBackedServerHost(app),
                    rcloneProcessController = app.rcloneProcessController,
                    rsyncDaemonController = app.rsyncDaemonController,
                    tunaProcessController = app.tunaProcessController,
                    configManager = app.rcloneConfigManager,
                    logRepository = app.processLogRepository,
                    isLocalNetworkGranted = { LocalNetworkAccess.isGranted(app) },
                )

                when (command) {
                    is RemoteCommand.StartServer -> commands.start(command.tag)
                    is RemoteCommand.StopServer -> commands.stop(command.tag)
                    RemoteCommand.StopAllServers -> commands.stopAll()
                    // Every remaining case was handled above.
                    RemoteCommand.Ping, RemoteCommand.CaptureDeviceState ->
                        error("unreachable: handled above")
                }
            }
        }

        return when (outcome) {
            is ServerCommandResult.Done -> {
                if (command == RemoteCommand.Ping) {
                    Log.i(TAG, "Ping acknowledged: ${outcome.detail}")
                } else {
                    Log.i(TAG, "Remote $command succeeded: ${outcome.detail}")
                }
                Result.success()
            }

            is ServerCommandResult.Rejected -> {
                // Denied permission or an unservable protocol: retrying re-sends the same refusal.
                Log.w(TAG, "Remote $command rejected: ${outcome.detail}")
                Result.failure()
            }

            is ServerCommandResult.TransientFailure -> {
                Log.w(
                    TAG,
                    "Remote $command failed (attempt ${runAttemptCount + 1}/$MAX_ATTEMPTS): " +
                            outcome.error::class.simpleName,
                )
                if (runAttemptCount + 1 >= MAX_ATTEMPTS) Result.failure() else Result.retry()
            }
        }
    }

    companion object {
        /** Prefix of every unique work name; each command gets its own suffix. */
        private const val UNIQUE_WORK_PREFIX = "fcm_remote_command"

        /** Suffix for [RemoteCommand.StopAllServers], which no single tag owns. */
        const val UNIQUE_WORK_NAME_ALL = "${UNIQUE_WORK_PREFIX}_ALL"

        /**
         * Suffix for [RemoteCommand.Ping].
         *
         * Ping needs its own slot: without it, the `else` branch would file every acknowledgement
         * under [UNIQUE_WORK_NAME_ALL], where `ExistingWorkPolicy.REPLACE` would let a ping cancel
         * a pending `stop_all` — and a `stop_all` cancel a pending acknowledgement.
         */
        const val UNIQUE_WORK_NAME_PING = "${UNIQUE_WORK_PREFIX}_PING"

        private const val TAG = "FCM/Worker"
        private const val MAX_ATTEMPTS = 3

        /**
         * Enqueues [command], replacing any command still pending for the same target.
         *
         * Work is keyed **per [ProcessTag]** rather than by one shared name. With a single name,
         * a `stop_server RCLONE` would `REPLACE` a `start_server RSYNC` that was still between
         * promoting the foreground and spawning its child, leaving the daemon half-started with
         * nothing but the startup watchdog to clean it up. Per-tag keys keep unrelated servers
         * independent while preserving the ordering that matters: a later command for the *same*
         * tag supersedes the earlier one.
         *
         * [RemoteCommand.StopAllServers] additionally cancels the per-tag chains first, so a
         * `start` queued a moment earlier cannot resurrect a process the `stop_all` just killed.
         */
        fun enqueue(context: Context, command: RemoteCommand) {
            val workManager = WorkManager.getInstance(context.applicationContext)

            if (command == RemoteCommand.StopAllServers) {
                // Cancel before enqueueing, so a pending start cannot run after the stop.
                ProcessTag.entries.forEach { tag ->
                    workManager.cancelUniqueWork(uniqueWorkName(tag))
                }
            }

            val request = OneTimeWorkRequestBuilder<RemoteCommandWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(
                            if (command == RemoteCommand.Ping) {
                                NetworkType.CONNECTED
                            } else {
                                NetworkType.NOT_REQUIRED
                            },
                        )
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(workDataOf(*command.toData().toWorkData()))
                .build()

            workManager.enqueueUniqueWork(
                uniqueWorkNameFor(command),
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        /** Unique work name for a single tag's start/stop chain. */
        fun uniqueWorkName(tag: ProcessTag): String = "${UNIQUE_WORK_PREFIX}_${tag.name}"

        private fun uniqueWorkNameFor(command: RemoteCommand): String = when (command) {
            is RemoteCommand.StartServer -> uniqueWorkName(command.tag)
            is RemoteCommand.StopServer -> uniqueWorkName(command.tag)
            RemoteCommand.Ping -> UNIQUE_WORK_NAME_PING
            else -> UNIQUE_WORK_NAME_ALL
        }

        private fun Map<String, String>.toWorkData(): Array<Pair<String, Any?>> =
            entries.map { (key, value) -> key to (value as Any?) }.toTypedArray()
    }
}

/**
 * WorkManager stores input data as a `Map<String, Any?>`, but every value this worker reads is a
 * string it wrote itself through [RemoteCommand.toData]. Non-string values are dropped here and
 * reported by the caller rather than silently coerced.
 */
private fun Map<String, Any?>.toStringMap(): Map<String, String> =
    entries.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()
