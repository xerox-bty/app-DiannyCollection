package com.example.mobile

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.mobile.data.model.ProdukWithVarian
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.databinding.ActivityProductListBinding
import com.example.mobile.databinding.DialogCategoryFilterBinding
import com.example.mobile.util.FormatUtils
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView

class ProductListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProductListBinding
    private val productRepo: ProductRepository = LocalProductRepository.getInstance()
    private var selectedCategory: String = "Semua"
    private var searchQuery: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProductListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupAdminNav(this, R.id.navProducts)

        setupClickListeners()
        setupSearchWatcher()
        refreshCategoryFilterUI()
        renderProducts()
    }

    override fun onResume() {
        super.onResume()
        refreshCategoryFilterUI()
        renderProducts()
    }

    private fun setupSearchWatcher() {
        binding.etSearchProduct.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim() ?: ""
                renderProducts()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupClickListeners() {
        binding.btnAddProduct.setOnClickListener {
            startActivity(Intent(this, AddEditProductActivity::class.java))
        }

        binding.btnSearchProduct.setOnClickListener {
            val isVisible = binding.etSearchProduct.visibility == View.VISIBLE
            binding.etSearchProduct.visibility = if (isVisible) View.GONE else View.VISIBLE
            if (isVisible) {
                binding.etSearchProduct.setText("")
            } else {
                binding.etSearchProduct.requestFocus()
            }
        }

        binding.btnCategoryFilter.setOnClickListener {
            showCategoryFilterBottomSheet()
        }
    }

    private fun selectCategory(category: String) {
        selectedCategory = category
        refreshCategoryFilterUI()
        renderProducts()
    }

    private fun refreshCategoryFilterUI() {
        val isAll = selectedCategory.equals("Semua", ignoreCase = true)
        val darkColor = ContextCompat.getColor(this, R.color.primary_dark)
        val onDark = ContextCompat.getColor(this, R.color.text_on_dark)
        val primaryText = ContextCompat.getColor(this, R.color.text_primary)
        val secondary = ContextCompat.getColor(this, R.color.text_secondary)
        val surfaceWhite = ContextCompat.getColor(this, R.color.surface_white)

        binding.tvCategoryFilterLabel.text = "Kategori: $selectedCategory ▾"
        if (!isAll) {
            binding.btnCategoryFilter.backgroundTintList = ColorStateList.valueOf(darkColor)
            binding.tvCategoryFilterLabel.setTextColor(onDark)
            binding.ivCategoryFilterIcon.imageTintList = ColorStateList.valueOf(onDark)
        } else {
            binding.btnCategoryFilter.backgroundTintList = ColorStateList.valueOf(surfaceWhite)
            binding.tvCategoryFilterLabel.setTextColor(primaryText)
            binding.ivCategoryFilterIcon.imageTintList = ColorStateList.valueOf(primaryText)
        }

        val allCategories = buildList {
            add("Semua")
            productRepo.getCategories().forEach { cat ->
                if (none { it.equals(cat.namaKategori, ignoreCase = true) }) {
                    add(cat.namaKategori)
                }
            }
        }

        val quickCategories = buildList {
            addAll(allCategories.take(5))
            if (none { it.equals(selectedCategory, ignoreCase = true) }) {
                add(selectedCategory)
            }
        }

        binding.containerQuickCategoryChips.removeAllViews()
        quickCategories.forEachIndexed { index, label ->
            val active = label.equals(selectedCategory, ignoreCase = true)
            val chip = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    FormatUtils.dp(this@ProductListActivity, 44)
                ).apply {
                    if (index > 0) marginStart = FormatUtils.dp(this@ProductListActivity, 8)
                }
                gravity = Gravity.CENTER
                setPadding(
                    FormatUtils.dp(this@ProductListActivity, 16),
                    0,
                    FormatUtils.dp(this@ProductListActivity, 16),
                    0
                )
                text = label
                textSize = 13f
                isClickable = true
                isFocusable = true
                if (active) {
                    setBackgroundResource(R.drawable.bg_pill_badge)
                    backgroundTintList = ColorStateList.valueOf(darkColor)
                    setTextColor(onDark)
                    setTypeface(null, Typeface.BOLD)
                } else {
                    setBackgroundResource(R.drawable.bg_chip_inactive)
                    backgroundTintList = null
                    setTextColor(secondary)
                    setTypeface(null, Typeface.NORMAL)
                }
                setOnClickListener { selectCategory(label) }
            }
            binding.containerQuickCategoryChips.addView(chip)
        }
    }

    private fun showCategoryFilterBottomSheet() {
        val allProducts = productRepo.getAllProductsWithVariants(categoryFilter = "Semua", query = "")
        val countByCategory = allProducts.groupingBy { it.namaKategori.lowercase() }.eachCount()

        val options = buildList {
            add(CategoryOption("Semua", allProducts.size))
            productRepo.getCategories().forEach { cat ->
                val count = countByCategory[cat.namaKategori.lowercase()] ?: 0
                add(CategoryOption(cat.namaKategori, count))
            }
        }

        val dialog = BottomSheetDialog(this)
        val sheetBinding = DialogCategoryFilterBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val adapter = CategoryFilterAdapter(
            selectedCategory = selectedCategory,
            onSelect = { chosen ->
                selectCategory(chosen.name)
                dialog.dismiss()
            }
        )
        sheetBinding.rvCategoryFilter.layoutManager = LinearLayoutManager(this)
        sheetBinding.rvCategoryFilter.adapter = adapter
        adapter.submitList(options)

        sheetBinding.btnCloseCategorySheet.setOnClickListener { dialog.dismiss() }

        sheetBinding.etSearchCategory.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                val filtered = if (q.isEmpty()) {
                    options
                } else {
                    options.filter { it.name.lowercase().contains(q) }
                }
                adapter.submitList(filtered)
                sheetBinding.tvEmptyCategorySheet.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialog.show()
    }

    private fun renderProducts() {
        val container = binding.containerProductGrid
        container.removeAllViews()

        val products = productRepo.getAllProductsWithVariants(selectedCategory, searchQuery)
        if (products.isEmpty()) {
            binding.tvEmptyProducts.visibility = View.VISIBLE
            return
        }
        binding.tvEmptyProducts.visibility = View.GONE

        val thumbColors = listOf(
            R.color.thumb_maroon,
            R.color.thumb_purple,
            R.color.thumb_gold,
            R.color.thumb_beige
        )

        var idx = 0
        while (idx < products.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = 2f
                isBaselineAligned = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = FormatUtils.dp(this@ProductListActivity, 12)
                }
            }

            row.addView(buildProductCard(products[idx], thumbColors[idx % thumbColors.size], isLeft = true))
            if (idx + 1 < products.size) {
                row.addView(
                    buildProductCard(products[idx + 1], thumbColors[(idx + 1) % thumbColors.size], isLeft = false)
                )
            } else {
                row.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                        marginStart = FormatUtils.dp(this@ProductListActivity, 6)
                    }
                })
            }
            container.addView(row)
            idx += 2
        }
    }

    private fun buildProductCard(product: ProdukWithVarian, thumbColorRes: Int, isLeft: Boolean): MaterialCardView {
        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (isLeft) marginEnd = FormatUtils.dp(this@ProductListActivity, 6)
                else marginStart = FormatUtils.dp(this@ProductListActivity, 6)
            }
            radius = FormatUtils.dp(this@ProductListActivity, 20).toFloat()
            cardElevation = FormatUtils.dp(this@ProductListActivity, 1).toFloat()
            strokeWidth = FormatUtils.dp(this@ProductListActivity, 1)
            strokeColor = ContextCompat.getColor(this@ProductListActivity, R.color.divider_stroke)
            setCardBackgroundColor(ContextCompat.getColor(this@ProductListActivity, R.color.surface_white))
            isClickable = true
            isFocusable = true
            setOnClickListener { openDetail(product.idProduk) }
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = FormatUtils.dp(this@ProductListActivity, 12)
            setPadding(p, p, p, p)
        }

        val thumb = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                FormatUtils.dp(this@ProductListActivity, 118)
            )
            radius = FormatUtils.dp(this@ProductListActivity, 14).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(this@ProductListActivity, thumbColorRes))
        }
        val skuOverlay = TextView(this).apply {
            text = product.kodeProduk
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@ProductListActivity, R.color.text_on_dark))
            gravity = Gravity.CENTER
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        thumb.addView(skuOverlay)
        inner.addView(thumb)

        val (badgeText, badgeTextColor, badgeBgColor) = when {
            product.isOutOfStock -> Triple("●  Habis", R.color.status_red, R.color.status_red_bg)
            product.isLowStock -> Triple("●  Sisa ${product.totalStok}", R.color.status_warning, R.color.status_warning_bg)
            else -> Triple("●  Stok ${product.totalStok}", R.color.status_green, R.color.status_green_bg)
        }
        val badge = TextView(this).apply {
            text = badgeText
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@ProductListActivity, badgeTextColor))
            setBackgroundResource(R.drawable.bg_pill_badge)
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this@ProductListActivity, badgeBgColor))
            setPadding(
                FormatUtils.dp(this@ProductListActivity, 10),
                FormatUtils.dp(this@ProductListActivity, 4),
                FormatUtils.dp(this@ProductListActivity, 10),
                FormatUtils.dp(this@ProductListActivity, 4)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@ProductListActivity, 10)
            }
        }
        inner.addView(badge)

        val tvName = TextView(this).apply {
            text = product.namaProduk
            textSize = 14f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@ProductListActivity, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@ProductListActivity, 8)
            }
        }
        inner.addView(tvName)

        val tvMeta = TextView(this).apply {
            text = "${product.namaKategori} · ${product.varians.size} varian"
            textSize = 11f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(ContextCompat.getColor(this@ProductListActivity, R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@ProductListActivity, 2)
            }
        }
        inner.addView(tvMeta)

        val tvPrice = TextView(this).apply {
            text = FormatUtils.formatRupiah(product.harga)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(
                ContextCompat.getColor(
                    this@ProductListActivity,
                    if (product.isOutOfStock) R.color.text_hint_on_light else R.color.accent_gold_text
                )
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@ProductListActivity, 6)
            }
        }
        inner.addView(tvPrice)

        card.addView(inner)
        return card
    }

    private fun openDetail(productId: Long) {
        val intent = Intent(this, ProductDetailActivity::class.java)
        intent.putExtra(ProductDetailActivity.EXTRA_PRODUCT_ID, productId)
        startActivity(intent)
    }

    private data class CategoryOption(
        val name: String,
        val productCount: Int
    )

    private class CategoryFilterAdapter(
        private val selectedCategory: String,
        private val onSelect: (CategoryOption) -> Unit
    ) : RecyclerView.Adapter<CategoryFilterAdapter.ViewHolder>() {

        private val items = mutableListOf<CategoryOption>()

        fun submitList(newItems: List<CategoryOption>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_category_filter, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            val isSelected = item.name.equals(selectedCategory, ignoreCase = true)
            holder.tvName.text = item.name
            holder.tvCount.text = "${item.productCount} produk"
            holder.tvCheck.visibility = if (isSelected) View.VISIBLE else View.GONE
            holder.card.strokeColor = ContextCompat.getColor(
                holder.itemView.context,
                if (isSelected) R.color.primary_dark else R.color.divider_stroke
            )
            holder.itemView.setOnClickListener { onSelect(item) }
        }

        override fun getItemCount(): Int = items.size

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val card: MaterialCardView = itemView.findViewById(R.id.cardCategoryOption)
            val tvName: TextView = itemView.findViewById(R.id.tvCategoryOptionName)
            val tvCount: TextView = itemView.findViewById(R.id.tvCategoryOptionCount)
            val tvCheck: TextView = itemView.findViewById(R.id.tvCategoryCheckmark)
        }
    }
}
