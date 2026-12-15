package com.example.mobile

import android.app.Dialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.mobile.data.model.ProdukWithVarian
import com.example.mobile.data.model.VarianProduk
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.databinding.ActivityProductDetailBinding
import com.example.mobile.ui.ProductAdapter
import com.example.mobile.util.ColorPaletteHelper
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.ProductImageLoader

class ProductDetailActivity : BaseActivity() {

    private lateinit var binding: ActivityProductDetailBinding
    private val productRepo: ProductRepository = LocalProductRepository.getInstance()
    private var productId: Long = -1L
    private var product: ProdukWithVarian? = null
    private var selectedColor: String = ""
    private var selectedVariant: VarianProduk? = null
    private var selectedQty: Int = 1
    private var isOwner: Boolean = false
    private val sizeButtons = mutableListOf<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProductDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = BottomNavHelper.resolveIsOwner(this)
        productId = intent.getLongExtra(EXTRA_PRODUCT_ID, -1L)

        if (isOwner) {
            binding.bottomActionBar.visibility = View.GONE
        }

        setupClickListeners()
        loadProduct()
    }

    override fun onResume() {
        super.onResume()
        loadProduct()
    }

    private fun loadProduct() {
        val loaded = if (productId > 0L) {
            productRepo.getProductWithVariantsById(productId)
        } else {
            productRepo.getAllProductsWithVariants().firstOrNull()
        }
        if (loaded == null) {
            Toast.makeText(this, "Produk tidak ditemukan.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        product = loaded
        productId = loaded.idProduk

        val colors = loaded.varians.map { it.warna }.distinct()
        if (selectedColor.isEmpty() || colors.none { it.equals(selectedColor, ignoreCase = true) }) {
            selectedColor = colors.firstOrNull() ?: "Marun"
        }

        bindProductHeader(loaded)
        bindColorSwatches(colors)
        bindSizesForSelectedColor(loaded)
    }

    private fun bindProductHeader(item: ProdukWithVarian) {
        val (bgColorInt, skuTextColorInt) = ProductAdapter.resolveCategoryPlaceholderColors(item.namaKategori)
        binding.imgProductHeader.setBackgroundColor(bgColorInt)
        binding.tvDetailSkuPlaceholder.text = item.kodeProduk
        binding.tvDetailSkuPlaceholder.setTextColor(skuTextColorInt)
        ProductImageLoader.loadInto(
            imageView = binding.ivDetailProductPhoto,
            rawPath = item.pathFoto,
            placeholderView = binding.tvDetailSkuPlaceholder,
            centerCrop = true
        )

        binding.tvCategorySku.text = "${item.namaKategori.uppercase()} · ${item.kodeProduk}"
        binding.tvDetailProductName.text = item.namaProduk
        binding.tvDetailProductPrice.text = FormatUtils.formatRupiah(item.harga)

        val (badgeText, textColor, bgColor) = when {
            item.isOutOfStock -> Triple("●  Habis", R.color.status_red, R.color.status_red_bg)
            item.isLowStock -> Triple("●  Sisa ${item.totalStok}", R.color.status_warning, R.color.status_warning_bg)
            else -> Triple("●  Stok ${item.totalStok}", R.color.status_green, R.color.status_green_bg)
        }
        binding.tvDetailStockBadge.text = badgeText
        binding.tvDetailStockBadge.setTextColor(ContextCompat.getColor(this, textColor))
        binding.tvDetailStockBadge.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, bgColor))
    }

    private fun bindColorSwatches(colors: List<String>) {
        val displayColor = ColorPaletteHelper.displayColorName(selectedColor)
        val hexPart = ColorPaletteHelper.extractHex(selectedColor)
        binding.tvColorLabel.text = if (hexPart != null) "Warna · $displayColor ($hexPart)" else "Warna · $displayColor"

        binding.containerDetailColors.removeAllViews()
        val effectiveColors = colors.ifEmpty { listOf("Marun") }
        val swatchOuterSize = FormatUtils.dp(this, 48)
        val swatchMargin = FormatUtils.dp(this, 10)
        val strokeColor = ContextCompat.getColor(this, R.color.divider_stroke)

        effectiveColors.forEachIndexed { index, rawColor ->
            val isSelected = rawColor.equals(selectedColor, ignoreCase = true)
            val colorInt = ColorPaletteHelper.resolveColorInt(rawColor)

            val wrapper = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(swatchOuterSize, swatchOuterSize).apply {
                    if (index > 0) marginStart = swatchMargin
                }
                if (isSelected) {
                    setBackgroundResource(R.drawable.bg_btn_mode_live)
                    val p = FormatUtils.dp(this@ProductDetailActivity, 4)
                    setPadding(p, p, p, p)
                } else {
                    val p = FormatUtils.dp(this@ProductDetailActivity, 5)
                    setPadding(p, p, p, p)
                }
                isClickable = true
                isFocusable = true
                contentDescription = ColorPaletteHelper.displayColorName(rawColor)
                setOnClickListener { switchColor(rawColor) }
            }

            val circle = View(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colorInt)
                    setStroke(FormatUtils.dp(this@ProductDetailActivity, 1), strokeColor)
                }
            }
            wrapper.addView(circle)
            binding.containerDetailColors.addView(wrapper)
        }

        binding.imgProductHeader.setBackgroundColor(ColorPaletteHelper.resolveColorInt(selectedColor))
    }

    private fun bindSizesForSelectedColor(item: ProdukWithVarian) {
        val variants = item.varians.filter { it.warna.equals(selectedColor, ignoreCase = true) }
            .ifEmpty { item.varians }

        binding.containerDetailSizes.removeAllViews()
        sizeButtons.clear()

        val minSize = FormatUtils.dp(this, 48)
        val padH = FormatUtils.dp(this, 14)

        variants.forEach { variant ->
            val outOfStock = variant.jumlahStok <= 0
            val btn = TextView(this).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    minSize
                )
                minWidth = minSize
                setPadding(padH, 0, padH, 0)
                gravity = Gravity.CENTER
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                tag = variant.idVarian
                text = if (outOfStock) "${variant.ukuran} (Habis)" else variant.ukuran
                if (outOfStock) {
                    paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    alpha = 0.55f
                    isEnabled = false
                    isClickable = false
                    setBackgroundResource(R.drawable.bg_chip_inactive)
                    backgroundTintList = null
                    setTextColor(ContextCompat.getColor(this@ProductDetailActivity, R.color.text_hint_on_light))
                } else {
                    alpha = 1f
                    isEnabled = true
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { selectVariant(variant) }
                }
            }
            sizeButtons.add(btn)
            binding.containerDetailSizes.addView(btn)
        }

        val currentValid = variants.firstOrNull { it.idVarian == selectedVariant?.idVarian && it.jumlahStok > 0 }
            ?: variants.firstOrNull { it.jumlahStok > 0 }
            ?: variants.firstOrNull()

        if (currentValid != null) {
            selectVariant(currentValid)
        } else {
            selectedVariant = null
            binding.tvRemainingStock.text = "Belum ada varian stok"
            binding.tvQtyValue.text = "0"
            binding.btnKeepProduct.isEnabled = false
        }
    }

    private fun selectVariant(variant: VarianProduk) {
        selectedVariant = variant
        val maxStock = variant.jumlahStok
        selectedQty = if (maxStock > 0) selectedQty.coerceIn(1, maxStock) else 0
        binding.tvQtyValue.text = selectedQty.toString()
        val displayColor = ColorPaletteHelper.displayColorName(variant.warna)
        binding.tvRemainingStock.text = if (maxStock > 0) {
            "Tersisa $maxStock pcs ($displayColor · ${variant.ukuran})"
        } else {
            "Stok habis ($displayColor · ${variant.ukuran})"
        }
        binding.btnKeepProduct.isEnabled = maxStock > 0
        binding.btnKeepProduct.alpha = if (maxStock > 0) 1f else 0.5f

        val darkColor = ContextCompat.getColor(this, R.color.primary_dark)
        val onDark = ContextCompat.getColor(this, R.color.text_on_dark)
        val primaryText = ContextCompat.getColor(this, R.color.text_primary)

        sizeButtons.forEach { btn ->
            if (!btn.isEnabled) return@forEach
            val isSelected = btn.tag == variant.idVarian
            if (isSelected) {
                btn.setBackgroundResource(R.drawable.bg_pill_badge)
                btn.backgroundTintList = ColorStateList.valueOf(darkColor)
                btn.setTextColor(onDark)
            } else {
                btn.setBackgroundResource(R.drawable.bg_chip_inactive)
                btn.backgroundTintList = null
                btn.setTextColor(primaryText)
            }
        }
    }

    private fun setupClickListeners() {
        binding.btnBackDetail.setOnClickListener { finish() }

        binding.ivDetailProductPhoto.setOnClickListener {
            val photoPath = product?.pathFoto
            if (!photoPath.isNullOrBlank()) {
                showFullPhotoDialog(photoPath)
            }
        }

        binding.btnMinusQty.setOnClickListener {
            if (selectedQty > 1) {
                selectedQty--
                binding.tvQtyValue.text = selectedQty.toString()
            }
        }

        binding.btnPlusQty.setOnClickListener {
            val maxStock = selectedVariant?.jumlahStok ?: 0
            if (selectedQty < maxStock) {
                selectedQty++
                binding.tvQtyValue.text = selectedQty.toString()
            } else {
                Toast.makeText(this, "Maksimal sesuai stok tersedia ($maxStock pcs).", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnEditProduct.setOnClickListener {
            val intent = Intent(this, AddEditProductActivity::class.java)
            intent.putExtra("IS_EDIT", true)
            intent.putExtra(AddEditProductActivity.EXTRA_PRODUCT_ID, productId)
            startActivity(intent)
        }

        binding.btnKeepProduct.setOnClickListener {
            val variant = selectedVariant
            val item = product
            if (variant == null || item == null || variant.jumlahStok <= 0 || selectedQty <= 0) {
                Toast.makeText(this, "Stok varian tidak tersedia.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(this, RecordOrderActivity::class.java)
            intent.putExtra("PRODUCT_NAME", "${item.namaProduk} (${variant.warna}, ${variant.ukuran})")
            intent.putExtra(RecordOrderActivity.EXTRA_PREFILL_VARIANT_ID, variant.idVarian)
            intent.putExtra(RecordOrderActivity.EXTRA_PREFILL_QTY, selectedQty)
            startActivity(intent)
        }
    }

    private fun switchColor(color: String) {
        val current = product ?: return
        selectedColor = color
        val colors = current.varians.map { it.warna }.distinct()
        bindColorSwatches(colors)
        bindSizesForSelectedColor(current)
    }

    private fun showFullPhotoDialog(photoPath: String) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val container = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#E6000000"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { dialog.dismiss() }
        }
        val fullImage = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Pratinjau foto produk penuh"
        }
        container.addView(fullImage)
        dialog.setContentView(container)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        dialog.show()
        ProductImageLoader.loadInto(
            imageView = fullImage,
            rawPath = photoPath,
            placeholderView = null,
            centerCrop = false
        )
    }

    companion object {
        const val EXTRA_PRODUCT_ID = "PRODUCT_ID"
    }
}
