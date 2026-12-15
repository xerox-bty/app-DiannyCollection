package com.example.mobile.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.mobile.data.remote.DiannyApiClient
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

data class PhotoUploadOutcome(
    val finalPath: String,
    val uploadedToServer: Boolean,
    val warningMessage: String? = null
)

object ProductPhotoUploader {

    private const val TAG = "ProductPhotoUploader"
    private const val MAX_DIMENSION = 1280
    private const val JPEG_QUALITY = 85

    /**
     * Prepares and uploads a gallery photo (`content://`) to `upload_photo.php` on the XAMPP server.
     * - Returns `"uploads/<filename>.jpg"` on success.
     * - Always keeps a persistent local file fallback (`file://...`) if the server is offline,
     *   so the image remains visible even after restarting the app.
     */
    fun uploadGalleryPhoto(context: Context, uriString: String, skuHint: String): PhotoUploadOutcome {
        val uri = Uri.parse(uriString)
        val jpegBytes = decodeAndCompressToJpeg(context, uri)
            ?: return PhotoUploadOutcome(
                finalPath = uriString,
                uploadedToServer = false,
                warningMessage = "Gagal membaca file foto dari galeri."
            )

        val safeSlug = sanitizeSlug(skuHint).ifEmpty { "produk" }
        val fileName = "${safeSlug}_${System.currentTimeMillis()}.jpg"

        // Save persistent local fallback copy in internal filesDir
        val localFallbackUri = saveLocalFallback(context, fileName, jpegBytes)

        // Upload multipart to XAMPP upload_photo.php
        val uploadResult = DiannyApiClient.uploadMultipart(
            endpoint = "upload_photo.php",
            fieldName = "photo",
            fileName = fileName,
            mimeType = "image/jpeg",
            bytes = jpegBytes,
            extraFields = mapOf("sku" to safeSlug)
        )

        return uploadResult.fold(
            onSuccess = { json ->
                val serverPath = json.optString("path_foto").trim()
                if (serverPath.isNotEmpty()) {
                    PhotoUploadOutcome(
                        finalPath = serverPath,
                        uploadedToServer = true
                    )
                } else {
                    PhotoUploadOutcome(
                        finalPath = localFallbackUri ?: uriString,
                        uploadedToServer = false,
                        warningMessage = "Respon server tidak menyertakan path foto."
                    )
                }
            },
            onFailure = { err ->
                Log.w(TAG, "Unggah foto ke server gagal: ${err.message}")
                PhotoUploadOutcome(
                    finalPath = localFallbackUri ?: uriString,
                    uploadedToServer = false,
                    warningMessage = err.message ?: "Server tidak terjangkau."
                )
            }
        )
    }

    private fun decodeAndCompressToJpeg(context: Context, uri: Uri): ByteArray? {
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var inSampleSize = 1
            while (bounds.outWidth / inSampleSize > MAX_DIMENSION * 2 ||
                bounds.outHeight / inSampleSize > MAX_DIMENSION * 2
            ) {
                inSampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val scaled = scaleDownIfNeeded(decoded)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            baos.toByteArray()
        } catch (e: Exception) {
            Log.e(TAG, "Gagal memproses bitmap: ${e.message}", e)
            null
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val maxSide = maxOf(width, height)
        if (maxSide <= MAX_DIMENSION) return bitmap
        val ratio = MAX_DIMENSION.toFloat() / maxSide.toFloat()
        val targetW = (width * ratio).toInt().coerceAtLeast(1)
        val targetH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun saveLocalFallback(context: Context, fileName: String, bytes: ByteArray): String? {
        return try {
            val dir = File(context.filesDir, "product_photos")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, fileName)
            FileOutputStream(file).use { it.write(bytes) }
            Uri.fromFile(file).toString()
        } catch (e: Exception) {
            Log.w(TAG, "Gagal menyimpan salinan lokal foto: ${e.message}")
            null
        }
    }

    private fun sanitizeSlug(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(32)
    }
}
