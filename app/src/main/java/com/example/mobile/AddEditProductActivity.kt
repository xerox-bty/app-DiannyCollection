package com.example.mobile

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.mobile.data.model.VariantStockInput
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.databinding.ActivityAddEditProductBinding
import com.example.mobile.databinding.DialogColorVariantConfigBinding
import com.example.mobile.databinding.DialogHsvColorPickerBinding
import com.example.mobile.util.ColorOption
import com.example.mobile.util.ColorPaletteHelper
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.KeyboardVisibilityHelper
import com.example.mobile.util.ProductImageLoader
import com.example.mobile.util.ProductPhotoUploader
import java.util.concurrent.Executors
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

class AddEditProductActivity : BaseActivity() {

    private lateinit var binding: ActivityAddEditProductBinding
    private val productRepo: ProductRepository = LocalProductRepository.getInstance()
    private var editProductId: Long? = null
    private var selectedCategory: String = "Kebaya"
    private var isCustomCategorySelected: Boolean = false
    private var selectedPhotoUri: String? = null
    private var isNewGalleryPhotoPicked: Boolean = false
    private var isSavingInProgress: Boolean = false
    private val uploadExecutor = Executors.newSingleThreadExecutor()

    private val colorVariants = mutableListOf<ColorVariantConfig>()

    private lateinit var colorSuggestionAdapter: ColorSuggestionAdapter
    private lateinit var colorVariantCardAdapter: ColorVariantCardAdapter

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            selectedPhotoUri = uri.toString()
            isNewGalleryPhotoPicked = true
            updatePhotoPreview(selectedPhotoUri)
            Toast.makeText(this, "Foto produk dipilih.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddEditProductBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupColorSuggestionsRecycler()
        setupColorVariantCardsRecycler()

        val isEdit = intent.getBooleanExtra("IS_EDIT", false)
        val incomingId = intent.getLongExtra(EXTRA_PRODUCT_ID, -1L)

        if (isEdit && incomingId > 0L) {
            editProductId = incomingId
            binding.tvTitleAddProduct.text = "Ubah Produk"
            loadProductForEdit(incomingId)
        } else {
            binding.tvTitleAddProduct.text = "Tambah Produk"
            binding.tvSelectedCategory.text = selectedCategory
            binding.etLowStockLimit.setText("3")
            refreshColorCardsUI()
        }

        setupColorKeywordWatcher()
        setupClickListeners()
        setupKeyboardAndAutoScroll()
    }

    private fun setupKeyboardAndAutoScroll() {
        val scrollRoot = binding.root
        attachKeyboardNavbarHider(
            rootView = scrollRoot,
            bottomNavView = null,
            scrollContentToPad = scrollRoot.getChildAt(0)
        )
        KeyboardVisibilityHelper.markKeepKeyboardOnTap(binding.rvColorSuggestions)
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(scrollRoot, binding.etProductName, topOffsetDp = 64)
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(scrollRoot, binding.etProductSku, topOffsetDp = 64)
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(scrollRoot, binding.etCustomCategory, topOffsetDp = 64)
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(scrollRoot, binding.etProductPrice, topOffsetDp = 64)
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(scrollRoot, binding.etLowStockLimit, topOffsetDp = 64)
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(scrollRoot, binding.etColorKeyword, topOffsetDp = 64)
    }

    private fun setupColorSuggestionsRecycler() {
        colorSuggestionAdapter = ColorSuggestionAdapter { option ->
            binding.etColorKeyword.setText("")
            binding.rvColorSuggestions.visibility = View.GONE
            openColorVariantConfigSheet(
                displayName = option.name,
                hex = option.hex,
                storageValue = ColorPaletteHelper.formatForStorage(option.name, option.hex)
            )
        }
        binding.rvColorSuggestions.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvColorSuggestions.adapter = colorSuggestionAdapter
    }

