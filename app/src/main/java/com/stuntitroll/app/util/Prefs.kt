package com.stuntitroll.app.util

import android.content.Context
import android.content.SharedPreferences

/**
 * Tiny SharedPreferences wrapper for the handful of settings the app needs.
 * Nothing here is sensitive, so plain prefs are enough - no need for
 * encrypted storage or DataStore.
 */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("stuntitroll_prefs", Context.MODE_PRIVATE)

    var consentAccepted: Boolean
        get() = sp.getBoolean(KEY_CONSENT, false)
        set(value) = sp.edit().putBoolean(KEY_CONSENT, value).apply()

    /** Seconds of rolling "what you hear" buffer kept, 2..30 like the original. */
    var bufferSeconds: Int
        get() = sp.getInt(KEY_BUFFER_SECONDS, 30).coerceIn(2, 30)
        set(value) = sp.edit().putInt(KEY_BUFFER_SECONDS, value.coerceIn(2, 30)).apply()

    var overlayEnabled: Boolean
        get() = sp.getBoolean(KEY_OVERLAY_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_OVERLAY_ENABLED, value).apply()

    var varyEnabled: Boolean
        get() = sp.getBoolean(KEY_VARY_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_VARY_ENABLED, value).apply()

    /** Comma-joined clip file names, in the order the user arranged them. */
    var clipOrderCsv: String
        get() = sp.getString(KEY_CLIP_ORDER, "") ?: ""
        set(value) = sp.edit().putString(KEY_CLIP_ORDER, value).apply()

    companion object {
        private const val KEY_CONSENT = "consent_accepted"
        private const val KEY_BUFFER_SECONDS = "buffer_seconds"
        private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
        private const val KEY_VARY_ENABLED = "vary_enabled"
        private const val KEY_CLIP_ORDER = "clip_order"
    }
}
