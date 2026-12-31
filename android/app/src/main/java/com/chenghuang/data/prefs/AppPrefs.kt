package com.chenghuang.data.prefs

import android.content.Context
import android.content.SharedPreferences

class AppPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("lt_prefs", Context.MODE_PRIVATE)

    var serverUrl: String?
        get() = prefs.getString(KEY_SERVER_URL, null)
        set(value) = prefs.edit().putString(KEY_SERVER_URL, value).apply()

    var username: String?
        get() = prefs.getString(KEY_USERNAME, null)
        set(value) = prefs.edit().putString(KEY_USERNAME, value).apply()

    var cacheSavedAt: Long?
        get() = prefs.getLong(KEY_CACHE_SAVED_AT, 0L).takeIf { it > 0L }
        set(value) = prefs.edit().putLong(KEY_CACHE_SAVED_AT, value ?: 0L).apply()

    var lastSyncAt: Long?
        get() = prefs.getLong(KEY_LAST_SYNC_AT, 0L).takeIf { it > 0L }
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC_AT, value ?: 0L).apply()

    var aiBaseUrl: String?
        get() = prefs.getString(KEY_AI_BASE_URL, null)
        set(value) = prefs.edit().putString(KEY_AI_BASE_URL, value).apply()

    var aiApiKey: String?
        get() = prefs.getString(KEY_AI_API_KEY, null)
        set(value) = prefs.edit().putString(KEY_AI_API_KEY, value).apply()

    var aiModel: String?
        get() = prefs.getString(KEY_AI_MODEL, null)
        set(value) = prefs.edit().putString(KEY_AI_MODEL, value).apply()

    fun clearSession() {
        prefs.edit().remove(KEY_USERNAME).apply()
    }

    private companion object {
        const val KEY_SERVER_URL = "server_url"
        const val KEY_USERNAME = "username"
        const val KEY_CACHE_SAVED_AT = "cache_saved_at"
        const val KEY_LAST_SYNC_AT = "last_sync_at"
        const val KEY_AI_BASE_URL = "ai_base_url"
        const val KEY_AI_API_KEY = "ai_api_key"
        const val KEY_AI_MODEL = "ai_model"
    }
}
