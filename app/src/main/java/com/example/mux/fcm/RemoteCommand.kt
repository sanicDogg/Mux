package com.example.mux.fcm

import com.example.mux.process.model.ProcessTag

/**
 * A command decoded from a data-only FCM payload.
 *
 * Only [KEY_COMMAND] and [KEY_PARAM] are ever read, and only the known command
 * names below map to actions, so an unexpected or malformed payload is inert.
 */
sealed interface RemoteCommand {

    data object Ping : RemoteCommand

    data object CaptureDeviceState : RemoteCommand

    data object StopAllServers : RemoteCommand

    data class StartServer(val tag: ProcessTag) : RemoteCommand

    data class StopServer(val tag: ProcessTag) : RemoteCommand

    companion object {
        const val KEY_COMMAND = "command"
        const val KEY_PARAM = "param"

        private const val CMD_PING = "ping"
        private const val CMD_CAPTURE_DEVICE_STATE = "capture_device_state"
        private const val CMD_STOP_ALL = "stop_all"
        private const val CMD_START_SERVER = "start_server"
        private const val CMD_STOP_SERVER = "stop_server"

        /** Returns null when the payload is not a command this build understands. */
        fun from(data: Map<String, String>): RemoteCommand? =
            when (data[KEY_COMMAND]?.trim()?.lowercase()) {
                CMD_PING -> Ping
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
