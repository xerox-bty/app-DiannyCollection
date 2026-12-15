package com.example.mobile.data.remote

import org.json.JSONObject
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object DiannyApiClient {

    private const val TIMEOUT_MS = 6000
    private const val UPLOAD_TIMEOUT_MS = 15000

    fun get(endpoint: String): Result<JSONObject> {
        return request(method = "GET", endpoint = endpoint, body = null)
    }

    fun post(endpoint: String, body: JSONObject): Result<JSONObject> {
        return request(method = "POST", endpoint = endpoint, body = body)
    }

    fun uploadMultipart(
        endpoint: String,
        fieldName: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        extraFields: Map<String, String> = emptyMap()
    ): Result<JSONObject> {
        var conn: HttpURLConnection? = null
        val boundary = "----DiannyBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val lineEnd = "\r\n"
        return try {
            val fullUrl = ServerConfig.getInstance().getBaseUrl() + endpoint.trimStart('/')
            conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = UPLOAD_TIMEOUT_MS
                readTimeout = UPLOAD_TIMEOUT_MS
                doInput = true
                doOutput = true
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }

            DataOutputStream(conn.outputStream).use { out ->
                extraFields.forEach { (key, value) ->
                    out.writeBytes("--$boundary$lineEnd")
                    out.writeBytes("Content-Disposition: form-data; name=\"$key\"$lineEnd$lineEnd")
                    out.write(value.toByteArray(Charsets.UTF_8))
                    out.writeBytes(lineEnd)
                }

                out.writeBytes("--$boundary$lineEnd")
                out.writeBytes(
                    "Content-Disposition: form-data; name=\"$fieldName\"; filename=\"$fileName\"$lineEnd"
                )
                out.writeBytes("Content-Type: $mimeType$lineEnd$lineEnd")
                out.write(bytes)
                out.writeBytes(lineEnd)
                out.writeBytes("--$boundary--$lineEnd")
                out.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { br -> br.readText() }
            }.orEmpty()

            if (raw.isBlank()) {
                return Result.failure(Exception("Server mengembalikan respon kosong saat unggah foto (HTTP $code)."))
            }

            val json = JSONObject(raw)
            if (code in 200..299 && json.optBoolean("success", false)) {
                Result.success(json)
            } else {
                val msg = json.optString("message").ifBlank { "Gagal mengunggah foto (HTTP $code)." }
                Result.failure(Exception(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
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
