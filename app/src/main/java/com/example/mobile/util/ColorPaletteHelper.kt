package com.example.mobile.util

import android.graphics.Color
import kotlin.math.sqrt

data class ColorOption(
    val name: String,
    val hex: String,
    val baseKeywords: List<String>
) {
    val colorInt: Int
        get() = try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            Color.parseColor("#880E4F")
        }
}

object ColorPaletteHelper {

    private val hexRegex = Regex("#[0-9A-Fa-f]{6}")

    val catalog: List<ColorOption> = listOf(
        // Hijau
        ColorOption("Hijau Sage", "#87A96B", listOf("hijau", "sage", "green")),
        ColorOption("Hijau Botol", "#1B4D3E", listOf("hijau", "botol", "green", "tua")),
        ColorOption("Hijau Mint", "#98D8C8", listOf("hijau", "mint", "pastel", "green")),
        ColorOption("Hijau Army", "#4B5320", listOf("hijau", "army", "tni", "green")),
        ColorOption("Hijau Olive", "#708238", listOf("hijau", "olive", "zaitun", "green")),
        ColorOption("Hijau Emerald", "#046307", listOf("hijau", "emerald", "zamrud", "green")),
        ColorOption("Hijau Matcha", "#8BA870", listOf("hijau", "matcha", "green")),
        ColorOption("Hijau Tosca", "#008080", listOf("hijau", "tosca", "toska", "teal")),

        // Biru
        ColorOption("Biru Navy", "#1B2A4A", listOf("biru", "navy", "dongker", "blue")),
        ColorOption("Biru Denim", "#4F709C", listOf("biru", "denim", "jeans", "blue")),
        ColorOption("Biru Wardah", "#6CA6CD", listOf("biru", "wardah", "blue")),
        ColorOption("Biru Langit", "#87CEEB", listOf("biru", "langit", "sky", "muda", "blue")),
        ColorOption("Biru Elektrik", "#0047AB", listOf("biru", "elektrik", "benhur", "cobalt", "blue")),
        ColorOption("Biru Pastel", "#AEC6CF", listOf("biru", "pastel", "baby", "blue")),

        // Merah
        ColorOption("Marun", "#880E4F", listOf("merah", "marun", "maroon", "red")),
        ColorOption("Merah Bata", "#B23A2E", listOf("merah", "bata", "terakota", "terracotta", "red")),
        ColorOption("Merah Cabai", "#C81D25", listOf("merah", "cabai", "cabe", "cerah", "red")),
        ColorOption("Merah Burgundy", "#6B0F1A", listOf("merah", "burgundy", "wine", "red")),
        ColorOption("Merah Rose", "#C22B68", listOf("merah", "rose", "pink", "fanta")),

        // Cokelat
        ColorOption("Cokelat Milo", "#8B6B4F", listOf("cokelat", "coklat", "milo", "brown")),
        ColorOption("Cokelat Mocca", "#7B5E4B", listOf("cokelat", "coklat", "mocca", "moka", "brown")),
        ColorOption("Cokelat Susu", "#B89B7A", listOf("cokelat", "coklat", "susu", "coksu", "brown")),
        ColorOption("Cokelat Mahoni", "#5C2C16", listOf("cokelat", "coklat", "mahoni", "tua", "brown")),
        ColorOption("Cokelat Khaki", "#C3B091", listOf("cokelat", "coklat", "khaki", "kaki", "brown")),
        ColorOption("Cokelat Caramel", "#AF6E4D", listOf("cokelat", "coklat", "caramel", "karamel", "brown")),

        // Pink
        ColorOption("Dusty Pink", "#D8A2A8", listOf("pink", "dusty", "merah muda")),
        ColorOption("Baby Pink", "#F4C2C2", listOf("pink", "baby", "pastel", "merah muda")),
        ColorOption("Pink Fuchsia", "#D63384", listOf("pink", "fuchsia", "fanta", "magenta")),
        ColorOption("Peach", "#F5B895", listOf("pink", "peach", "salem", "oranye")),

        // Ungu
        ColorOption("Ungu Lilac", "#C8A2C8", listOf("ungu", "lilac", "pastel", "purple")),
        ColorOption("Ungu Lavender", "#967BB6", listOf("ungu", "lavender", "purple")),
        ColorOption("Ungu Mauve", "#915F6D", listOf("ungu", "mauve", "dusty", "purple")),
        ColorOption("Ungu Terong", "#4B1D52", listOf("ungu", "terong", "plum", "tua", "purple")),

        // Kuning & Emas
        ColorOption("Kuning Mustard", "#D4A017", listOf("kuning", "mustard", "kunyit", "yellow")),
        ColorOption("Kuning Emas", "#C99A2E", listOf("kuning", "emas", "gold", "yellow")),
        ColorOption("Kuning Lemon", "#F4E04D", listOf("kuning", "lemon", "cerah", "yellow")),

        // Netral (Hitam, Putih, Krem, Abu)
        ColorOption("Hitam", "#121212", listOf("hitam", "black", "gelap")),
        ColorOption("Putih", "#F8F9FA", listOf("putih", "white", "bersih")),
        ColorOption("Putih Tulang", "#F3EFE0", listOf("putih", "tulang", "broken white", "ivory")),
        ColorOption("Krem", "#E8D5B7", listOf("krem", "cream", "beige", "nude")),
        ColorOption("Abu Muda", "#B0BEC5", listOf("abu", "abu-abu", "grey", "gray", "silver")),
        ColorOption("Abu Tua", "#546E7A", listOf("abu", "abu-abu", "charcoal", "dark grey", "gray"))
    )

