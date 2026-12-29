package com.example.core

import android.content.Context

/**
 * Single configuration point for the Terrave `/api/app` backend.
 * Default points to the Android emulator host loopback (10.0.2.2:8000).
 * Users can override the server origin at runtime from the Login screen
 * (e.g., http://127.0.0.1:8000 with `adb reverse`, or a LAN IP on a real phone).
 */
object AppConfig {
    const val DEFAULT_SERVER_ORIGIN = "http://10.0.2.2:8000"
    const val SERVER_ORIGIN = DEFAULT_SERVER_ORIGIN
    const val BASE_URL = "$DEFAULT_SERVER_ORIGIN/api/app/"
    const val USE_MOCK_API = false
    const val DEFAULT_PER_PAGE = 20

    private const val PREFS_NAME = "terrave_server_config"
    private const val KEY_ORIGIN = "server_origin"

    fun normalizeOrigin(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
            .removeSuffix("/api/app")
            .trimEnd('/')
        if (trimmed.isBlank()) return DEFAULT_SERVER_ORIGIN
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    fun getServerOrigin(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_ORIGIN, null)
        return if (saved.isNullOrBlank()) DEFAULT_SERVER_ORIGIN else normalizeOrigin(saved)
    }

    fun setServerOrigin(context: Context, rawOrigin: String): String {
        val normalized = normalizeOrigin(rawOrigin)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ORIGIN, normalized)
            .apply()
        return normalized
    }

    fun getBaseUrl(context: Context): String = "${getServerOrigin(context)}/api/app/"
}
