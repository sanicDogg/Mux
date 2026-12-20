package com.example.mux.fcm

import com.example.mux.process.model.ProcessTag

/**
 * A command decoded from a data-only FCM payload.
 *
 * Only [KEY_COMMAND] and [KEY_PARAM] are ever read, and only the known command
 * names below map to actions, so an unexpected or malformed payload is inert.
 */
sealed interface RemoteCommand {

    /**
     * Re-encodes this command into the payload shape [Companion.from] accepts.
     *
     * The FCM callback hands commands to WorkManager as string input data, so a command
     * has to survive a round-trip through [toData] and [Companion.from] unchanged. Keeping
     * both directions in one place means the worker cannot invent an encoding that the
     * receiver would then reject.
     */
    fun toData(): Map<String, String>

    data object Ping : RemoteCommand {
        const val NAME = "ping"

        override fun toData(): Map<String, String> = mapOf(KEY_COMMAND to NAME)
    }

    data object CaptureDeviceState : RemoteCommand {
        override fun toData(): Map<String, String> = mapOf(KEY_COMMAND to CMD_CAPTURE_DEVICE_STATE)
    }

    data object StopAllServers : RemoteCommand {
        override fun toData(): Map<String, String> = mapOf(KEY_COMMAND to CMD_STOP_ALL)
    }

    data class StartServer(val tag: ProcessTag) : RemoteCommand {
        override fun toData(): Map<String, String> =
            mapOf(KEY_COMMAND to CMD_START_SERVER, KEY_PARAM to tag.name)
    }

    data class StopServer(val tag: ProcessTag) : RemoteCommand {
        override fun toData(): Map<String, String> =
            mapOf(KEY_COMMAND to CMD_STOP_SERVER, KEY_PARAM to tag.name)
    }

    companion object {
        const val KEY_COMMAND = "command"
        const val KEY_PARAM = "param"

        /** Returns null when the payload is not a command this build understands. */
        fun from(data: Map<String, String>): RemoteCommand? =
            when (data[KEY_COMMAND]?.trim()?.lowercase()) {
                Ping.NAME -> Ping
                CMD_CAPTURE_DEVICE_STATE -> CaptureDeviceState
                CMD_STOP_ALL -> StopAllServers
                CMD_START_SERVER -> processTag(data[KEY_PARAM])?.let(::StartServer)
                CMD_STOP_SERVER -> processTag(data[KEY_PARAM])?.let(::StopServer)
                else -> null
            }

        private fun processTag(param: String?): ProcessTag? =
            param?.trim()?.uppercase()?.let { name ->
                ProcessTag.entries.firstOrNull { it.name == name }
            }
    }
}

/**
 * `true` for the commands [RemoteCommandWorker] executes.
 *
 * The server commands qualify because they spawn processes. [RemoteCommand.Ping] qualifies
 * because acknowledging it is a network POST, which has no business blocking the messaging
 * callback's ~20s budget. [RemoteCommand.CaptureDeviceState] keeps its own worker, so it never
 * shares one of these unique-work slots.
 */
internal val RemoteCommand.isDeferredToWorker: Boolean
    get() = when (this) {
        RemoteCommand.CaptureDeviceState -> false
        RemoteCommand.Ping,
        RemoteCommand.StopAllServers,
        is RemoteCommand.StartServer,
        is RemoteCommand.StopServer,
        -> true
    }

private const val CMD_CAPTURE_DEVICE_STATE = "capture_device_state"
private const val CMD_STOP_ALL = "stop_all"
private const val CMD_START_SERVER = "start_server"
private const val CMD_STOP_SERVER = "stop_server"
