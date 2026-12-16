package com.shyblack.shyblack_smart_ride_accepter.reject

import android.content.Context

/**
 * Auto-reject switch and counters in their own SharedPreferences file
 * ("shyblack_autoreject"), so DetectionStore and the SQLite database are
 * untouched. Off by default.
 */
class AutoRejectStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).commit()
    }

    /** Reboot / update / subscription lost: never resumes on its own. Returns the previous value. */
    fun forceOff(): Boolean {
        val wasOn = isEnabled()
        if (wasOn) prefs.edit().putBoolean(KEY_ENABLED, false).commit()
        return wasOn
    }

    fun rejects(): Long = prefs.getLong(KEY_COUNT, 0L)

    fun lastAt(): Long = prefs.getLong(KEY_LAST_AT, 0L)

    fun lastResult(): String? = prefs.getString(KEY_LAST_RESULT, null)

    /** [result] is a wire code (numbers/enums only, never screen text). */
    fun recordAttempt(result: String, tapped: Boolean, at: Long) {
        val edit = prefs.edit().putString(KEY_LAST_RESULT, result).putLong(KEY_LAST_AT, at)
        if (tapped) edit.putLong(KEY_COUNT, rejects() + 1)
        edit.apply()
    }

    companion object {
        private const val PREFS_NAME = "shyblack_autoreject"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_COUNT = "rejects"
        private const val KEY_LAST_AT = "last_at"
        private const val KEY_LAST_RESULT = "last_result"
    }
}
