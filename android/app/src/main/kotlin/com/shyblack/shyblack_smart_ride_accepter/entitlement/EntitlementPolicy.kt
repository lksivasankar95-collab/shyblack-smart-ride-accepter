package com.shyblack.shyblack_smart_ride_accepter.entitlement

import org.json.JSONObject
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Claims of a server-signed entitlement token (see functions/src/core/token.ts). */
data class EntitlementClaims(
    val uid: String,
    val sessionId: String,
    val issuedAtMs: Long,
    val expiresAtMs: Long,
    val subscriptionExpiresAtMs: Long,
) {
    /** Server-defined lifetime; the phone measures it on its monotonic clock. */
    val lifetimeMs: Long get() = expiresAtMs - issuedAtMs
}

/** What the phone stored when it accepted a token. */
data class StoredEntitlement(
    val token: String,
    val receivedElapsedMs: Long,
    val bootCount: Int,
)

/**
 * Offline verification of the entitlement token. The token is ECDSA P-256 /
 * SHA-256 signed by the backend; the matching public key is compiled into the
 * app (BuildConfig.ENTITLEMENT_PUBLIC_KEY). A blank key means no token can
 * ever verify, so auto-accept stays off (fail closed).
 */
object EntitlementTokenVerifier {
    fun parsePublicKey(spkiBase64: String): PublicKey? = try {
        if (spkiBase64.isBlank()) {
            null
        } else {
            KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(spkiBase64.trim())))
        }
    } catch (_: Exception) {
        null
    }

    fun verify(token: String, publicKey: PublicKey?): EntitlementClaims? {
        if (publicKey == null) return null
        return try {
            val parts = token.split('.')
            if (parts.size != 2 || parts[0].isEmpty() || parts[1].isEmpty()) return null
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(publicKey)
            verifier.update(parts[0].toByteArray(Charsets.US_ASCII))
            if (!verifier.verify(Base64.getUrlDecoder().decode(parts[1]))) return null
            val json = JSONObject(String(Base64.getUrlDecoder().decode(parts[0]), Charsets.UTF_8))
            if (json.optInt("v", 0) != 1) return null
            val claims = EntitlementClaims(
                uid = json.getString("uid"),
                sessionId = json.getString("sid"),
                issuedAtMs = json.getLong("iat"),
                expiresAtMs = json.getLong("exp"),
                subscriptionExpiresAtMs = json.getLong("subExp"),
            )
            if (claims.uid.isEmpty() || claims.sessionId.isEmpty()) return null
            if (claims.lifetimeMs <= 0L || claims.expiresAtMs > claims.subscriptionExpiresAtMs) {
                return null
            }
            claims
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * The phone-side half of
 * AUTO_ACCEPT = authenticated && validDeviceSession && paymentVerified &&
 *               subscriptionActive && serverTimeBeforeExpiry && platformAuthorized.
 *
 * The backend decides the first five and proves it with a signed token that
 * lives at most [TOKEN_TTL] (1 minute). This policy re-checks the proof before
 * every acceptance tap. Time is measured with the monotonic elapsed-realtime
 * clock from the moment the token was received, so changing the phone's
 * wall clock cannot extend it, and a reboot invalidates it.
 */
object EntitlementPolicy {
    enum class Result {
        VALID,
        NO_TOKEN,
        NOT_SIGNED_IN,
        NO_SESSION,
        BAD_SIGNATURE,
        WRONG_USER,
        WRONG_SESSION,
        REBOOTED,
        EXPIRED,
    }

    fun evaluate(
        stored: StoredEntitlement?,
        currentUid: String?,
        currentSessionId: String?,
        nowElapsedMs: Long,
        currentBootCount: Int,
        publicKey: PublicKey?,
    ): Result {
        if (stored == null) return Result.NO_TOKEN
        if (currentUid.isNullOrEmpty()) return Result.NOT_SIGNED_IN
        if (currentSessionId.isNullOrEmpty()) return Result.NO_SESSION
        val claims = EntitlementTokenVerifier.verify(stored.token, publicKey)
            ?: return Result.BAD_SIGNATURE
        if (claims.uid != currentUid) return Result.WRONG_USER
        if (claims.sessionId != currentSessionId) return Result.WRONG_SESSION
        if (stored.bootCount != currentBootCount) return Result.REBOOTED
        val age = nowElapsedMs - stored.receivedElapsedMs
        // Strictly inside the server-defined lifetime; a clock that went
        // backwards (age < 0) is treated as invalid.
        if (age < 0L || age >= claims.lifetimeMs) return Result.EXPIRED
        return Result.VALID
    }

    fun isValid(
        stored: StoredEntitlement?,
        currentUid: String?,
        currentSessionId: String?,
        nowElapsedMs: Long,
        currentBootCount: Int,
        publicKey: PublicKey?,
    ): Boolean = evaluate(
        stored,
        currentUid,
        currentSessionId,
        nowElapsedMs,
        currentBootCount,
        publicKey,
    ) == Result.VALID
}
