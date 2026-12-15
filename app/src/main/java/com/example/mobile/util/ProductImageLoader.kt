package com.example.mobile.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.View
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.example.mobile.data.remote.ServerConfig

object ProductImageLoader {

    /**
     * Resolves `path_foto` from MySQL/SQLite into a Glide-compatible model:
     * 1. Full URL (`http://` or `https://`) -> URL string
     * 2. Local URI (`content://` or `file://`) -> Uri
     * 3. Drawable resource (`drawable:<name>` or bare resource name in `drawable-nodpi`) -> ResId Int
     * 4. Relative server path (e.g. `uploads/kebaya_brokat_hitam_payet.jpg`) -> `BASE_URL + path`
     */
    fun resolveModel(context: Context, rawPath: String?): Any? {
        val cleaned = rawPath?.trim().orEmpty()
        if (cleaned.isEmpty() || cleaned.equals("null", ignoreCase = true)) return null

        val lower = cleaned.lowercase()
        if (lower.startsWith("https://")) {
            return cleaned
        }
        if (lower.startsWith("http://")) {
            return "https://" + cleaned.substring("http://".length)
        }

        if (lower.startsWith("content://") || lower.startsWith("file://")) {
            return Uri.parse(cleaned)
        }

        if (lower.startsWith("drawable:")) {
            val resName = cleaned.substringAfter(":").trim().substringBeforeLast(".")
            val resId = resolveDrawableId(context, resName)
            return if (resId != 0) resId else null
        }

        // Bare drawable resource name without slash or file extension (e.g., "produk_kebaya_marun")
        if (!cleaned.contains("/") && !cleaned.contains("\\") && !cleaned.contains(".")) {
            val resId = resolveDrawableId(context, cleaned)
            if (resId != 0) return resId
        }

        val normalizedRelative = cleaned.replace("\\", "/").trimStart('/')
        val encodedRelative = normalizedRelative
            .split("/")
            .joinToString("/") { segment -> Uri.encode(segment) }

        val baseUrl = try {
            ServerConfig.getInstance().getBaseUrl()
        } catch (_: Exception) {
            ServerConfig.DEFAULT_BASE_URL
        }
        return baseUrl + encodedRelative
    }

    private fun resolveDrawableId(context: Context, resName: String): Int {
        if (resName.isBlank()) return 0
        return context.resources.getIdentifier(resName, "drawable", context.packageName)
    }

    /**
     * Loads a product photo into [imageView] using Glide and toggles [placeholderView]
     * automatically based on whether a valid photo actually loads.
     */
    fun loadInto(
        imageView: ImageView,
        rawPath: String?,
        placeholderView: View? = null,
        centerCrop: Boolean = true,
        onResult: ((loaded: Boolean) -> Unit)? = null
    ) {
        val ctx = imageView.context
        if (!isContextUsableForGlide(ctx)) return

        val model = resolveModel(ctx, rawPath)
        if (model == null) {
            try {
                Glide.with(imageView).clear(imageView)
            } catch (_: Exception) {
            }
            imageView.setImageDrawable(null)
            imageView.visibility = View.GONE
            placeholderView?.visibility = View.VISIBLE
            onResult?.invoke(false)
            return
        }

        // Keep placeholder visible until image finishes loading to avoid blank flicker
        imageView.visibility = View.VISIBLE
        placeholderView?.visibility = View.VISIBLE

        try {
            var request = Glide.with(imageView)
                .load(model)
                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                .listener(object : RequestListener<Drawable> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        model: Any?,
                        target: Target<Drawable>,
                        isFirstResource: Boolean
                    ): Boolean {
                        imageView.visibility = View.GONE
                        placeholderView?.visibility = View.VISIBLE
                        onResult?.invoke(false)
                        return false
                    }

                    override fun onResourceReady(
                        resource: Drawable,
                        model: Any,
                        target: Target<Drawable>?,
                        dataSource: DataSource,
                        isFirstResource: Boolean
                    ): Boolean {
                        imageView.visibility = View.VISIBLE
                        placeholderView?.visibility = View.GONE
                        onResult?.invoke(true)
                        return false
                    }
                })

            request = if (centerCrop) request.centerCrop() else request.fitCenter()
            request.into(imageView)
        } catch (_: IllegalArgumentException) {
            imageView.visibility = View.GONE
            placeholderView?.visibility = View.VISIBLE
            onResult?.invoke(false)
        }
    }

    private fun isContextUsableForGlide(context: Context?): Boolean {
        if (context == null) return false
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) {
                return !current.isFinishing && !current.isDestroyed
            }
            current = current.baseContext
        }
        return true
    }
}