    private fun setupColorVariantCardsRecycler() {
        colorVariantCardAdapter = ColorVariantCardAdapter(
            onEdit = { config ->
                openColorVariantConfigSheet(
                    displayName = config.displayName,
                    hex = config.hex,
                    storageValue = config.storageValue
                )
            },
            onDelete = { index ->
                if (index in colorVariants.indices) {
                    val removed = colorVariants.removeAt(index)
                    refreshColorCardsUI()
                    Toast.makeText(this, "Varian warna ${removed.displayName} dihapus.", Toast.LENGTH_SHORT).show()
                }
            }
        )
        binding.rvColorVariantCards.layoutManager = LinearLayoutManager(this)
        binding.rvColorVariantCards.adapter = colorVariantCardAdapter
    }

    private fun setupColorKeywordWatcher() {
        binding.etColorKeyword.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim().orEmpty()
                if (query.isEmpty()) {
                    binding.rvColorSuggestions.visibility = View.GONE
                    return
                }
                val suggestions = ColorPaletteHelper.searchSuggestions(query)
                if (suggestions.isNotEmpty()) {
                    colorSuggestionAdapter.submitList(suggestions)
                    binding.rvColorSuggestions.visibility = View.VISIBLE
                } else {
                    binding.rvColorSuggestions.visibility = View.GONE
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun loadProductForEdit(productId: Long) {
        val existing = productRepo.getProductWithVariantsById(productId) ?: return
        binding.etProductName.setText(existing.namaProduk)
        binding.etProductSku.setText(existing.kodeProduk)
        selectedCategory = existing.namaKategori
        isCustomCategorySelected = false
        binding.tilCustomCategory.visibility = View.GONE
        binding.tvSelectedCategory.text = selectedCategory
        binding.etProductPrice.setText(existing.harga.toString())
        binding.etLowStockLimit.setText(existing.batasStokMenipis.toString())
        selectedPhotoUri = existing.pathFoto
        isNewGalleryPhotoPicked = false
        updatePhotoPreview(selectedPhotoUri)

        colorVariants.clear()
        val groupedByColor = LinkedHashMap<String, MutableList<Pair<String, Int>>>()
        val rawColorKeyMap = LinkedHashMap<String, String>()

        existing.varians.forEach { variant ->
            val key = variant.warna.trim().lowercase()
            if (!rawColorKeyMap.containsKey(key)) {
                rawColorKeyMap[key] = variant.warna
            }
            groupedByColor.getOrPut(key) { mutableListOf() }
                .add(variant.ukuran to variant.jumlahStok)
        }

        groupedByColor.forEach { (key, sizePairs) ->
            val rawColor = rawColorKeyMap.getValue(key)
            val (parsedName, parsedHex) = ColorPaletteHelper.parseStoredColor(rawColor)
            val sizeMap = LinkedHashMap<String, Int>()
            sizePairs.forEach { (sz, qty) -> sizeMap[sz] = qty }
            colorVariants.add(
                ColorVariantConfig(
                    displayName = parsedName,
                    hex = parsedHex,
                    storageValue = rawColor,
                    sizeStocks = sizeMap
                )
            )
        }

        refreshColorCardsUI()
    }

    private fun setupClickListeners() {
        binding.btnBackAddProduct.setOnClickListener { finish() }
        binding.btnCancelProduct.setOnClickListener { finish() }

        binding.boxUploadPhoto.setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        binding.spinnerCategoryBox.setOnClickListener {
            showCategoryPickerDialog()
        }

        binding.formSwatchMaroon.setOnClickListener {
            openColorVariantConfigSheet("Marun", "#880E4F", ColorPaletteHelper.formatForStorage("Marun", "#880E4F"))
        }

        binding.formSwatchBlack.setOnClickListener {
            openColorVariantConfigSheet("Hitam", "#121212", ColorPaletteHelper.formatForStorage("Hitam", "#121212"))
        }

        binding.formSwatchWhite.setOnClickListener {
            openColorVariantConfigSheet("Putih", "#F8F9FA", ColorPaletteHelper.formatForStorage("Putih", "#F8F9FA"))
        }

        binding.formSwatchCream.setOnClickListener {
            openColorVariantConfigSheet("Krem", "#E8D5B7", ColorPaletteHelper.formatForStorage("Krem", "#E8D5B7"))
        }

        binding.btnAddColorSwatch.setOnClickListener {
            showHsvColorPickerSheet()
        }

        binding.btnOpenHsvColorPicker.setOnClickListener {
            showHsvColorPickerSheet()
        }

        binding.btnAddTypedColor.setOnClickListener {
            val raw = binding.etColorKeyword.text?.toString()?.trim().orEmpty()
            if (raw.isEmpty()) {
                Toast.makeText(this, "Ketik nama warna terlebih dahulu.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val displayName = ColorPaletteHelper.displayColorName(raw)
            val hex = ColorPaletteHelper.resolveHex(raw)
            binding.etColorKeyword.setText("")
            binding.rvColorSuggestions.visibility = View.GONE
            openColorVariantConfigSheet(
                displayName = displayName,
                hex = hex,
                storageValue = ColorPaletteHelper.formatForStorage(displayName, hex)
            )
        }

        binding.btnSaveProduct.setOnClickListener {
            validateAndSave()
        }
    }

    private fun findExistingColorIndex(displayName: String, hex: String, storageValue: String): Int {
        return colorVariants.indexOfFirst { existing ->
            existing.storageValue.equals(storageValue, ignoreCase = true) ||
                (existing.displayName.equals(displayName, ignoreCase = true) &&
                    existing.hex.equals(hex, ignoreCase = true))
        }
    }

    private fun openColorVariantConfigSheet(displayName: String, hex: String, storageValue: String) {
        val existingIdx = findExistingColorIndex(displayName, hex, storageValue)
        val existingConfig = if (existingIdx >= 0) colorVariants[existingIdx] else null

        val effectiveStorageValue = existingConfig?.storageValue ?: storageValue
        val effectiveHex = existingConfig?.hex ?: hex
        val effectiveName = existingConfig?.displayName ?: displayName

        val dialog = BottomSheetDialog(this)
        val sheetBinding = DialogColorVariantConfigBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val strokeColor = ContextCompat.getColor(this, R.color.divider_stroke)
        val primaryDark = ContextCompat.getColor(this, R.color.primary_dark)

        sheetBinding.tvSheetColorTitle.text = "Atur Ukuran & Stok: $effectiveName"
        sheetBinding.tvSheetColorHex.text = effectiveHex
        sheetBinding.viewSheetColorDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ColorPaletteHelper.resolveColorInt(effectiveHex))
            setStroke(FormatUtils.dp(this@AddEditProductActivity, 1), strokeColor)
        }

        val sheetSizes = linkedSetOf("S", "M", "L", "XL")
        val activeSizes = linkedSetOf<String>()
        val stockBySize = linkedMapOf<String, Int>()

        if (existingConfig != null) {
            existingConfig.sizeStocks.forEach { (sz, qty) ->
                sheetSizes.add(sz)
                activeSizes.add(sz)
                stockBySize[sz] = qty
            }
        }

        fun updateSheetSummary() {
            val total = activeSizes.sumOf { stockBySize[it] ?: 0 }
            sheetBinding.tvSheetTotalStock.text = "${activeSizes.size} ukuran dipilih · Total: $total pcs"
        }

        fun renderSheetSizeRows() {
            sheetBinding.containerSheetSizeRows.removeAllViews()
            sheetSizes.forEach { size ->
                val rowView = LayoutInflater.from(this)
                    .inflate(R.layout.item_sheet_size_stock, sheetBinding.containerSheetSizeRows, false)
                val card = rowView.findViewById<MaterialCardView>(R.id.cardSheetSizeRow)
                val cb = rowView.findViewById<CheckBox>(R.id.cbSheetSizeActive)
                val tvLabel = rowView.findViewById<TextView>(R.id.tvSheetSizeLabel)
                val etStock = rowView.findViewById<EditText>(R.id.etSheetSizeStock)

                tvLabel.text = size
                val isChecked = activeSizes.contains(size)
                cb.isChecked = isChecked
                val initialQty = stockBySize[size] ?: 0
                etStock.setText(if (isChecked || initialQty > 0) initialQty.toString() else "")

                fun syncRowVisual(checked: Boolean) {
                    card.strokeColor = if (checked) primaryDark else strokeColor
                    etStock.alpha = if (checked) 1f else 0.65f
                }
                syncRowVisual(isChecked)

                cb.setOnCheckedChangeListener { _, nowChecked ->
                    if (nowChecked) {
                        activeSizes.add(size)
                        if (!stockBySize.containsKey(size)) {
                            stockBySize[size] = etStock.text?.toString()?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                        }
                    } else {
                        activeSizes.remove(size)
                    }
                    syncRowVisual(nowChecked)
                    updateSheetSummary()
                }

                rowView.setOnClickListener {
                    cb.isChecked = !cb.isChecked
                }

                etStock.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                        val raw = s?.toString()?.trim().orEmpty()
                        val parsed = raw.toIntOrNull()?.coerceAtLeast(0) ?: 0
                        stockBySize[size] = parsed
                        if (raw.isNotEmpty() && !cb.isChecked) {
                            cb.isChecked = true
                        } else {
                            updateSheetSummary()
                        }
                    }
                    override fun afterTextChanged(s: Editable?) {}
                })

                sheetBinding.containerSheetSizeRows.addView(rowView)
            }
            updateSheetSummary()
        }

