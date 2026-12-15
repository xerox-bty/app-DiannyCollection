package com.example.mobile.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.widget.ImageView
import androidx.annotation.DrawableRes
import kotlin.math.max
import kotlin.math.min

object BlurBitmapHelper {

    fun applyBlurredBackground(
        imageView: ImageView,
        @DrawableRes drawableRes: Int,
        blurRadiusPx: Float = 24f,
        softwareScaleFactor: Float = 0.16f,
        softwareBlurRadius: Int = 8
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            imageView.setImageResource(drawableRes)
            imageView.setRenderEffect(
                RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
            )
            return
        }

        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        val decoded = BitmapFactory.decodeResource(imageView.resources, drawableRes, opts)
        if (decoded == null) {
            imageView.setImageResource(drawableRes)
            return
        }
        val scaledW = max(16, (decoded.width * softwareScaleFactor).toInt())
        val scaledH = max(16, (decoded.height * softwareScaleFactor).toInt())
        val small = Bitmap.createScaledBitmap(decoded, scaledW, scaledH, true)
        if (small != decoded) decoded.recycle()
        val blurred = fastBoxBlur(small, softwareBlurRadius)
        if (blurred != small) small.recycle()
        imageView.setImageBitmap(blurred)
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val r = radius.coerceIn(1, 20)
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val temp = IntArray(w * h)

        repeat(2) {
            for (y in 0 until h) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                var count = 0
                val rowOffset = y * w
                for (kx in -r..r) {
                    val x = kx.coerceIn(0, w - 1)
                    val c = pixels[rowOffset + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                    count++
                }
                for (x in 0 until w) {
                    temp[rowOffset + x] =
                        (0xFF shl 24) or ((rSum / count) shl 16) or ((gSum / count) shl 8) or (bSum / count)
                    val outIdx = max(0, x - r)
                    val inIdx = min(w - 1, x + r + 1)
                    val cOut = pixels[rowOffset + outIdx]
                    val cIn = pixels[rowOffset + inIdx]
                    rSum += ((cIn shr 16) and 0xFF) - ((cOut shr 16) and 0xFF)
                    gSum += ((cIn shr 8) and 0xFF) - ((cOut shr 8) and 0xFF)
                    bSum += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }

            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                var count = 0
                for (ky in -r..r) {
                    val y = ky.coerceIn(0, h - 1)
                    val c = temp[y * w + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                    count++
                }
                for (y in 0 until h) {
                    pixels[y * w + x] =
                        (0xFF shl 24) or ((rSum / count) shl 16) or ((gSum / count) shl 8) or (bSum / count)
                    val outIdx = max(0, y - r)
                    val inIdx = min(h - 1, y + r + 1)
                    val cOut = temp[outIdx * w + x]
                    val cIn = temp[inIdx * w + x]
                    rSum += ((cIn shr 16) and 0xFF) - ((cOut shr 16) and 0xFF)
                    gSum += ((cIn shr 8) and 0xFF) - ((cOut shr 8) and 0xFF)
                    bSum += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }
        }

        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }
}
