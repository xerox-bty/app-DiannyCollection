package com.example.mobile.data.remote

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object DiannyApiClient {

    private const val TIMEOUT_MS = 6000

    fun get(endpoint: String): Result<JSONObject> {
        return request(method = "GET", endpoint = endpoint, body = null)
    }

    fun post(endpoint: String, body: JSONObject): Result<JSONObject> {
        return request(method = "POST", endpoint = endpoint, body = body)
    }

    private fun request(method: String, endpoint: String, body: JSONObject?): Result<JSONObject> {
        var conn: HttpURLConnection? = null
        return try {
            val fullUrl = ServerConfig.getInstance().getBaseUrl() + endpoint.trimStart('/')
            conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }

            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body.toString())
                    writer.flush()
                }
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { br -> br.readText() }
            }.orEmpty()

            if (raw.isBlank()) {
                return Result.failure(Exception("Server mengembalikan respon kosong (HTTP $code)."))
            }

            val json = JSONObject(raw)
            if (code in 200..299 && json.optBoolean("success", false)) {
                Result.success(json)
            } else {
                val msg = json.optString("message").ifBlank { "Permintaan gagal (HTTP $code)." }
                Result.failure(Exception(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}