        renderSheetSizeRows()

        sheetBinding.btnCloseColorConfigSheet.setOnClickListener { dialog.dismiss() }

        sheetBinding.btnAddOtherSizeInSheet.setOnClickListener {
            showAddCustomSizeForColorDialog { newSize ->
                val existingSize = sheetSizes.firstOrNull { it.equals(newSize, ignoreCase = true) }
                val finalSize = existingSize ?: newSize
                sheetSizes.add(finalSize)
                activeSizes.add(finalSize)
                if (!stockBySize.containsKey(finalSize)) {
                    stockBySize[finalSize] = 0
                }
                renderSheetSizeRows()
            }
        }

        sheetBinding.btnSaveColorVariant.setOnClickListener {
            if (activeSizes.isEmpty()) {
                Toast.makeText(this, "Pilih minimal 1 ukuran untuk warna $effectiveName.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val savedSizeStocks = LinkedHashMap<String, Int>()
            sheetSizes.filter { activeSizes.contains(it) }.forEach { sz ->
                savedSizeStocks[sz] = (stockBySize[sz] ?: 0).coerceAtLeast(0)
            }

            val updatedConfig = ColorVariantConfig(
                displayName = effectiveName,
                hex = effectiveHex,
                storageValue = effectiveStorageValue,
                sizeStocks = savedSizeStocks
            )

            if (existingIdx >= 0) {
                colorVariants[existingIdx] = updatedConfig
            } else {
                colorVariants.add(updatedConfig)
            }

            refreshColorCardsUI()
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showAddCustomSizeForColorDialog(onAdded: (String) -> Unit) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = FormatUtils.dp(this@AddEditProductActivity, 20)
            setPadding(pad, FormatUtils.dp(this@AddEditProductActivity, 12), pad, 0)
        }

        val til = TextInputLayout(this).apply {
            hint = "Masukkan ukuran kustom (XXL, All Size, 38, dll)"
        }
        val etSize = TextInputEditText(til.context).apply {
            maxLines = 1
        }
        til.addView(etSize)
        container.addView(til)

        val quickLabel = TextView(this).apply {
            text = "Saran cepat:"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@AddEditProductActivity, R.color.text_secondary))
            setPadding(0, FormatUtils.dp(this@AddEditProductActivity, 12), 0, FormatUtils.dp(this@AddEditProductActivity, 6))
        }
        container.addView(quickLabel)

