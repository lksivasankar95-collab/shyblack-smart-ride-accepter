package com.shyblack.shyblack_smart_ride_accepter.entitlement

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.shyblack.shyblack_smart_ride_accepter.BuildConfig
import java.security.PublicKey

/**
 * Holds the latest server-signed entitlement token and the device session id
 * and answers "may a real acceptance tap run right now?".
 *
 * Nothing stored here is trusted on its own: every check re-verifies the
 * token signature, the signed-in Firebase uid, the session id, the boot and
 * the token's age on the monotonic clock ([EntitlementPolicy]).
 */
object EntitlementGate {
    private const val TAG = "ShyBlackEntitlement"
    private const val PREFS = "shyblack_entitlement"
    private const val KEY_TOKEN = "token"
    private const val KEY_RECEIVED_ELAPSED = "received_elapsed_ms"
    private const val KEY_BOOT_COUNT = "boot_count"
    private const val KEY_SESSION_ID = "session_id"
    private const val KEY_SESSION_REVOKED = "session_revoked"
    private const val KEY_SESSION_UID = "session_uid"
    private const val KEY_PASS_ENDED = "pass_ended"

    private val publicKey: PublicKey? by lazy {
        EntitlementTokenVerifier.parsePublicKey(BuildConfig.ENTITLEMENT_PUBLIC_KEY)
    }

    val isConfigured: Boolean get() = publicKey != null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun currentUid(): String? = try {
        FirebaseAuth.getInstance().currentUser?.uid
    } catch (_: Exception) {
        null // Firebase not initialised: not signed in
    }

    private fun bootCount(context: Context): Int = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (_: Exception) {
        -1
    }

    fun sessionId(context: Context): String? =
        prefs(context).getString(KEY_SESSION_ID, null)

    /** Firebase uid the stored session was created for (null if unknown). */
    fun sessionUid(context: Context): String? =
        prefs(context).getString(KEY_SESSION_UID, null)

    fun isSessionRevoked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SESSION_REVOKED, false)

    /** Called by Flutter after the backend created this device's session. */
    @Synchronized
    fun setSession(context: Context, sessionId: String, uid: String? = null) {
        prefs(context).edit()
            .putString(KEY_SESSION_ID, sessionId)
            .putString(KEY_SESSION_UID, uid)
            .putBoolean(KEY_SESSION_REVOKED, false)
            .remove(KEY_TOKEN)
            .remove(KEY_PASS_ENDED)
            .apply()
    }

    /**
     * Stores a token only if it verifies for the current user and session.
     * Returns whether it was accepted.
     */
    @Synchronized
    fun ingestToken(context: Context, token: String): Boolean {
        val claims = EntitlementTokenVerifier.verify(token, publicKey)
        val uid = currentUid()
        val sid = sessionId(context)
        if (claims == null || uid == null || claims.uid != uid || claims.sessionId != sid) {
            Log.i(TAG, "Entitlement token rejected")
            return false
        }
        prefs(context).edit()
            .putString(KEY_TOKEN, token)
            .remove(KEY_PASS_ENDED)
            .putLong(KEY_RECEIVED_ELAPSED, SystemClock.elapsedRealtime())
            .putInt(KEY_BOOT_COUNT, bootCount(context))
            .apply()
        return true
    }

    /** Drops the token (expiry, revoked entitlement, backend said no). */
    @Synchronized
    fun clearToken(context: Context) {
        prefs(context).edit().remove(KEY_TOKEN).apply()
    }

    /**
     * SE1: the server answered that there is no running pass. Only for telling
     * the driver; it never allows a tap. A failed request never sets it.
     */
    @Synchronized
    fun markPassEnded(context: Context) {
        prefs(context).edit().remove(KEY_TOKEN).putBoolean(KEY_PASS_ENDED, true).apply()
    }

    fun isPassEnded(context: Context): Boolean = prefs(context).getBoolean(KEY_PASS_ENDED, false)

    /** Why a tap is withheld when [isValid] is false (History and Diagnostics). */
    fun blockReason(context: Context): String =
        if (isPassEnded(context)) "blocked_pass_ended" else "blocked_subscription_not_verified"

    /** The server revoked this device's session (another phone signed in). */
    @Synchronized
    fun markSessionRevoked(context: Context) {
        prefs(context).edit()
            .remove(KEY_TOKEN)
            .putBoolean(KEY_SESSION_REVOKED, true)
            .apply()
    }

    /** Logout: forget everything. */
    @Synchronized
    fun clearAll(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun stored(context: Context): StoredEntitlement? {
        val p = prefs(context)
        val token = p.getString(KEY_TOKEN, null) ?: return null
        return StoredEntitlement(
            token = token,
            receivedElapsedMs = p.getLong(KEY_RECEIVED_ELAPSED, Long.MIN_VALUE),
            bootCount = p.getInt(KEY_BOOT_COUNT, Int.MIN_VALUE),
        )
    }

    fun evaluate(context: Context): EntitlementPolicy.Result = EntitlementPolicy.evaluate(
        stored = stored(context),
        currentUid = currentUid(),
        currentSessionId = if (isSessionRevoked(context)) null else sessionId(context),
        nowElapsedMs = SystemClock.elapsedRealtime(),
        currentBootCount = bootCount(context),
        publicKey = publicKey,
    )

    /** Checked immediately before every real acceptance action. */
    fun isValid(context: Context): Boolean = evaluate(context) == EntitlementPolicy.Result.VALID
}
