package com.example.mobile.data.remote

import android.content.Context
import android.content.SharedPreferences

class ServerConfig private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getBaseUrl(): String {
        val raw = prefs.getString(KEY_BASE_URL, DEFAULT_BASE_URL)?.trim().orEmpty()
        val normalized = normalizeHttpsUrl(raw)
        if (raw.isNotEmpty() && raw != normalized) {
            prefs.edit().putString(KEY_BASE_URL, normalized).apply()
        }
        return normalized
    }

    fun setBaseUrl(url: String) {
        val normalized = normalizeHttpsUrl(url)
        prefs.edit().putString(KEY_BASE_URL, normalized).apply()
    }

    companion object {
        private const val PREF_NAME = "dianny_server_config"
        private const val KEY_BASE_URL = "base_url"
        const val DEFAULT_BASE_URL = "https://192.168.100.70/dianny_api/"
        const val USB_REVERSE_BASE_URL = "https://127.0.0.1:8443/dianny_api/"

        @Volatile
        private var instance: ServerConfig? = null

        fun normalizeHttpsUrl(url: String): String {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return DEFAULT_BASE_URL

            val withHttps = when {
                trimmed.startsWith("https://", ignoreCase = true) ->
                    "https://" + trimmed.substring("https://".length)
                trimmed.startsWith("http://", ignoreCase = true) ->
                    "https://" + trimmed.substring("http://".length)
                else -> "https://$trimmed"
            }

            val migratedUsb = when {
                withHttps.startsWith("https://127.0.0.1:8080/", ignoreCase = true) ->
                    "https://127.0.0.1:8443/" + withHttps.substring("https://127.0.0.1:8080/".length)
                withHttps.equals("https://127.0.0.1:8080", ignoreCase = true) ->
                    USB_REVERSE_BASE_URL
                else -> withHttps
            }

            return if (migratedUsb.endsWith("/")) migratedUsb else "$migratedUsb/"
        }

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
