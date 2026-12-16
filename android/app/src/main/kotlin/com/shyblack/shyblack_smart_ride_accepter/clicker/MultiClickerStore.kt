package com.shyblack.shyblack_smart_ride_accepter.clicker

import android.content.Context
import com.shyblack.shyblack_smart_ride_accepter.clicker.MultiClickerPolicy.TapPoint

/**
 * Multi-clicker settings in their own SharedPreferences file
 * ("shyblack_multiclicker"), so DetectionStore and the SQLite database are
 * untouched. Points are stored as "x,y,w,h;x,y,w,h". The 1.0.25 single
 * position (keys x/y/saved_width/saved_height) is read as point 1.
 */
class MultiClickerStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): MultiClickerPolicy.Config = MultiClickerPolicy.Config(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        points = points(),
        intervalMs = MultiClickerPolicy.clampInterval(
            prefs.getLong(KEY_INTERVAL, MultiClickerPolicy.DEFAULT_INTERVAL_MS),
        ),
    )

    fun points(): List<TapPoint> {
        if (prefs.contains(KEY_POINTS)) return decode(prefs.getString(KEY_POINTS, null))
        val legacy = TapPoint(
            prefs.getInt(KEY_X, -1),
            prefs.getInt(KEY_Y, -1),
            prefs.getInt(KEY_WIDTH, 0),
            prefs.getInt(KEY_HEIGHT, 0),
        )
        return if (legacy.valid) listOf(legacy) else emptyList()
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setInterval(ms: Long) {
        prefs.edit().putLong(KEY_INTERVAL, MultiClickerPolicy.clampInterval(ms)).apply()
    }

    /** Adds a point; false when the list is full or the point is off screen. */
    fun addPoint(point: TapPoint): Boolean = synchronized(lock) {
        val current = points()
        if (current.size >= MultiClickerPolicy.MAX_POINTS || !point.valid) return false
        save(current + point)
        true
    }

    /** Replaces point [index]; false when the index does not exist or the point is off screen. */
    fun updatePoint(index: Int, point: TapPoint): Boolean = synchronized(lock) {
        val current = points()
        if (index !in current.indices || !point.valid) return false
        save(current.toMutableList().also { it[index] = point })
        true
    }

    fun removePoint(index: Int): Boolean = synchronized(lock) {
        val current = points()
        if (index !in current.indices) return false
        save(current.toMutableList().also { it.removeAt(index) })
        true
    }

    fun clearPoints() = synchronized(lock) { save(emptyList()) }

    /** Reboot / update: never resume blind tapping on its own (M6 rule). Returns the previous value. */
    fun forceOff(): Boolean {
        val wasOn = prefs.getBoolean(KEY_ENABLED, false)
        prefs.edit().putBoolean(KEY_ENABLED, false).commit()
        return wasOn
    }

    private fun save(points: List<TapPoint>) {
        prefs.edit().putString(KEY_POINTS, encode(points)).commit()
    }

    companion object {
        private val lock = Any()
        private const val PREFS_NAME = "shyblack_multiclicker"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_POINTS = "points"
        private const val KEY_X = "x"
        private const val KEY_Y = "y"
        private const val KEY_WIDTH = "saved_width"
        private const val KEY_HEIGHT = "saved_height"
        private const val KEY_INTERVAL = "interval_ms"

        fun encode(points: List<TapPoint>): String =
            points.joinToString(";") { "${it.x},${it.y},${it.savedWidth},${it.savedHeight}" }

        /** Malformed or off-screen entries are dropped (fail closed). */
        fun decode(raw: String?): List<TapPoint> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(';').mapNotNull { entry ->
                val parts = entry.split(',').map { it.trim().toIntOrNull() }
                if (parts.size != 4 || parts.any { it == null }) return@mapNotNull null
                TapPoint(parts[0]!!, parts[1]!!, parts[2]!!, parts[3]!!).takeIf { it.valid }
            }.take(MultiClickerPolicy.MAX_POINTS)
        }
    }
}
