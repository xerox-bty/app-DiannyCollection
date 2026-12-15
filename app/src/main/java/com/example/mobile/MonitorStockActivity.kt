package com.example.mobile

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.mobile.data.model.VarianStokDetail
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.ActivityMonitorStockBinding
import com.example.mobile.databinding.DialogCategoryFilterBinding
import com.example.mobile.util.ColorPaletteHelper
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.KeyboardVisibilityHelper
import com.example.mobile.util.ProductImageLoader
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView

class MonitorStockActivity : BaseActivity() {

    private lateinit var binding: ActivityMonitorStockBinding
    private val stockRepo: StockRepository = LocalStockRepository.getInstance()
    private val productRepo: ProductRepository = LocalProductRepository.getInstance()
    private var isOwner = false
    private var activeFilter = "OUT"
    private var searchQuery = ""
    private var selectedCategory = "Semua"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMonitorStockBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = BottomNavHelper.resolveIsOwner(this)
        BottomNavHelper.setupSharedNav(this, isOwner, R.id.navStock)

        setupClickListeners()
        setupSearchWatcher()
        attachKeyboardNavbarHider(
            rootView = binding.root,
            bottomNavView = findViewById(R.id.bottomNavAdmin) ?: findViewById(R.id.bottomNavOwner),
            scrollContentToPad = binding.scrollMonitorStock.getChildAt(0)
        )
        KeyboardVisibilityHelper.markKeepKeyboardOnTap(binding.btnClearStockSearch)
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(binding.scrollMonitorStock, binding.etSearchStock, topOffsetDp = 48)
        updateCategoryButtonUI()
        refreshStockView()
    }

    override fun onResume() {
        super.onResume()
        refreshStockView()
    }

    private fun setupSearchWatcher() {
        binding.etSearchStock.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                binding.btnClearStockSearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
                refreshStockView()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupClickListeners() {
        binding.btnClearStockSearch.setOnClickListener {
            binding.etSearchStock.setText("")
        }

        binding.btnStockCategoryFilter.setOnClickListener {
            showCategoryFilterBottomSheet()
        }

        binding.tabStockOut.setOnClickListener {
            activeFilter = "OUT"
            refreshStockView()
        }
        binding.tabStockLow.setOnClickListener {
            activeFilter = "LOW"
            refreshStockView()
        }
        binding.tabStockSafe.setOnClickListener {
            activeFilter = "SAFE"
            refreshStockView()
        }
    }

    private fun updateCategoryButtonUI() {
        val isAll = selectedCategory.equals("Semua", ignoreCase = true)
        val darkColor = ContextCompat.getColor(this, R.color.primary_dark)
        val surfaceWhite = ContextCompat.getColor(this, R.color.surface_white)
        val onDark = ContextCompat.getColor(this, R.color.text_on_dark)
        val primaryText = ContextCompat.getColor(this, R.color.text_primary)

        binding.tvStockCategoryLabel.text = "Kategori: $selectedCategory ▾"
        if (!isAll) {
            binding.btnStockCategoryFilter.backgroundTintList = ColorStateList.valueOf(darkColor)
            binding.tvStockCategoryLabel.setTextColor(onDark)
        } else {
            binding.btnStockCategoryFilter.backgroundTintList = ColorStateList.valueOf(surfaceWhite)
            binding.tvStockCategoryLabel.setTextColor(primaryText)
        }
    }

    private fun showCategoryFilterBottomSheet() {
        val allVariants = stockRepo.getAllVariantStockDetails()
        val countByCategory = allVariants.groupingBy { it.namaKategori.lowercase() }.eachCount()

        val options = buildList {
            add(StockCategoryOption("Semua", allVariants.size))
            productRepo.getCategories().forEach { cat ->
                val count = countByCategory[cat.namaKategori.lowercase()] ?: 0
                add(StockCategoryOption(cat.namaKategori, count))
            }
        }

        val dialog = BottomSheetDialog(this)
        val sheetBinding = DialogCategoryFilterBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val adapter = StockCategoryAdapter(
            selectedCategory = selectedCategory,
            onSelect = { chosen ->
                selectedCategory = chosen.name
                updateCategoryButtonUI()
                refreshStockView()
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

    private fun refreshStockView() {
        val allVariants = stockRepo.getAllVariantStockDetails()
        val q = searchQuery.lowercase()

        val matched = allVariants.filter { v ->
            val catOk = selectedCategory.equals("Semua", ignoreCase = true) ||
                v.namaKategori.equals(selectedCategory, ignoreCase = true)
            val queryOk = q.isBlank() ||
                v.namaProduk.lowercase().contains(q) ||
                v.kodeProduk.lowercase().contains(q) ||
                ColorPaletteHelper.displayColorName(v.warna).lowercase().contains(q) ||
                v.ukuran.lowercase().contains(q)
            catOk && queryOk
        }

        val outList = matched.filter { it.isOut }
        val lowList = matched.filter { it.isLow }
        val safeList = matched.filter { it.isSafe }

        binding.tabStockOut.text = "Habis ${outList.size}"
        binding.tabStockLow.text = "Menipis ${lowList.size}"
        binding.tabStockSafe.text = "Aman ${safeList.size}"

        updateTabHighlight()

        val items = when (activeFilter) {
            "OUT" -> outList
            "LOW" -> lowList
            "SAFE" -> safeList
            else -> matched
        }

        val listContainer = binding.containerStockItems
        listContainer.removeAllViews()

        if (items.isEmpty()) {
            binding.cardStockList.visibility = View.GONE
            binding.tvEmptyStock.visibility = View.VISIBLE
            return
        }

        binding.cardStockList.visibility = View.VISIBLE
        binding.tvEmptyStock.visibility = View.GONE

        items.forEachIndexed { index, item ->
            listContainer.addView(buildStockRow(item))
            if (index < items.lastIndex) {
                listContainer.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        FormatUtils.dp(this@MonitorStockActivity, 1)
                    ).apply {
                        topMargin = FormatUtils.dp(this@MonitorStockActivity, 14)
                        bottomMargin = FormatUtils.dp(this@MonitorStockActivity, 14)
                    }
                    setBackgroundColor(ContextCompat.getColor(this@MonitorStockActivity, R.color.divider_stroke))
                })
            }
        }
    }

    private fun updateTabHighlight() {
        val tabs = listOf(
            binding.tabStockOut to "OUT",
            binding.tabStockLow to "LOW",
            binding.tabStockSafe to "SAFE"
        )
        val darkColor = ContextCompat.getColor(this, R.color.primary_dark)
        val onDark = ContextCompat.getColor(this, R.color.text_on_dark)
        val secondary = ContextCompat.getColor(this, R.color.text_secondary)

        tabs.forEach { (tab, key) ->
            if (key == activeFilter) {
                tab.setBackgroundResource(R.drawable.bg_pill_badge)
                tab.backgroundTintList = ColorStateList.valueOf(darkColor)
                tab.setTextColor(onDark)
                tab.setTypeface(null, Typeface.BOLD)
            } else {
                tab.background = null
                tab.setTextColor(secondary)
                tab.setTypeface(null, Typeface.NORMAL)
            }
        }
    }

    private fun buildStockRow(item: VarianStokDetail): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val thumbBg = when {
            item.isOut -> R.color.status_red_bg
            item.isLow -> R.color.status_warning_bg
            else -> R.color.status_green_bg
        }
        val countColor = when {
            item.isOut -> R.color.status_red
            item.isLow -> R.color.status_warning
            else -> R.color.status_green
        }

        val thumb = MaterialCardView(this).apply {
            val size = FormatUtils.dp(this@MonitorStockActivity, 52)
            layoutParams = LinearLayout.LayoutParams(size, size)
            radius = FormatUtils.dp(this@MonitorStockActivity, 12).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(ContextCompat.getColor(this@MonitorStockActivity, thumbBg))
        }
        val thumbStack = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val tvCount = TextView(this).apply {
            text = item.jumlahStok.toString()
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@MonitorStockActivity, countColor))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val ivPhoto = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Foto ${item.namaProduk}"
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        thumbStack.addView(tvCount)
        thumbStack.addView(ivPhoto)
        thumb.addView(thumbStack)
        row.addView(thumb)

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = FormatUtils.dp(this@MonitorStockActivity, 12)
                marginEnd = FormatUtils.dp(this@MonitorStockActivity, 8)
            }
        }
        val tvName = TextView(this).apply {
            text = item.namaProduk
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@MonitorStockActivity, R.color.text_primary))
        }
        val cleanColor = ColorPaletteHelper.displayColorName(item.warna)
        val tvSku = TextView(this).apply {
            text = "${item.kodeProduk} · $cleanColor (${item.ukuran}) · ${item.namaKategori}"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@MonitorStockActivity, R.color.text_secondary))
        }
        val stockBadgeText = when {
            item.isOut -> "●  Habis (0 pcs)"
            item.isLow -> "●  Sisa ${item.jumlahStok} pcs"
            else -> "●  Stok ${item.jumlahStok} pcs"
        }
        val tvStockPill = TextView(this).apply {
            text = stockBadgeText
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@MonitorStockActivity, countColor))
            setBackgroundResource(R.drawable.bg_pill_badge)
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this@MonitorStockActivity, thumbBg))
            setPadding(
                FormatUtils.dp(this@MonitorStockActivity, 8),
                FormatUtils.dp(this@MonitorStockActivity, 2),
                FormatUtils.dp(this@MonitorStockActivity, 8),
                FormatUtils.dp(this@MonitorStockActivity, 2)
            )
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@MonitorStockActivity, 4)
            }
        }
        textCol.addView(tvName)
        textCol.addView(tvSku)
        textCol.addView(tvStockPill)
        row.addView(textCol)

        ProductImageLoader.loadInto(
            imageView = ivPhoto,
            rawPath = item.pathFoto,
            placeholderView = tvCount,
            centerCrop = true
        ) { loaded ->
            tvStockPill.visibility = if (loaded) View.VISIBLE else View.GONE
        }

        if (!isOwner) {
            val btnRestock = TextView(this).apply {
                text = "+ Restok"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(this@MonitorStockActivity, R.color.text_on_dark))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(this@MonitorStockActivity, R.color.primary_dark)
                )
                setPadding(
                    FormatUtils.dp(this@MonitorStockActivity, 14),
                    FormatUtils.dp(this@MonitorStockActivity, 10),
                    FormatUtils.dp(this@MonitorStockActivity, 14),
                    FormatUtils.dp(this@MonitorStockActivity, 10)
                )
                minHeight = FormatUtils.dp(this@MonitorStockActivity, 44)
                isClickable = true
                isFocusable = true
                setOnClickListener { showRestockDialog(item) }
            }
            row.addView(btnRestock)
        }

        return row
    }

    private fun showRestockDialog(item: VarianStokDetail) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = FormatUtils.dp(this@MonitorStockActivity, 20)
            setPadding(pad, FormatUtils.dp(this@MonitorStockActivity, 12), pad, 0)
        }
        val etQty = EditText(this).apply {
            hint = "Jumlah stok masuk (contoh: 10)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("10")
        }
        val etNote = EditText(this).apply {
            hint = "Keterangan (opsional, misal: Restok supplier)"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        container.addView(etQty)
        container.addView(etNote)

        val cleanColor = ColorPaletteHelper.displayColorName(item.warna)
        AlertDialog.Builder(this)
            .setTitle("Restok ${item.namaProduk} ($cleanColor · ${item.ukuran})")
            .setMessage("Stok saat ini: ${item.jumlahStok} pcs")
            .setView(container)
            .setPositiveButton("Simpan Restok") { _, _ ->
                val qty = etQty.text?.toString()?.trim()?.toIntOrNull() ?: 0
                val note = etNote.text?.toString()?.trim()
                stockRepo.restockVariant(item.idVarian, qty, note)
                    .onSuccess { newStock ->
                        Toast.makeText(
                            this,
                            "Stok ${item.namaProduk} (${item.ukuran}) sekarang $newStock pcs.",
                            Toast.LENGTH_SHORT
                        ).show()
                        refreshStockView()
                    }
                    .onFailure { err ->
                        Toast.makeText(this, err.message ?: "Gagal menyimpan restok.", Toast.LENGTH_SHORT).show()
                    }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private data class StockCategoryOption(
        val name: String,
        val variantCount: Int
    )

    private class StockCategoryAdapter(
        private val selectedCategory: String,
        private val onSelect: (StockCategoryOption) -> Unit
    ) : RecyclerView.Adapter<StockCategoryAdapter.ViewHolder>() {

        private val items = mutableListOf<StockCategoryOption>()

        fun submitList(newItems: List<StockCategoryOption>) {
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
            holder.tvCount.text = "${item.variantCount} varian stok"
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
