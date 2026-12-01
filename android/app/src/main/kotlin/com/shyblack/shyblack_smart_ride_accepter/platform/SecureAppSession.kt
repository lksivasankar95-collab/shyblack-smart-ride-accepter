package com.shyblack.shyblack_smart_ride_accepter.platform

import java.util.concurrent.CopyOnWriteArraySet

object SecureAppSession {
    interface Listener {
        fun onSecureAppChanged(packageName: String?)
    }

    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    var packageName: String? = null
        private set

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun update(packageName: String?) {
        val normalized = SecureAppPolicy.normalize(packageName)
        if (this.packageName == normalized) return
        this.packageName = normalized
        listeners.forEach { listener ->
            listener.onSecureAppChanged(normalized)
        }
    }
}
