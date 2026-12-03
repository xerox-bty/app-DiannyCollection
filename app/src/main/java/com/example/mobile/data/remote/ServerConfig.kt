package com.example.mobile.data.remote

import android.content.Context
import android.content.SharedPreferences

class ServerConfig private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getBaseUrl(): String {
        val raw = prefs.getString(KEY_BASE_URL, DEFAULT_BASE_URL)?.trim().orEmpty()
        val normalized = if (raw.isEmpty()) DEFAULT_BASE_URL else raw
        return if (normalized.endsWith("/")) normalized else "$normalized/"
    }

    fun setBaseUrl(url: String) {
        val cleaned = url.trim().let {
            when {
                it.isEmpty() -> DEFAULT_BASE_URL
                !it.startsWith("http://") && !it.startsWith("https://") -> "http://$it"
                else -> it
            }
        }
        val withSlash = if (cleaned.endsWith("/")) cleaned else "$cleaned/"
        prefs.edit().putString(KEY_BASE_URL, withSlash).apply()
    }

    companion object {
        private const val PREF_NAME = "dianny_server_config"
        private const val KEY_BASE_URL = "base_url"
        const val DEFAULT_BASE_URL = "http://192.168.100.70/dianny_api/"
        const val USB_REVERSE_BASE_URL = "http://127.0.0.1:8080/dianny_api/"

        @Volatile
        private var instance: ServerConfig? = null

        fun init(context: Context): ServerConfig {
            return instance ?: synchronized(this) {
                instance ?: ServerConfig(context.applicationContext).also { instance = it }
            }
        }

        fun getInstance(): ServerConfig {
            return checkNotNull(instance) { "ServerConfig belum diinisialisasi." }
        }
    }
}
