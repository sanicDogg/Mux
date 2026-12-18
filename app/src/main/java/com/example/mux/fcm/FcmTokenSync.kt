package com.example.mux.fcm

import android.os.Build
import android.util.Log
import com.example.mux.MuxApplication
import com.example.mux.data.forwarder.ForwardingException
import kotlinx.serialization.json.Json

private const val TAG = "FCM/Sync"

private val JSON = Json { encodeDefaults = true }

/** Outcome of one sync attempt, before the worker maps it onto a [androidx.work.ListenableWorker.Result]. */
internal sealed interface SyncOutcome {
    data object Synced : SyncOutcome

    /** The token already reached this endpoint with this credential; nothing was sent. */
    data object AlreadySynced : SyncOutcome

    /** No registration token has been issued yet; the next `onNewToken` will retry. */
    data object NoToken : SyncOutcome

    data class Failed(val error: Throwable) : SyncOutcome
}

/**
 * Publishes the stored token to the endpoint derived from the current settings.
 *
 * Shared by [FcmTokenSyncWorker] (background, retried) and the manual "send now"
 * action in Settings (foreground, one shot), so both obey the same endpoint
 * derivation and fingerprint rules.
 *
 * @param force re-send even when the fingerprint says this token already landed.
 */
internal suspend fun MuxApplication.syncFcmToken(force: Boolean = false): SyncOutcome {
    val token = fcmTokenStore.current()
    if (token.isNullOrBlank()) {
        Log.i(TAG, "No FCM token yet; skipping sync")
        return SyncOutcome.NoToken
    }

    val endpoint = tokenSyncEndpoint(settingsRepository.getServerUrl())
    val fingerprint = tokenSyncFingerprint(
        token = token,
        endpoint = endpoint,
        apiKey = settingsRepository.getApiKey(),
    )
    if (!force && fcmTokenStore.isSynced(fingerprint)) {
        Log.d(TAG, "Token already synced to $endpoint with the current credential")
        return SyncOutcome.AlreadySynced
    }

    val payload = FcmTokenPayload(
        fcmToken = token,
        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        sdkInt = Build.VERSION.SDK_INT,
        syncedAt = System.currentTimeMillis(),
    )

    return dataForwarder
        .forwardDataToEndpoint(JSON.encodeToString(payload), endpoint)
        .fold(
            onSuccess = {
                fcmTokenStore.markSynced(fingerprint)
                Log.i(TAG, "FCM token synced to $endpoint")
                SyncOutcome.Synced
            },
            onFailure = { error ->
                Log.w(TAG, "Token sync failed: ${error::class.simpleName}")
                SyncOutcome.Failed(error)
            },
        )
}

/**
 * Retrying cannot fix a rejected endpoint or malformed body, so those fail fast
 * instead of burning battery on backoff.
 */
internal fun Throwable.isPermanentSyncFailure(): Boolean = when (this) {
    is ForwardingException.InvalidEndpoint -> true
    is ForwardingException.HttpFailure -> statusCode in 400..499
    else -> false
}

/**
 * Derives the token endpoint from the configured push URL.
 *
 * `http://host:8080/api/pushes` and `http://host:8080/api` both map to
 * `http://host:8080/api/fcm-token`, so the existing "Push endpoint" setting
 * needs no extra field.
 */
internal fun tokenSyncEndpoint(serverUrl: String): String {
    val base = serverUrl.trim().trimEnd('/')
    return when {
        base.isEmpty() -> base
        base.endsWith(PUSHES_SUFFIX) -> base.removeSuffix(PUSHES_SUFFIX) + TOKEN_PATH
        else -> base + TOKEN_PATH
    }
}

private const val PUSHES_SUFFIX = "/pushes"
private const val TOKEN_PATH = "/fcm-token"
