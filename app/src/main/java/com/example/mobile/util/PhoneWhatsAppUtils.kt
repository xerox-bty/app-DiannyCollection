package com.example.mobile.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.mobile.data.model.ItemPesananModel

object PhoneWhatsAppUtils {

    fun normalizeToWaNumber(raw: String): String {
        val digits = raw.replace(Regex("[^0-9]"), "")
        return when {
            digits.startsWith("0") -> "62" + digits.substring(1)
            digits.startsWith("8") -> "62$digits"
            else -> digits
        }
    }

    fun isValidIndonesianWa(raw: String): Boolean {
        val normalized = normalizeToWaNumber(raw)
        return normalized.startsWith("628") && normalized.length in 11..15
    }

    fun formatDisplayPhone(raw: String): String {
        val normalized = normalizeToWaNumber(raw)
        if (!normalized.startsWith("62") || normalized.length < 10) return raw.trim()
        val body = normalized.substring(2)
        val p1 = body.take(3)
        val p2 = body.drop(3).take(4)
        val p3 = body.drop(7)
        return listOf(p1, p2, p3).filter { it.isNotEmpty() }.joinToString("-", prefix = "+62 ")
    }

    fun buildConfirmationMessage(
        buyerName: String,
        orderCode: String?,
        items: List<ItemPesananModel>,
        totalAmount: Long
    ): String {
        val safeName = buyerName.trim().ifEmpty { "Kak" }
        val itemText = if (items.isEmpty()) {
            "(belum ada produk)"
        } else {
            items.joinToString(", ") {
                val cleanColor = ColorPaletteHelper.displayColorName(it.warna)
                "${it.namaProduk} ($cleanColor, ${it.ukuran}) ×${it.jumlah} @${FormatUtils.formatRupiah(it.hargaSatuan)}"
            }
        }
        val codePart = if (!orderCode.isNullOrBlank()) " ($orderCode)" else ""
        return "Halo Sis $safeName, pesanan$codePart di Dianny Collection: $itemText sudah di-keep ya! Total: ${FormatUtils.formatRupiah(totalAmount)}. Mohon konfirmasi jika sudah sesuai."
    }

    fun openWhatsApp(context: Context, rawPhone: String, message: String = ""): Boolean {
        val formatted = normalizeToWaNumber(rawPhone)
        if (formatted.length < 10) {
            Toast.makeText(context, "Nomor WhatsApp tidak valid.", Toast.LENGTH_SHORT).show()
            return false
        }
        val uriBuilder = StringBuilder("https://wa.me/").append(formatted)
        if (message.isNotBlank()) {
            uriBuilder.append("?text=").append(Uri.encode(message))
        }
        val waUri = Uri.parse(uriBuilder.toString())
        val waPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in waPackages) {
            val intent = Intent(Intent.ACTION_VIEW, waUri).apply {
                setPackage(pkg)
            }
            try {
                context.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
            }
        }
        Toast.makeText(
            context,
            "WhatsApp tidak terpasang di perangkat ini. Pesanan tetap aman tersimpan.",
            Toast.LENGTH_LONG
        ).show()
        return false
    }
}
