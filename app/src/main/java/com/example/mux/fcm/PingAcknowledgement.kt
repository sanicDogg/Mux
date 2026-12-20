package com.example.mux.fcm

import android.os.Build
import com.example.mux.data.forwarder.DataForwarder
import com.example.mux.data.repository.SettingsRepository
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val JSON = Json { encodeDefaults = true }

/**
 * Body POSTed to the backend to confirm a `ping` command reached this device.
 *
 * There is deliberately no correlation id: the FCM payload only carries `command`, so there is
 * nothing to echo back. The acknowledgement is identified by [type] + [acknowledgedAt], which is
 * enough for the server to record "this device answered" without inventing an id both sides would
 * have to agree on.
 */
@Serializable
data class PingAckPayload(
    @SerialName("type")
    val type: String = TYPE,

    /** The command this acknowledges, mirrored from the FCM payload. */
    @SerialName("command")
    val command: String = RemoteCommand.Ping.NAME,

    @SerialName("deviceModel")
    val deviceModel: String,

    @SerialName("sdkInt")
    val sdkInt: Int,

    @SerialName("acknowledgedAt")
    val acknowledgedAt: Long,
) {
    companion object {
        const val TYPE = "PING_ACK"
    }
}

/**
 * POSTs a [PingAckPayload] to the endpoint derived from the configured server URL.
 *
 * Runs inside [RemoteCommandWorker] rather than [RemoteCommandService]: the messaging callback has
 * a ~20s budget, and a POST can outlive it. The [DataForwarder] is the same one the notification
 * and device-state channels use, so the acknowledgement authenticates with the existing
 * `X-Api-Key` header and reuses the shared timeouts.
 */
internal class PingAcknowledgement(
    private val dataForwarder: DataForwarder,
    private val settingsRepository: SettingsRepository,
    private val deviceInfo: () -> DeviceInfo = ::currentDeviceInfo,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /**
     * @return [ServerCommandResult.Done] once the backend answered 2xx,
     *   [ServerCommandResult.Rejected] for a failure a retry cannot fix (bad endpoint, HTTP 4xx),
     *   or [ServerCommandResult.TransientFailure] for a transport error worth another attempt.
     */
    suspend fun send(): ServerCommandResult {
        val endpoint = commandAckEndpoint(settingsRepository.getServerUrl())
        val (model, sdkInt) = deviceInfo()
        val payload = PingAckPayload(
            deviceModel = model,
            sdkInt = sdkInt,
            acknowledgedAt = clock(),
        )

        return dataForwarder
            .forwardDataToEndpoint(JSON.encodeToString(payload), endpoint)
            .fold(
                onSuccess = { ServerCommandResult.Done("acknowledged to $endpoint") },
                onFailure = { error ->
                    if (error.isPermanentSyncFailure()) {
                        ServerCommandResult.Rejected(
                            error.message ?: error::class.simpleName.orEmpty(),
                        )
                    } else {
                        ServerCommandResult.TransientFailure(error)
                    }
                },
            )
    }
}

/** The device fields carried on the acknowledgement, injected so tests stay off `android.os.Build`. */
internal data class DeviceInfo(val model: String, val sdkInt: Int)

private fun currentDeviceInfo(): DeviceInfo = DeviceInfo(
    model = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
    sdkInt = Build.VERSION.SDK_INT,
)

/**
 * Derives the acknowledgement endpoint from the configured server URL.
 *
 * Anchors on the `/api` root rather than appending to whatever was configured, so every sibling
 * path maps to the same acknowledgement endpoint:
 *
 * * `http://host:8080/api/pushes` → `http://host:8080/api/command/ack`
 * * `http://host:8080/api/notifications` → `http://host:8080/api/command/ack`
 * * `http://host:8080/api` → `http://host:8080/api/command/ack`
 *
 * Appending blindly would have produced `/api/pushes/command/ack` or, for the notification
 * channel's `/api/notifications` default, `/api/notifications/command/ack`. A URL with no `/api`
 * segment keeps its whole base, which is the best guess available without a dedicated setting.
 */
internal fun commandAckEndpoint(serverUrl: String): String {
    val base = serverUrl.trim().trimEnd('/')
    if (base.isEmpty()) return base

    val apiRoot = apiRootEndIndex(base)
    val root = if (apiRoot >= 0) base.substring(0, apiRoot) else base
    return root + ACK_PATH
}

/** End index of the last path-segment `/api`, or -1 when the URL has none. */
private fun apiRootEndIndex(url: String): Int {
    val index = url.lastIndexOf(API_SEGMENT)
    if (index < 0) return -1

    val after = index + API_SEGMENT.length
    // Reject a host that merely starts with it, e.g. http://api.example.com/pushes.
    val isSegmentEnd = after == url.length || url[after] == '/'
    return if (isSegmentEnd) after else -1
}

private const val API_SEGMENT = "/api"
private const val ACK_PATH = "/command/ack"
