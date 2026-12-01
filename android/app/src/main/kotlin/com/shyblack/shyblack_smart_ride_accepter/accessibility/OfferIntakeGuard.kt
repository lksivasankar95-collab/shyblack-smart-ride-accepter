package com.shyblack.shyblack_smart_ride_accepter.accessibility

import java.util.concurrent.ConcurrentHashMap

class OfferIntakeGuard(
    private val offerTtlMs: Long = 2_500L,
) {
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    fun canProcess(
        monitoringActive: Boolean,
        platformEnabled: Boolean,
        packageMatches: Boolean,
    ): Boolean = monitoringActive && platformEnabled && packageMatches

    fun isExpired(eventAt: Long, now: Long): Boolean {
        if (eventAt <= 0L) return true
        val age = now - eventAt
        return age < 0L || age > offerTtlMs
    }

    fun tryBegin(fingerprint: String): Boolean {
        if (fingerprint.isBlank()) return false
        return inFlight.add(fingerprint)
    }

    fun finish(fingerprint: String) {
        if (fingerprint.isNotBlank()) {
            inFlight.remove(fingerprint)
        }
    }

    fun cancelAll() {
        inFlight.clear()
    }
}
