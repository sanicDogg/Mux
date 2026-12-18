package com.example.mux.fcm

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.security.MessageDigest

/**
 * Persists the registration token and what the backend already knows about it.
 *
 * SharedPreferences is used deliberately: [RemoteCommandService.onNewToken] may
 * run in a process the system is about to kill, so the write must not depend on
 * a coroutine that could be cancelled first.
 */
class FcmTokenStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Emits the current token and every later rotation. */
    val token: Flow<String?> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_TOKEN) trySend(prefs.getString(KEY_TOKEN, null))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(prefs.getString(KEY_TOKEN, null))
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun current(): String? = prefs.getString(KEY_TOKEN, null)

    fun save(token: String) {
        prefs.edit(commit = true) { putString(KEY_TOKEN, token) }
    }

    /**
     * True when this exact (token, endpoint, credential) combination was already
     * accepted. Comparing the whole fingerprint — not just the token — is what makes
     * a server URL or API key change re-publish an otherwise unchanged token to the
     * new destination.
     */
    fun isSynced(fingerprint: String): Boolean =
        prefs.getString(KEY_SYNCED_FINGERPRINT, null) == fingerprint

    fun markSynced(fingerprint: String) {
        prefs.edit { putString(KEY_SYNCED_FINGERPRINT, fingerprint) }
    }

    private companion object {
        const val PREFS_NAME = "mux_fcm"
        const val KEY_TOKEN = "fcm_registration_token"

        /** Replaces the pre-fingerprint keys, so the first run after upgrade re-syncs once. */
        const val KEY_SYNCED_FINGERPRINT = "fcm_synced_fingerprint"
    }
}

/**
 * Identity of a completed sync: the token, the endpoint it was sent to, and the
 * credential it was authorized with.
 *
 * Hashed rather than persisted verbatim so the API key never lands in
 * SharedPreferences in clear text, and the stored value stays a fixed length.
 * [endpoint] is the URL derived from the configured server URL, so it already
 * tracks whether the destination moved.
 */
internal fun tokenSyncFingerprint(token: String, endpoint: String, apiKey: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest("$token\u0000$endpoint\u0000$apiKey".toByteArray(Charsets.UTF_8))
        .joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xFF) }
