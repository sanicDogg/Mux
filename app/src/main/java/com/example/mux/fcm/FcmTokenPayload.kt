package com.example.mux.fcm

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Body POSTed to the backend when the registration token changes.
 *
 * [type] mirrors the `type` discriminator the notification payloads already use,
 * so a single endpoint can route it without guessing from the shape.
 */
@Serializable
data class FcmTokenPayload(
    @SerialName("type")
    val type: String = TYPE,

    @SerialName("fcmToken")
    val fcmToken: String,

    @SerialName("deviceModel")
    val deviceModel: String,

    @SerialName("sdkInt")
    val sdkInt: Int,

    @SerialName("syncedAt")
    val syncedAt: Long,
) {
    companion object {
        const val TYPE = "FCM_TOKEN"
    }
}
