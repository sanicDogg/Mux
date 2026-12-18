package com.example.mux.fcm

/**
 * Decides whether an incoming FCM message came from this app's own Firebase project.
 *
 * A data-only message is an unauthenticated command channel by default: FCM authenticates the
 * *transport*, not the *sender's intent*. Anything holding the project credentials — a
 * compromised or misconfigured backend included — could otherwise drive `start_server` or
 * `stop_all` on the device. Checking `from` against the project's sender id is the cheapest
 * control that rejects a message injected with a different project's credentials.
 */
internal object FcmSenderVerification {

    /**
     * @param from [com.google.firebase.messaging.RemoteMessage.getFrom] — the sender id of the
     *   project that dispatched the message, or `null` when FCM did not populate it.
     * @param expectedSenderId the project's sender id, from the `gcm_defaultSenderId` resource
     *   that the google-services plugin generates out of `google-services.json`.
     *
     * @return `true` only when both are known and equal. Fails closed: a blank expected id, a
     *   `null` sender, or an unconfigured project all reject, because the alternative is
     *   silently trusting an unauthenticated payload.
     */
    fun isTrusted(from: String?, expectedSenderId: String?): Boolean {
        if (from.isNullOrBlank()) return false
        if (expectedSenderId.isNullOrBlank()) return false
        return from == expectedSenderId
    }
}