    fun searchSuggestions(query: String): List<ColorOption> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val exactOrPrefix = catalog.filter { opt ->
            opt.name.lowercase().contains(q) || opt.baseKeywords.any { it.startsWith(q) || q.contains(it) }
        }
        return exactOrPrefix.distinctBy { it.name }.take(8)
    }

    fun extractHex(rawColor: String?): String? {
        if (rawColor.isNullOrBlank()) return null
        return hexRegex.find(rawColor)?.value?.uppercase()
    }

    fun displayColorName(rawColor: String?): String {
        val text = rawColor?.trim().orEmpty()
        if (text.isEmpty()) return "Marun"
        val cleaned = text.replace(Regex("\\s*\\(#[0-9A-Fa-f]{6}\\)"), "").trim()
        return cleaned.ifEmpty { text }
    }

    fun resolveHex(rawColor: String?): String {
        extractHex(rawColor)?.let { return it }
        val clean = displayColorName(rawColor).lowercase()
        val matched = catalog.firstOrNull { it.name.lowercase() == clean }
            ?: catalog.firstOrNull { opt -> clean.contains(opt.name.lowercase()) || opt.name.lowercase().contains(clean) }
            ?: catalog.firstOrNull { opt -> opt.baseKeywords.any { clean.contains(it) } }
        return matched?.hex ?: "#880E4F"
    }

    fun resolveColorInt(rawColor: String?): Int {
        return try {
            Color.parseColor(resolveHex(rawColor))
        } catch (_: Exception) {
            Color.parseColor("#880E4F")
        }
    }

    fun parseStoredColor(rawColor: String?): Pair<String, String> {
        val name = displayColorName(rawColor)
        val hex = resolveHex(rawColor)
        return Pair(name, hex)
    }

    fun toHexString(colorInt: Int): String {
        return String.format("#%06X", 0xFFFFFF and colorInt)
    }

    fun formatForStorage(colorName: String, hexCode: String?): String {
        val cleanName = displayColorName(colorName).trim()
        val cleanHex = hexCode?.trim()?.uppercase()?.takeIf { hexRegex.matches(it) }
        if (cleanName.isEmpty() && cleanHex != null) return cleanHex
        if (cleanHex == null) return cleanName.take(50).ifEmpty { "Marun" }
        val maxNameLen = 50 - cleanHex.length - 3
        val safeName = cleanName.take(maxNameLen.coerceAtLeast(1)).trim()
        return "$safeName ($cleanHex)"
    }

    fun findNearestColorName(colorInt: Int): String {
        val r = Color.red(colorInt)
        val g = Color.green(colorInt)
        val b = Color.blue(colorInt)
        var best = catalog.first()
        var bestDist = Double.MAX_VALUE
        for (opt in catalog) {
            val c = opt.colorInt
            val dr = (r - Color.red(c)).toDouble()
            val dg = (g - Color.green(c)).toDouble()
            val db = (b - Color.blue(c)).toDouble()
            val dist = sqrt(dr * dr + dg * dg + db * db)
            if (dist < bestDist) {
                bestDist = dist
                best = opt
            }
        }
        return if (bestDist <= 55.0) best.name else "Warna Kustom"
    }
}
