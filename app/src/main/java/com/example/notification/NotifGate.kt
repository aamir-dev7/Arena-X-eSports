package com.example.notification

import android.content.Context

/**
 * Prevents "announcement replay" on a fresh install.
 *
 * The admin panel keeps every broadcast ever sent in the `notifications`
 * collection, so a brand new player used to receive the whole history at once
 * (one status-bar ping per old announcement). We persist the first time this
 * device opened Arena X and only surface documents dispatched after that.
 */
object NotifGate {

    private const val PREFS = "arena_x_notif_gate"
    private const val KEY_INSTALL_TS = "install_ts"

    /** Timestamp (ms) of the first Arena X launch on this device. */
    @Synchronized
    fun installTs(context: Context?): Long {
        val app = context?.applicationContext ?: return System.currentTimeMillis()
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getLong(KEY_INSTALL_TS, 0L)
        if (stored > 0L) return stored
        val now = System.currentTimeMillis()
        prefs.edit().putLong(KEY_INSTALL_TS, now).apply()
        return now
    }

    /**
     * True only when the announcement was sent after this device installed the app.
     * A small tolerance absorbs clock skew between the phone and the server.
     */
    fun isFresh(context: Context?, dispatchedAt: Long): Boolean {
        if (dispatchedAt <= 0L) return false
        return dispatchedAt >= installTs(context) - CLOCK_SKEW_MS
    }

    private const val CLOCK_SKEW_MS = 5 * 60 * 1000L
}
