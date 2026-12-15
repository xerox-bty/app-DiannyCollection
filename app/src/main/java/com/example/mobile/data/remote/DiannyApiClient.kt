package com.example.mobile.data.remote

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit

object DiannyApiClient {

    private const val TIMEOUT_MS = 6000
    private const val UPLOAD_TIMEOUT_MS = 15000
    private const val TOKEN_TIMEOUT_MS = 5000L

    fun get(endpoint: String): Result<JSONObject> {
        return request(method = "GET", endpoint = endpoint, body = null)
    }

    fun post(endpoint: String, body: JSONObject): Result<JSONObject> {
        return request(method = "POST", endpoint = endpoint, body = body)
    }

    private fun fetchFirebaseIdToken(forceRefresh: Boolean = false): String? {
        return try {
            val user = FirebaseAuth.getInstance().currentUser ?: return null
            Tasks.await(user.getIdToken(forceRefresh), TOKEN_TIMEOUT_MS, TimeUnit.MILLISECONDS)?.token
        } catch (_: Exception) {
            null
        }
    }

    fun uploadMultipart(
        endpoint: String,
        fieldName: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        extraFields: Map<String, String> = emptyMap()
    ): Result<JSONObject> {
        return uploadMultipartInternal(
            endpoint = endpoint,
            fieldName = fieldName,
            fileName = fileName,
            mimeType = mimeType,
            bytes = bytes,
            extraFields = extraFields,
            forceRefreshToken = false,
            allowRetryOn401 = true
        )
    }

    private fun uploadMultipartInternal(
        endpoint: String,
        fieldName: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        extraFields: Map<String, String>,
        forceRefreshToken: Boolean,
        allowRetryOn401: Boolean
    ): Result<JSONObject> {
        var conn: HttpURLConnection? = null
        val boundary = "----DiannyBoundary${UUID.randomUUID().toString().replace("-", "")}"
        val lineEnd = "\r\n"
        return try {
            val fullUrl = ServerConfig.getInstance().getBaseUrl() + endpoint.trimStart('/')
            val idToken = fetchFirebaseIdToken(forceRefreshToken)
            conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = UPLOAD_TIMEOUT_MS
                readTimeout = UPLOAD_TIMEOUT_MS
                doInput = true
                doOutput = true
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                if (!idToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $idToken")
                }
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
            if (code == 401 && allowRetryOn401 && FirebaseAuth.getInstance().currentUser != null) {
                conn.disconnect()
                return uploadMultipartInternal(
                    endpoint = endpoint,
                    fieldName = fieldName,
                    fileName = fileName,
                    mimeType = mimeType,
                    bytes = bytes,
                    extraFields = extraFields,
                    forceRefreshToken = true,
                    allowRetryOn401 = false
                )
            }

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

    private fun request(
        method: String,
        endpoint: String,
        body: JSONObject?,
        forceRefreshToken: Boolean = false,
        allowRetryOn401: Boolean = true
    ): Result<JSONObject> {
        var conn: HttpURLConnection? = null
        return try {
            val fullUrl = ServerConfig.getInstance().getBaseUrl() + endpoint.trimStart('/')
            val idToken = fetchFirebaseIdToken(forceRefreshToken)
            conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                if (!idToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $idToken")
                }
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
            if (code == 401 && allowRetryOn401 && FirebaseAuth.getInstance().currentUser != null) {
                conn.disconnect()
                return request(
                    method = method,
                    endpoint = endpoint,
                    body = body,
                    forceRefreshToken = true,
                    allowRetryOn401 = false
                )
            }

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
