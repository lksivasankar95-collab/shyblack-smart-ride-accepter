package com.shyblack.shyblack_smart_ride_accepter.clicker

import android.content.Context

/**
 * Multi-clicker settings in their own SharedPreferences file
 * ("shyblack_multiclicker"), so DetectionStore and the SQLite database are
 * untouched. Excluded from backup by data_extraction_rules.xml (sharedpref).
 */
class MultiClickerStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): MultiClickerPolicy.Config = MultiClickerPolicy.Config(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        x = prefs.getInt(KEY_X, MultiClickerPolicy.NO_POSITION),
        y = prefs.getInt(KEY_Y, MultiClickerPolicy.NO_POSITION),
        savedWidth = prefs.getInt(KEY_WIDTH, 0),
        savedHeight = prefs.getInt(KEY_HEIGHT, 0),
        intervalMs = MultiClickerPolicy.clampInterval(
            prefs.getLong(KEY_INTERVAL, MultiClickerPolicy.DEFAULT_INTERVAL_MS),
        ),
    )

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setInterval(ms: Long) {
        prefs.edit().putLong(KEY_INTERVAL, MultiClickerPolicy.clampInterval(ms)).apply()
    }

    fun setPosition(x: Int, y: Int, displayWidth: Int, displayHeight: Int) {
        prefs.edit()
            .putInt(KEY_X, x)
            .putInt(KEY_Y, y)
            .putInt(KEY_WIDTH, displayWidth)
            .putInt(KEY_HEIGHT, displayHeight)
            .apply()
    }

    /** Reboot / update: never resume blind tapping on its own (M6 rule). Returns the previous value. */
    fun forceOff(): Boolean {
        val wasOn = prefs.getBoolean(KEY_ENABLED, false)
        prefs.edit().putBoolean(KEY_ENABLED, false).commit()
        return wasOn
    }

    companion object {
        private const val PREFS_NAME = "shyblack_multiclicker"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_X = "x"
        private const val KEY_Y = "y"
        private const val KEY_WIDTH = "saved_width"
        private const val KEY_HEIGHT = "saved_height"
        private const val KEY_INTERVAL = "interval_ms"
    }
}
