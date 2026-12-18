package com.example.mux.fcm

import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RcloneProcessController
import com.example.mux.process.rclone.ServerSettings
import com.example.mux.process.repository.ProcessLogRepository
import com.example.mux.process.rsync.RsyncDaemonController
import com.example.mux.process.tuna.TunaProcessController
import com.example.mux.service.ServerHost
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What one remote server command produced, so the worker can decide on a retry. */
internal sealed interface ServerCommandResult {

    /** The command completed and the outcome is final. Nothing to retry. */
    data class Done(val detail: String) : ServerCommandResult

    /** The command could not run for a reason a retry cannot fix (denied permission, bad config). */
    data class Rejected(val detail: String) : ServerCommandResult

    /** The process failed to start for a transient reason; a later attempt may succeed. */
    data class TransientFailure(val error: Throwable) : ServerCommandResult
}

/**
 * Applies a start/stop command to the real process controllers.
 *
 * The FCM receiver cannot do this itself: `ProcessServerService` only owns the foreground
 * lifecycle and the notification, so sending it `ACTION_START_SERVER` promotes the service
 * without ever spawning a child. Everything below mirrors what `DashboardViewModel` does from
 * the UI — the binary is launched with the same controller — so a remote command and a tap on
 * the dashboard produce the same end state.
 *
 * The foreground promotion is *not* done here: it has to happen inside the FCM callback's
 * allowlist window, so [RemoteCommandService] promotes and this class spawns. A failed spawn
 * calls [stopHost] to avoid leaving an orphan notification.
 *
 * Runs off the FCM callback thread, inside [RemoteCommandWorker].
 */
