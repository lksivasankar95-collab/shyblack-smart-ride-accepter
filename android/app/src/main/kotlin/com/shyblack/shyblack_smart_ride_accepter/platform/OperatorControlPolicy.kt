package com.shyblack.shyblack_smart_ride_accepter.platform

/**
 * Restricts ADB/instrumentation control extras to debuggable builds. The
 * launcher activity is exported, so accepting these extras in release builds
 * would let another installed application start/stop monitoring or alter the
 * isolated test configuration.
 */
object OperatorControlPolicy {
    fun allowsIntentControls(debuggable: Boolean): Boolean = debuggable
}
