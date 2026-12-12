package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Screen-off / lock instrumentation (all-app/background project). Answers,
 * with on-device counts instead of assumptions: do ride-app accessibility
 * events keep arriving while the screen is off or locked, and does detection
 * (node text or OCR) actually produce offers then?
 *
 * Holds no screen text and no package names: only the screen state, the
 * kind of signal and a count. Thread-safe; persisted by the caller.
 */
class ScreenContextTracker(private val maxTransitions: Int = 20) {
    enum class Screen(val wire: String) { ON("on"), LOCKED("locked"), OFF("off") }

    enum class Signal(val wire: String) {
        RIDE_EVENT("ride_event"),
        DETECTION_NODE("detection_node"),
        DETECTION_OCR("detection_ocr"),
        OCR_CAPTURE_FAILED("ocr_capture_failed"),
    }

    data class Transition(val at: Long, val screen: Screen)

    private val lock = Any()
    private var current: Screen = Screen.ON
    private val transitions = ArrayDeque<Transition>()
    private val counts = HashMap<String, Long>()

    fun screen(): Screen = synchronized(lock) { current }

    /** Records a transition; returns true when the state actually changed. */
    fun onScreen(interactive: Boolean, locked: Boolean, at: Long): Boolean = synchronized(lock) {
        val next = classify(interactive, locked)
        if (next == current && transitions.isNotEmpty()) return false
        current = next
        transitions.addLast(Transition(at, next))
        while (transitions.size > maxTransitions) transitions.removeFirst()
        true
    }

    fun count(signal: Signal) = synchronized(lock) {
        val key = key(current, signal)
        counts[key] = (counts[key] ?: 0L) + 1L
    }

    fun countOf(screen: Screen, signal: Signal): Long =
        synchronized(lock) { counts[key(screen, signal)] ?: 0L }

    data class Snapshot(
        val screen: Screen,
        val counts: Map<String, Long>,
        val transitions: List<Transition>,
    )

    fun snapshot(): Snapshot = synchronized(lock) {
        Snapshot(current, counts.toMap(), transitions.toList())
    }

    /** Restores counts and transitions persisted by an earlier process. */
    fun restore(saved: Snapshot) = synchronized(lock) {
        saved.counts.forEach { (key, value) -> counts[key] = (counts[key] ?: 0L) + value }
        if (transitions.isEmpty()) current = saved.screen
        val merged = saved.transitions + transitions
        transitions.clear()
        merged.takeLast(maxTransitions).forEach { transitions.addLast(it) }
    }

    companion object {
        fun classify(interactive: Boolean, locked: Boolean): Screen = when {
            !interactive -> Screen.OFF
            locked -> Screen.LOCKED
            else -> Screen.ON
        }

        fun key(screen: Screen, signal: Signal) = "${screen.wire}.${signal.wire}"
    }
}