internal class RemoteServerCommands(
    private val serverHost: ServerHost,
    private val rcloneProcessController: RcloneProcessController,
    private val rsyncDaemonController: RsyncDaemonController,
    private val tunaProcessController: TunaProcessController,
    private val configManager: RcloneConfigManager,
    private val logRepository: ProcessLogRepository,
    private val isLocalNetworkGranted: () -> Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /**
     * Starts the process behind [tag].
     *
     * The config is loaded here rather than passed in: the server that runs must be the one
     * configured when the command arrives, not when the message was enqueued. A queued start
     * that waits for the network would otherwise resurrect a stale port or root path.
     */
    suspend fun start(tag: ProcessTag): ServerCommandResult {
        // CUSTOM has no controller behind it, so there is nothing to spawn.
        if (tag.hasNoController()) return ServerCommandResult.Rejected("$tag is not a server.")

        // Without the grant the platform drops inbound SYNs silently, so a "started" server
        // would look hung to every client. Refusing is more honest than a phantom success.
        if (!isLocalNetworkGranted()) {
            logRepository.addLog(
                tag,
                LogSource.STDERR,
                "[SYSTEM] Remote start of $tag refused: local network access is denied.",
            )
            return ServerCommandResult.Rejected("Local network access is denied.")
        }

        val settings = withContext(ioDispatcher) { configManager.loadConfig() }

        // Tuna is a tunnel, not a server: it needs an address that already accepts connections,
        // so it is started only for a protocol that advertises one.
        if (tag == ProcessTag.TUNA) return startTunnel(settings)

        // A repeat command must not be retried as a failure: NativeProcessManager rejects a
        // second start with IllegalStateException("already running"), which would otherwise burn
        // every attempt and report a scary failure for a server that is serving fine.
        if (isRunning(tag)) {
            // The foreground was promoted by RemoteCommandService; keep it aligned with reality.
            serverHost.clearRestartRequired()
            return ServerCommandResult.Done("$tag was already running.")
        }

        // The foreground promotion happened in RemoteCommandService, inside the high-priority
        // allowlist window: a worker runs on a background context, where startForegroundService
        // throws ForegroundServiceStartNotAllowedException. From here on this only spawns, and
        // stopHost() is what releases a promotion whose spawn failed.
        serverHost.clearRestartRequired()

        val result = when (tag) {
            ProcessTag.RCLONE -> rcloneProcessController.startServer(settings)
            ProcessTag.RSYNC -> rsyncDaemonController.startDaemon(settings)
            ProcessTag.TUNA, ProcessTag.CUSTOM -> error("unreachable: handled above")
        }

        return result.fold(
            onSuccess = { started ->
                ServerCommandResult.Done("$tag started (PID: ${started.pid ?: "unknown"}).")
            },
            onFailure = { error ->
                // Same cleanup as the UI: a failed start must not leave the service foreground.
                stopHost(tag)
                logRepository.addLog(tag, LogSource.STDERR, "[SYSTEM] Remote start failed: ${error.message}")
                ServerCommandResult.TransientFailure(error)
            },
        )
    }

    suspend fun stop(tag: ProcessTag): ServerCommandResult {
        if (tag.hasNoController()) return ServerCommandResult.Rejected("$tag is not a server.")

        val stopped = when (tag) {
            ProcessTag.RCLONE -> rcloneProcessController.stopServer()
            ProcessTag.RSYNC -> rsyncDaemonController.stopDaemon()
            ProcessTag.TUNA -> tunaProcessController.stopTunnel()
            ProcessTag.CUSTOM -> error("unreachable: handled above")
        }
        // Release the foreground slot even when the child was already gone.
        stopHost(tag)

        return ServerCommandResult.Done(
            if (stopped) "$tag stopped." else "$tag was not running.",
        )
    }

    /**
     * Stops every process this app can start.
     *
     * `stopAllProcesses()` alone is not enough: `serverHost.stop()` is what releases the
     * foreground slot, and without it the notification would outlive the processes it reports.
     */
    suspend fun stopAll(): ServerCommandResult {
        val failures = ProcessTag.entries
            .filterNot { it.hasNoController() }
            .mapNotNull { tag -> (stop(tag) as? ServerCommandResult.Rejected)?.detail }

        return if (failures.isEmpty()) {
            ServerCommandResult.Done("All servers stopped.")
        } else {
            ServerCommandResult.Rejected(failures.joinToString("; "))
        }
    }

    private suspend fun startTunnel(settings: ServerSettings): ServerCommandResult {
        // NFS (and anything else without authentication) must stay off a public URL.
        val tunnel = rcloneProcessController.tunnelConfig(settings)
            ?: rsyncDaemonController.tunnelConfig(settings)
                .takeIf { rsyncDaemonController.isDaemonRunning() }
            ?: return ServerCommandResult.Rejected(
                "${settings.rclone.protocol.label} cannot be tunnelled.",
            )

        if (tunaProcessController.isTunnelRunning()) {
            serverHost.clearRestartRequired()
            return ServerCommandResult.Done("TUNA was already running.")
        }

        // As for the servers: the promotion belongs to the receiver's allowlist window.
        serverHost.clearRestartRequired()

        return tunaProcessController.startTunnel(tunnel).fold(
            onSuccess = { ServerCommandResult.Done("Tuna tunnel started.") },
            onFailure = { error ->
                stopHost(ProcessTag.TUNA)
                ServerCommandResult.TransientFailure(error)
            },
        )
    }

    /** Mirrors [ProcessTag] onto the controller that owns it, without spawning anything. */
    private fun isRunning(tag: ProcessTag): Boolean = when (tag) {
        ProcessTag.RCLONE -> rcloneProcessController.isServerRunning()
        ProcessTag.RSYNC -> rsyncDaemonController.isDaemonRunning()
        ProcessTag.TUNA -> tunaProcessController.isTunnelRunning()
        ProcessTag.CUSTOM -> false
    }

    /**
     * Releases the foreground slot, ignoring a refusal.
     *
     * `ProcessServerService` is reached with `startService`, which Android 8+ rejects when the
     * app is backgrounded and the service is not already running. The child has been stopped by
     * the controller at this point, so there is nothing left to keep alive and a refusal is
     * harmless rather than an error worth propagating.
     */
    private fun stopHost(tag: ProcessTag) {
        runCatching { serverHost.stop(tag) }
            .onFailure { error ->
                logRepository.addLog(tag, LogSource.STDERR, "[SYSTEM] Foreground release skipped: ${error.message}")
            }
    }
}

/** `true` for tags with no process controller behind them. */
private fun ProcessTag.hasNoController(): Boolean = this == ProcessTag.CUSTOM
