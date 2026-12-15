package com.example.mobile

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.databinding.ActivityProductListBinding
import com.example.mobile.databinding.DialogCategoryFilterBinding
import com.example.mobile.ui.ProductAdapter
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.KeyboardVisibilityHelper
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView

class ProductListActivity : BaseActivity() {

    private lateinit var binding: ActivityProductListBinding
    private val productRepo: ProductRepository = LocalProductRepository.getInstance()
    private lateinit var productAdapter: ProductAdapter
    private var selectedCategory: String = "Semua"
    private var searchQuery: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProductListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupAdminNav(this, R.id.navProducts)

        setupProductRecycler()
        setupClickListeners()
        setupSearchWatcher()
        attachKeyboardNavbarHider(
            rootView = binding.root,
            bottomNavView = findViewById(R.id.bottomNavAdmin),
            scrollContentToPad = binding.scrollProducts.getChildAt(0),
            extraFloatingViewsToHide = listOf(binding.btnAddProduct)
        )
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(binding.scrollProducts, binding.etSearchProduct, topOffsetDp = 48)
        refreshCategoryFilterUI()
        renderProducts()
    }

    override fun onResume() {
        super.onResume()
        refreshCategoryFilterUI()
        renderProducts()
    }

    private fun setupProductRecycler() {
        productAdapter = ProductAdapter { product ->
            openDetail(product.idProduk)
        }
        binding.rvProducts.layoutManager = GridLayoutManager(this, 2)
        binding.rvProducts.adapter = productAdapter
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
        val products = productRepo.getAllProductsWithVariants(selectedCategory, searchQuery)
        productAdapter.submitList(products)
        if (products.isEmpty()) {
            binding.tvEmptyProducts.visibility = View.VISIBLE
            binding.rvProducts.visibility = View.GONE
        } else {
            binding.tvEmptyProducts.visibility = View.GONE
            binding.rvProducts.visibility = View.VISIBLE
        }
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
