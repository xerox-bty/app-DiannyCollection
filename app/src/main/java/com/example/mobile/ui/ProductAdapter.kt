package com.example.mobile.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.mobile.R
import com.example.mobile.data.model.ProdukWithVarian
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.ProductImageLoader
import com.google.android.material.card.MaterialCardView
import kotlin.math.abs

class ProductAdapter(
    private val onProductClick: (ProdukWithVarian) -> Unit
) : RecyclerView.Adapter<ProductAdapter.ViewHolder>() {

    private val items = mutableListOf<ProdukWithVarian>()

    fun submitList(newItems: List<ProdukWithVarian>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_product_grid, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val product = items[position]
        val ctx = holder.itemView.context

        val (bgColorInt, skuTextColorInt) = resolveCategoryPlaceholderColors(product.namaKategori)
        holder.cardThumb.setCardBackgroundColor(bgColorInt)
        holder.tvSkuOverlay.text = product.kodeProduk
        holder.tvSkuOverlay.setTextColor(skuTextColorInt)
        ProductImageLoader.loadInto(
            imageView = holder.ivThumb,
            rawPath = product.pathFoto,
            placeholderView = holder.tvSkuOverlay,
            centerCrop = true
        )

        val (badgeText, badgeTextColor, badgeBgColor) = when {
            product.isOutOfStock -> Triple("●  Habis", R.color.status_red, R.color.status_red_bg)
            product.isLowStock -> Triple("●  Sisa ${product.totalStok}", R.color.status_warning, R.color.status_warning_bg)
            else -> Triple("●  Stok ${product.totalStok}", R.color.status_green, R.color.status_green_bg)
        }
        holder.tvStockBadge.text = badgeText
        holder.tvStockBadge.setTextColor(ContextCompat.getColor(ctx, badgeTextColor))
        holder.tvStockBadge.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(ctx, badgeBgColor))

        holder.tvName.text = product.namaProduk
        holder.tvMeta.text = "${product.namaKategori} · ${product.varians.size} varian"
        holder.tvPrice.text = FormatUtils.formatRupiah(product.harga)
        holder.tvPrice.setTextColor(
            ContextCompat.getColor(
                ctx,
                if (product.isOutOfStock) R.color.text_hint_on_light else R.color.accent_gold_text
            )
        )

        holder.itemView.setOnClickListener { onProductClick(product) }
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardThumb: MaterialCardView = itemView.findViewById(R.id.cardProductThumb)
        val tvSkuOverlay: TextView = itemView.findViewById(R.id.tvProductSkuOverlay)
        val ivThumb: ImageView = itemView.findViewById(R.id.ivProductThumb)
        val tvStockBadge: TextView = itemView.findViewById(R.id.tvProductStockBadge)
        val tvName: TextView = itemView.findViewById(R.id.tvProductName)
        val tvMeta: TextView = itemView.findViewById(R.id.tvProductMeta)
        val tvPrice: TextView = itemView.findViewById(R.id.tvProductPrice)
    }

    companion object {
        private val fallbackCategoryPalettes = listOf(
            Pair("#5C3D5E", "#FFFFFF"),
            Pair("#2E4A62", "#FFFFFF"),
            Pair("#9E4B6C", "#FFFFFF"),
            Pair("#47586B", "#FFFFFF"),
            Pair("#7D3C5C", "#FFFFFF")
        )

        fun resolveCategoryPlaceholderColors(kategori: String): Pair<Int, Int> {
            val normalized = kategori.trim().lowercase()
            val (bgHex, textHex) = when {
                normalized.contains("kebaya") -> Pair("#880E4F", "#FFFFFF")
                normalized.contains("pakaian bali") ||
                    normalized.contains("udeng") ||
                    normalized.contains("ibadah") ||
                    normalized.contains("bali") -> Pair("#1B2A47", "#FFFFFF")
                normalized.contains("kaos") -> Pair("#FF6B8B", "#FFFFFF")
                normalized.contains("sandal") -> Pair("#F1D4D4", "#0D222F")
                else -> fallbackCategoryPalettes[abs(normalized.hashCode()) % fallbackCategoryPalettes.size]
            }
            return Pair(Color.parseColor(bgHex), Color.parseColor(textHex))
        }
    }
}