        val quickGroup = ChipGroup(this).apply {
            chipSpacingHorizontal = FormatUtils.dp(this@AddEditProductActivity, 8)
            chipSpacingVertical = FormatUtils.dp(this@AddEditProductActivity, 8)
        }
        val quickSuggestions = listOf("XXL", "XXXL", "All Size", "37", "38", "39", "40")
        quickSuggestions.forEach { preset ->
            val pill = TextView(this).apply {
                text = preset
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@AddEditProductActivity, R.color.text_primary))
                setBackgroundResource(R.drawable.bg_chip_inactive)
                setPadding(
                    FormatUtils.dp(this@AddEditProductActivity, 12),
                    FormatUtils.dp(this@AddEditProductActivity, 8),
                    FormatUtils.dp(this@AddEditProductActivity, 12),
                    FormatUtils.dp(this@AddEditProductActivity, 8)
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    etSize.setText(preset)
                    etSize.setSelection(preset.length)
                }
            }
            quickGroup.addView(pill)
        }
        container.addView(quickGroup)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Tambah Ukuran Lainnya")
            .setView(container)
            .setPositiveButton("Tambahkan", null)
            .setNegativeButton("Batal", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val raw = etSize.text?.toString()?.trim().orEmpty()
                if (raw.isEmpty()) {
                    til.error = "Ukuran tidak boleh kosong."
                    return@setOnClickListener
                }
                onAdded(raw)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun refreshColorCardsUI() {
        colorVariantCardAdapter.submitList(colorVariants.toList())
        binding.cardEmptyColorVariants.visibility = if (colorVariants.isEmpty()) View.VISIBLE else View.GONE

        val totalColors = colorVariants.size
        val totalSizeVariants = colorVariants.sumOf { it.sizeStocks.size }
        val grandTotalStock = colorVariants.sumOf { it.totalStock }

        binding.tvProductVariantsMeta.text = "$totalColors warna · $totalSizeVariants varian ukuran"
        binding.tvProductTotalStockBadge.text = "$grandTotalStock pcs"
        binding.tvLabelColorCards.text = "Daftar Varian Warna ($totalColors)"

        binding.formSwatchMaroon.alpha =
            if (colorVariants.any { it.displayName.equals("Marun", ignoreCase = true) }) 1f else 0.5f
        binding.formSwatchBlack.alpha =
            if (colorVariants.any { it.displayName.equals("Hitam", ignoreCase = true) }) 1f else 0.5f
        binding.formSwatchWhite.alpha =
            if (colorVariants.any { it.displayName.equals("Putih", ignoreCase = true) }) 1f else 0.6f
        binding.formSwatchCream.alpha =
            if (colorVariants.any { it.displayName.equals("Krem", ignoreCase = true) }) 1f else 0.5f
    }

    private fun showCategoryPickerDialog() {
        val existingCategories = productRepo.getCategories().map { it.namaKategori }
        val options = (existingCategories + CUSTOM_CATEGORY_LABEL).toTypedArray()
        val checked = if (isCustomCategorySelected) {
            options.lastIndex
        } else {
            existingCategories.indexOfFirst { it.equals(selectedCategory, ignoreCase = true) }.coerceAtLeast(0)
        }

        AlertDialog.Builder(this)
            .setTitle("Pilih Kategori Produk")
            .setSingleChoiceItems(options, checked) { dialog, which ->
                if (which == options.lastIndex) {
                    isCustomCategorySelected = true
                    binding.tvSelectedCategory.text = CUSTOM_CATEGORY_LABEL
                    binding.tilCustomCategory.visibility = View.VISIBLE
                    binding.tilCustomCategory.error = null
                    binding.etCustomCategory.requestFocus()
                } else {
                    isCustomCategorySelected = false
                    selectedCategory = options[which]
                    binding.tvSelectedCategory.text = selectedCategory
                    binding.tilCustomCategory.visibility = View.GONE
                    binding.tilCustomCategory.error = null
                }
                dialog.dismiss()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showHsvColorPickerSheet() {
        val dialog = BottomSheetDialog(this)
        val sheetBinding = DialogHsvColorPickerBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val baseColor = colorVariants.lastOrNull()
        val initialColorInt = ColorPaletteHelper.resolveColorInt(baseColor?.hex ?: "#880E4F")
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColorInt, hsv)

        var currentHue = hsv[0]
        var currentSat = hsv[1]
        var currentVal = hsv[2]
        var isUpdatingHexField = false
        var isNameEditedManually = false

        val strokeColor = ContextCompat.getColor(this, R.color.divider_stroke)

        fun updatePickerPreview(updateHexField: Boolean, suggestName: Boolean) {
            val pickedInt = Color.HSVToColor(floatArrayOf(currentHue, currentSat, currentVal))
            val hex = ColorPaletteHelper.toHexString(pickedInt)
            sheetBinding.viewPickerColorPreview.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(pickedInt)
                setStroke(FormatUtils.dp(this@AddEditProductActivity, 2), strokeColor)
            }
            if (updateHexField) {
                isUpdatingHexField = true
                sheetBinding.etPickerHexCode.setText(hex)
                sheetBinding.etPickerHexCode.setSelection(hex.length)
                isUpdatingHexField = false
            }
            if (suggestName && !isNameEditedManually) {
                sheetBinding.etPickerColorName.setText(ColorPaletteHelper.findNearestColorName(pickedInt))
            }
        }

        sheetBinding.hsvHueSlider.setHue(currentHue)
        sheetBinding.hsvSatValView.setHue(currentHue)
        sheetBinding.hsvSatValView.setSatVal(currentSat, currentVal)
        sheetBinding.etPickerColorName.setText(ColorPaletteHelper.findNearestColorName(initialColorInt))
        sheetBinding.btnApplyHsvColor.text = "Lanjut Atur Ukuran & Stok"
        updatePickerPreview(updateHexField = true, suggestName = false)

        sheetBinding.hsvHueSlider.onHueChanged = { newHue ->
            currentHue = newHue
            sheetBinding.hsvSatValView.setHue(newHue)
            updatePickerPreview(updateHexField = true, suggestName = true)
        }

        sheetBinding.hsvSatValView.onSatValChanged = { newSat, newVal ->
            currentSat = newSat
            currentVal = newVal
            updatePickerPreview(updateHexField = true, suggestName = true)
        }

        sheetBinding.etPickerColorName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (sheetBinding.etPickerColorName.hasFocus()) {
                    isNameEditedManually = true
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        sheetBinding.etPickerHexCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (isUpdatingHexField) return
                val raw = s?.toString()?.trim().orEmpty()
                if (Regex("^#[0-9A-Fa-f]{6}$").matches(raw)) {
                    val parsed = Color.parseColor(raw)
                    val parsedHsv = FloatArray(3)
                    Color.colorToHSV(parsed, parsedHsv)
                    currentHue = parsedHsv[0]
                    currentSat = parsedHsv[1]
                    currentVal = parsedHsv[2]
                    sheetBinding.hsvHueSlider.setHue(currentHue)
                    sheetBinding.hsvSatValView.setHue(currentHue)
                    sheetBinding.hsvSatValView.setSatVal(currentSat, currentVal)
                    updatePickerPreview(updateHexField = false, suggestName = true)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        sheetBinding.btnCloseColorPicker.setOnClickListener { dialog.dismiss() }

        sheetBinding.btnApplyHsvColor.setOnClickListener {
            val pickedInt = Color.HSVToColor(floatArrayOf(currentHue, currentSat, currentVal))
            val hex = ColorPaletteHelper.toHexString(pickedInt)
            val customName = sheetBinding.etPickerColorName.text?.toString()?.trim().orEmpty()
                .ifEmpty { ColorPaletteHelper.findNearestColorName(pickedInt) }
            dialog.dismiss()
            openColorVariantConfigSheet(
                displayName = customName,
                hex = hex,
                storageValue = ColorPaletteHelper.formatForStorage(customName, hex)
            )
        }

        dialog.show()
    }

    private fun validateAndSave() {
        val name = binding.etProductName.text?.toString()?.trim().orEmpty()
        val sku = binding.etProductSku.text?.toString()?.trim().orEmpty()
        val priceRaw = binding.etProductPrice.text?.toString()?.trim().orEmpty()
        val limitRaw = binding.etLowStockLimit.text?.toString()?.trim().orEmpty()

        val price = priceRaw.toLongOrNull()
        val lowLimit = if (limitRaw.isEmpty()) 3 else limitRaw.toIntOrNull()

        var isValid = true

        if (name.isEmpty()) {
            binding.tvErrorName.text = "Nama produk wajib diisi."
            binding.tvErrorName.visibility = View.VISIBLE
            isValid = false
        } else {
            binding.tvErrorName.visibility = View.GONE
        }

        val finalCategory = if (isCustomCategorySelected) {
            val customCat = binding.etCustomCategory.text?.toString()?.trim().orEmpty()
            if (customCat.isEmpty()) {
                binding.tilCustomCategory.error = "Nama kategori baru wajib diisi."
                isValid = false
            } else {
                binding.tilCustomCategory.error = null
            }
            customCat
        } else {
            selectedCategory
        }

        if (price == null || price < 0L) {
            binding.tvErrorPrice.text = "Harga harus berupa angka valid (≥ 0)."
            binding.tvErrorPrice.visibility = View.VISIBLE
            isValid = false
        } else if (lowLimit == null || lowLimit < 0) {
            binding.tvErrorPrice.text = "Batas stok menipis tidak boleh negatif."
            binding.tvErrorPrice.visibility = View.VISIBLE
            isValid = false
        } else {
            binding.tvErrorPrice.visibility = View.GONE
        }

        if (!isValid) return

        val variantInputs = colorVariants.flatMap { colorConfig ->
            colorConfig.sizeStocks.entries.map { (size, qty) ->
                VariantStockInput(
                    warna = colorConfig.storageValue,
                    ukuran = size,
                    jumlahStok = qty.coerceAtLeast(0)
                )
            }
        }

        if (variantInputs.isEmpty()) {
            Toast.makeText(this, "Tambahkan minimal 1 varian warna & ukuran terlebih dahulu.", Toast.LENGTH_LONG).show()
            return
        }

        if (isSavingInProgress) return

        val pendingPhoto = selectedPhotoUri
        if (isNewGalleryPhotoPicked && !pendingPhoto.isNullOrBlank()) {
            isSavingInProgress = true
            val originalBtnText = binding.btnSaveProduct.text
            binding.btnSaveProduct.isEnabled = false
            binding.btnSaveProduct.text = "Mengunggah foto..."

            uploadExecutor.execute {
                val outcome = ProductPhotoUploader.uploadGalleryPhoto(
                    context = applicationContext,
                    uriString = pendingPhoto,
                    skuHint = sku.ifEmpty { name }
                )
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    isSavingInProgress = false
                    binding.btnSaveProduct.isEnabled = true
                    binding.btnSaveProduct.text = originalBtnText
                    selectedPhotoUri = outcome.finalPath
                    isNewGalleryPhotoPicked = false
                    persistProductRecord(
                        sku = sku,
                        name = name,
                        finalCategory = finalCategory,
                        price = price!!,
                        lowLimit = lowLimit!!,
                        photoPath = outcome.finalPath,
                        variantInputs = variantInputs,
                        uploadWarning = if (outcome.uploadedToServer) null else outcome.warningMessage
                    )
                }
            }
        } else {
            persistProductRecord(
                sku = sku,
                name = name,
                finalCategory = finalCategory,
                price = price!!,
                lowLimit = lowLimit!!,
                photoPath = pendingPhoto,
                variantInputs = variantInputs,
                uploadWarning = null
            )
        }
    }

    private fun updatePhotoPreview(rawPath: String?) {
        ProductImageLoader.loadInto(
            imageView = binding.ivProductPhotoPreview,
            rawPath = rawPath,
            placeholderView = binding.layoutUploadPlaceholder,
            centerCrop = true
        ) { loaded ->
            binding.tvChangePhotoBadge.visibility = if (loaded) View.VISIBLE else View.GONE
        }
    }

    private fun persistProductRecord(
        sku: String,
        name: String,
        finalCategory: String,
        price: Long,
        lowLimit: Int,
        photoPath: String?,
        variantInputs: List<VariantStockInput>,
        uploadWarning: String?
    ) {
        val result = productRepo.saveProductWithVariantMatrix(
            productId = editProductId,
            sku = sku,
            name = name,
            categoryName = finalCategory,
            price = price,
            photoPath = photoPath,
            lowStockLimit = lowLimit,
            variants = variantInputs
        )

        result.onSuccess {
            val totalSaved = variantInputs.sumOf { it.jumlahStok }
            val baseMsg = if (editProductId != null) {
                "Produk diperbarui (${colorVariants.size} warna, total $totalSaved pcs)."
            } else {
                "Produk tersimpan (${colorVariants.size} warna, total $totalSaved pcs)."
            }
            val msg = if (uploadWarning != null) {
                "$baseMsg Foto tersimpan lokal (server belum terjangkau)."
            } else {
                baseMsg
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            finish()
        }.onFailure { err ->
            binding.tvErrorPrice.text = err.message ?: "Gagal menyimpan produk."
            binding.tvErrorPrice.visibility = View.VISIBLE
        }
    }

    override fun onDestroy() {
        uploadExecutor.shutdownNow()
        super.onDestroy()
    }

    private data class ColorVariantConfig(
        val displayName: String,
        val hex: String,
        val storageValue: String,
        val sizeStocks: LinkedHashMap<String, Int>
    ) {
        val totalStock: Int get() = sizeStocks.values.sum()
        val summaryLine: String
            get() = sizeStocks.entries.joinToString(", ") { "${it.key} (${it.value})" }
    }

    private class ColorSuggestionAdapter(
        private val onSelected: (ColorOption) -> Unit
    ) : RecyclerView.Adapter<ColorSuggestionAdapter.ViewHolder>() {

        private val items = mutableListOf<ColorOption>()

        fun submitList(newItems: List<ColorOption>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_color_suggestion, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            val strokeColor = ContextCompat.getColor(holder.itemView.context, R.color.divider_stroke)
            holder.dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(item.colorInt)
                setStroke(FormatUtils.dp(holder.itemView.context, 1), strokeColor)
            }
            holder.tvName.text = item.name
            holder.tvHex.text = item.hex
            holder.itemView.setOnClickListener { onSelected(item) }
        }

        override fun getItemCount(): Int = items.size

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val dot: View = itemView.findViewById(R.id.viewColorSuggestionDot)
            val tvName: TextView = itemView.findViewById(R.id.tvColorSuggestionName)
            val tvHex: TextView = itemView.findViewById(R.id.tvColorSuggestionHex)
        }
    }

    private class ColorVariantCardAdapter(
        private val onEdit: (ColorVariantConfig) -> Unit,
        private val onDelete: (Int) -> Unit
    ) : RecyclerView.Adapter<ColorVariantCardAdapter.ViewHolder>() {

        private val items = mutableListOf<ColorVariantConfig>()

        fun submitList(newItems: List<ColorVariantConfig>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_color_variant_card, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            val ctx = holder.itemView.context
            val strokeColor = ContextCompat.getColor(ctx, R.color.divider_stroke)

            holder.dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ColorPaletteHelper.resolveColorInt(item.hex))
                setStroke(FormatUtils.dp(ctx, 1), strokeColor)
            }
            holder.tvName.text = item.displayName
            holder.tvHex.text = item.hex
            holder.tvSizesSummary.text = item.summaryLine
            holder.tvColorTotal.text = "Total: ${item.totalStock} pcs"
            holder.btnEdit.setOnClickListener { onEdit(item) }
            holder.btnDelete.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onDelete(pos)
            }
        }

        override fun getItemCount(): Int = items.size

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val dot: View = itemView.findViewById(R.id.viewCardColorDot)
            val tvName: TextView = itemView.findViewById(R.id.tvCardColorName)
            val tvHex: TextView = itemView.findViewById(R.id.tvCardColorHex)
            val tvSizesSummary: TextView = itemView.findViewById(R.id.tvCardSizesSummary)
            val tvColorTotal: TextView = itemView.findViewById(R.id.tvCardColorTotal)
            val btnEdit: TextView = itemView.findViewById(R.id.btnEditColorCard)
            val btnDelete: TextView = itemView.findViewById(R.id.btnDeleteColorCard)
        }
    }

    companion object {
        const val EXTRA_PRODUCT_ID = "PRODUCT_ID"
        private const val CUSTOM_CATEGORY_LABEL = "Kategori Lainnya..."
    }
}
