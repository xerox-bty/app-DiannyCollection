package com.example.mobile

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Filter
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.mobile.data.model.ItemPesananModel
import com.example.mobile.data.model.Pelanggan
import com.example.mobile.data.model.VarianStokDetail
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.DialogCustomerPickerBinding
import com.example.mobile.databinding.FragmentRecordOrderBinding
import com.example.mobile.util.ColorPaletteHelper
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.PhoneWhatsAppUtils
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView

class RecordOrderActivity : AppCompatActivity() {

    private lateinit var binding: FragmentRecordOrderBinding
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private val stockRepo: StockRepository = LocalStockRepository.getInstance()

    private val keptItems = mutableListOf<ItemPesananModel>()
    private var activeDraftId: Long? = null
    private var selectedExpedition: String? = "J&T Express (Reguler)"
    private var selectedAddress: String? = null
    private var selectedPaymentMethod: String? = "Belum dipilih"
    private var isOrderFinalized: Boolean = false
    private var isWaMessageManuallyEdited: Boolean = false
    private var isUpdatingWaPreviewProgrammatically: Boolean = false

    private var inlineProductGroups: List<ProductGroup> = emptyList()
    private var inlineSelectedProduct: ProductGroup? = null
    private var inlineSelectedColor: String? = null
    private var inlineSelectedVariant: VarianStokDetail? = null
    private var isUpdatingInlineProductField: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = FragmentRecordOrderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupAdminNav(this, R.id.navRecord)

        setupBuyerAutocomplete()
        setupInlineProductPicker()
        loadInitialState()
        setupValidation()
        setupClickListeners()
        binding.tvShippingSummary.text = buildShippingSummaryText()
        renderKeptItems()
        updateWaPreview(force = true)
    }

    override fun onResume() {
        super.onResume()
        setupBuyerAutocomplete()
        refreshInlineProductCatalog()
    }

    override fun onPause() {
        super.onPause()
        if (!isOrderFinalized) {
            autoSaveDraftIfNeeded()
        }
    }

    private fun setupBuyerAutocomplete() {
        val customers = orderRepo.getAllCustomers()
        val adapter = CustomerAutocompleteAdapter(this, customers)
        binding.etRecordBuyerName.setAdapter(adapter)
        binding.etRecordBuyerName.setOnItemClickListener { parent, _, position, _ ->
            val selected = parent.getItemAtPosition(position) as? Pelanggan ?: return@setOnItemClickListener
            applySelectedCustomer(selected)
        }
    }

    private fun applySelectedCustomer(customer: Pelanggan) {
        binding.etRecordBuyerName.setText(customer.namaPelanggan, false)
        binding.etRecordBuyerName.setSelection(customer.namaPelanggan.length)
        binding.etRecordBuyerPhone.setText(customer.nomorWa)
        updatePhoneValidationUI(customer.nomorWa)
        updateWaPreview()
    }

    private fun setupInlineProductPicker() {
        refreshInlineProductCatalog()
        updateInlineConfirmState()

        binding.actvInlineProduct.setOnItemClickListener { parent, _, position, _ ->
            val selectedGroup = parent.getItemAtPosition(position) as? ProductGroup ?: return@setOnItemClickListener
            isUpdatingInlineProductField = true
            binding.actvInlineProduct.setText("${selectedGroup.namaProduk} (${selectedGroup.kodeProduk})", false)
            binding.actvInlineProduct.setSelection(binding.actvInlineProduct.text?.length ?: 0)
            isUpdatingInlineProductField = false
            binding.btnClearInlineProduct.visibility = View.VISIBLE
            renderInlineColorsFor(selectedGroup)
        }

        binding.actvInlineProduct.setOnClickListener {
            if (inlineProductGroups.isNotEmpty()) {
                binding.actvInlineProduct.showDropDown()
            }
        }

        binding.actvInlineProduct.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && inlineProductGroups.isNotEmpty()) {
                binding.actvInlineProduct.showDropDown()
            }
        }

        binding.actvInlineProduct.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val typed = s?.toString()?.trim().orEmpty()
                binding.btnClearInlineProduct.visibility = if (typed.isNotEmpty()) View.VISIBLE else View.GONE
                if (isUpdatingInlineProductField) return

                val current = inlineSelectedProduct
                if (current != null) {
                    val expectedLabel = "${current.namaProduk} (${current.kodeProduk})"
                    if (!typed.equals(expectedLabel, ignoreCase = true) && !typed.equals(current.namaProduk, ignoreCase = true)) {
                        clearInlineVariantStepsOnly()
                    }
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.btnClearInlineProduct.setOnClickListener {
            resetInlineProductForm()
            binding.actvInlineProduct.requestFocus()
        }

        binding.btnInlineAddToOrder.setOnClickListener {
            val variant = inlineSelectedVariant ?: return@setOnClickListener
            val rawLivePrice = binding.etInlineLivePrice.text?.toString()?.trim().orEmpty()
            val customUnitPrice = if (rawLivePrice.isNotEmpty()) {
                val parsed = rawLivePrice.toLongOrNull()
                if (parsed == null || parsed < 0L) {
                    Toast.makeText(this, "Harga khusus harus berupa angka valid (≥ 0).", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                parsed
            } else {
                variant.harga
            }
            val added = addOrIncrementVariant(variant, customUnitPrice)
            if (added) {
                resetInlineProductForm()
            }
        }

        binding.etInlineLivePrice.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateInlineConfirmState()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun refreshInlineProductCatalog() {
        val allVariants = stockRepo.getAllVariantStockDetails()
        inlineProductGroups = allVariants
            .groupBy { it.idProduk }
            .values
            .map { variants ->
                val first = variants.first()
                ProductGroup(
                    idProduk = first.idProduk,
                    kodeProduk = first.kodeProduk,
                    namaProduk = first.namaProduk,
                    namaKategori = first.namaKategori,
                    harga = first.harga,
                    variants = variants
                )
            }
            .sortedBy { it.namaProduk.lowercase() }

        val productAdapter = ProductSearchAdapter(this, inlineProductGroups)
        binding.actvInlineProduct.setAdapter(productAdapter)
    }

    private fun clearInlineVariantStepsOnly() {
        inlineSelectedProduct = null
        inlineSelectedColor = null
        inlineSelectedVariant = null
        binding.tvInlineProductInfo.visibility = View.GONE
        binding.sectionInlineColor.visibility = View.GONE
        binding.sectionInlineSize.visibility = View.GONE
        binding.sectionInlineLivePrice.visibility = View.GONE
        binding.etInlineLivePrice.setText("")
        binding.tvInlineLivePriceHint.visibility = View.GONE
        binding.chipGroupInlineColor.removeAllViews()
        binding.chipGroupInlineSize.removeAllViews()
        updateInlineConfirmState()
    }

    private fun resetInlineProductForm() {
        isUpdatingInlineProductField = true
        binding.actvInlineProduct.setText("", false)
        isUpdatingInlineProductField = false
        binding.btnClearInlineProduct.visibility = View.GONE
        clearInlineVariantStepsOnly()
    }

    private fun renderInlineColorsFor(group: ProductGroup) {
        inlineSelectedProduct = group
        inlineSelectedColor = null
        inlineSelectedVariant = null

        binding.tvInlineProductInfo.visibility = View.VISIBLE
        binding.tvInlineProductInfo.text =
            "${group.namaKategori} · ${group.kodeProduk} · ${FormatUtils.formatRupiah(group.harga)}"
        binding.sectionInlineColor.visibility = View.VISIBLE
        binding.sectionInlineSize.visibility = View.GONE
        binding.chipGroupInlineColor.removeAllViews()
        binding.chipGroupInlineSize.removeAllViews()

        val distinctColors = group.variants.map { it.warna }.distinct()
        val darkColor = ContextCompat.getColor(this, R.color.primary_dark)
        val onDark = ContextCompat.getColor(this, R.color.text_on_dark)
        val primaryText = ContextCompat.getColor(this, R.color.text_primary)
        val strokeColor = ContextCompat.getColor(this, R.color.divider_stroke)

        val colorPills = mutableListOf<Triple<LinearLayout, TextView, String>>()

        fun refreshColorHighlight() {
            colorPills.forEach { (pill, labelView, rawColor) ->
                val selected = inlineSelectedColor.equals(rawColor, ignoreCase = true)
                if (selected) {
                    pill.setBackgroundResource(R.drawable.bg_pill_badge)
                    pill.backgroundTintList = ColorStateList.valueOf(darkColor)
                    labelView.setTextColor(onDark)
                } else {
                    pill.setBackgroundResource(R.drawable.bg_chip_inactive)
                    pill.backgroundTintList = null
                    labelView.setTextColor(primaryText)
                }
            }
        }

        distinctColors.forEach { rawColor ->
            val colorStock = group.variants
                .filter { it.warna.equals(rawColor, ignoreCase = true) }
                .sumOf { it.jumlahStok }
            val colorName = ColorPaletteHelper.displayColorName(rawColor)
            val colorInt = ColorPaletteHelper.resolveColorInt(rawColor)

            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    FormatUtils.dp(this@RecordOrderActivity, 42)
                )
                setPadding(
                    FormatUtils.dp(this@RecordOrderActivity, 12),
                    0,
                    FormatUtils.dp(this@RecordOrderActivity, 14),
                    0
                )
                isClickable = true
                isFocusable = true
                alpha = if (colorStock > 0) 1f else 0.5f
            }

            val dotSize = FormatUtils.dp(this, 16)
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    marginEnd = FormatUtils.dp(this@RecordOrderActivity, 8)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colorInt)
                    setStroke(FormatUtils.dp(this@RecordOrderActivity, 1), strokeColor)
                }
            }

            val tvLabel = TextView(this).apply {
                text = if (colorStock > 0) "$colorName ($colorStock)" else "$colorName (Habis)"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
            }

            pill.addView(dot)
            pill.addView(tvLabel)
            pill.setOnClickListener {
                renderInlineSizesFor(group, rawColor)
                refreshColorHighlight()
            }

            colorPills.add(Triple(pill, tvLabel, rawColor))
            binding.chipGroupInlineColor.addView(pill)
        }

        if (distinctColors.size == 1) {
            renderInlineSizesFor(group, distinctColors.first())
        }
        refreshColorHighlight()
        updateInlineConfirmState()
    }

    private fun renderInlineSizesFor(group: ProductGroup, color: String) {
        inlineSelectedColor = color
        inlineSelectedVariant = null
        binding.sectionInlineSize.visibility = View.VISIBLE
        binding.chipGroupInlineSize.removeAllViews()

        val variantsForColor = group.variants.filter { it.warna.equals(color, ignoreCase = true) }
        val darkColor = ContextCompat.getColor(this, R.color.primary_dark)
        val onDark = ContextCompat.getColor(this, R.color.text_on_dark)
        val primaryText = ContextCompat.getColor(this, R.color.text_primary)
        val hintText = ContextCompat.getColor(this, R.color.text_hint_on_light)

        val sizeViews = mutableListOf<Pair<TextView, VarianStokDetail>>()

        fun refreshSizeHighlight() {
            sizeViews.forEach { (tv, variant) ->
                if (variant.jumlahStok <= 0) return@forEach
                val selected = inlineSelectedVariant?.idVarian == variant.idVarian
                if (selected) {
                    tv.setBackgroundResource(R.drawable.bg_pill_badge)
                    tv.backgroundTintList = ColorStateList.valueOf(darkColor)
                    tv.setTextColor(onDark)
                } else {
                    tv.setBackgroundResource(R.drawable.bg_chip_inactive)
                    tv.backgroundTintList = null
                    tv.setTextColor(primaryText)
                }
            }
            updateInlineConfirmState()
        }

        variantsForColor.forEach { variant ->
            val outOfStock = variant.jumlahStok <= 0
            val alreadyKept = keptItems.filter { it.idVarian == variant.idVarian }.sumOf { it.jumlah }
            val remainingAfterKeep = (variant.jumlahStok - alreadyKept).coerceAtLeast(0)
            val tv = TextView(this).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    FormatUtils.dp(this@RecordOrderActivity, 42)
                )
                gravity = Gravity.CENTER
                setPadding(
                    FormatUtils.dp(this@RecordOrderActivity, 14),
                    0,
                    FormatUtils.dp(this@RecordOrderActivity, 14),
                    0
                )
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                text = when {
                    outOfStock -> "${variant.ukuran} · Habis"
                    alreadyKept > 0 -> "${variant.ukuran} · Sisa $remainingAfterKeep/${variant.jumlahStok}"
                    else -> "${variant.ukuran} · Stok ${variant.jumlahStok}"
                }
                if (outOfStock || remainingAfterKeep <= 0) {
                    isEnabled = false
                    alpha = 0.5f
                    setBackgroundResource(R.drawable.bg_chip_inactive)
                    setTextColor(hintText)
                } else {
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        inlineSelectedVariant = variant
                        refreshSizeHighlight()
                    }
                }
            }
            sizeViews.add(tv to variant)
            binding.chipGroupInlineSize.addView(tv)
        }

        val selectable = variantsForColor.filter { v ->
            val kept = keptItems.filter { it.idVarian == v.idVarian }.sumOf { it.jumlah }
            v.jumlahStok - kept > 0
        }
        if (selectable.size == 1) {
            inlineSelectedVariant = selectable.first()
        }
        refreshSizeHighlight()
    }

    private fun updateInlineConfirmState() {
        val v = inlineSelectedVariant
        if (v != null && v.jumlahStok > 0) {
            val colorLabel = ColorPaletteHelper.displayColorName(v.warna)
            binding.sectionInlineLivePrice.visibility = View.VISIBLE
            binding.tvInlineNormalPrice.text = "Normal: ${FormatUtils.formatRupiah(v.harga)}"

            val rawCustom = binding.etInlineLivePrice.text?.toString()?.trim().orEmpty()
            val customParsed = rawCustom.toLongOrNull()
            val effectivePrice = if (rawCustom.isNotEmpty() && customParsed != null && customParsed >= 0L) {
                customParsed
            } else {
                v.harga
            }

            if (rawCustom.isNotEmpty() && customParsed != null && customParsed >= 0L && customParsed != v.harga) {
                val diff = v.harga - customParsed
                binding.tvInlineLivePriceHint.visibility = View.VISIBLE
                binding.tvInlineLivePriceHint.text = if (diff > 0L) {
                    "✓ Harga Live aktif: ${FormatUtils.formatRupiah(customParsed)} (hemat ${FormatUtils.formatRupiah(diff)})"
                } else {
                    "✓ Harga khusus aktif: ${FormatUtils.formatRupiah(customParsed)}"
                }
            } else {
                binding.tvInlineLivePriceHint.visibility = View.GONE
            }

            binding.tvInlineVariantSummary.visibility = View.VISIBLE
            val priceTag = if (effectivePrice != v.harga) {
                "Harga Live ${FormatUtils.formatRupiah(effectivePrice)}"
            } else {
                FormatUtils.formatRupiah(v.harga)
            }
            binding.tvInlineVariantSummary.text =
                "Terpilih: ${v.namaProduk} · $colorLabel · ${v.ukuran} ($priceTag)"
            binding.btnInlineAddToOrder.isEnabled = true
            binding.btnInlineAddToOrder.alpha = 1f
        } else {
            binding.sectionInlineLivePrice.visibility = View.GONE
            binding.tvInlineLivePriceHint.visibility = View.GONE
            binding.tvInlineVariantSummary.visibility = View.GONE
            binding.btnInlineAddToOrder.isEnabled = false
            binding.btnInlineAddToOrder.alpha = 0.5f
        }
    }

    private fun refreshInlineSizesIfVisible() {
        val prod = inlineSelectedProduct ?: return
        val col = inlineSelectedColor ?: return
        renderInlineSizesFor(prod, col)
    }

    private fun buildShippingSummaryText(): String {
        val exp = selectedExpedition ?: "Belum dipilih"
        val pay = selectedPaymentMethod ?: "Belum dipilih"
        val addrInfo = if (selectedAddress.isNullOrBlank()) "Alamat opsional" else "Alamat diisi"
        return "Pengiriman & Bayar: $exp · $pay · $addrInfo (Ketuk ubah)"
    }

    private fun loadInitialState() {
        val draftId = intent.getLongExtra(EXTRA_DRAFT_ORDER_ID, -1L)
        if (draftId > 0L) {
            val draft = orderRepo.getOrderDetailedById(draftId)
            if (draft != null) {
                activeDraftId = draft.idPesanan
                binding.etRecordBuyerName.setText(draft.namaPelanggan, false)
                binding.etRecordBuyerPhone.setText(draft.nomorWa)
                selectedExpedition = draft.ekspedisi ?: selectedExpedition
                selectedAddress = draft.alamat
                selectedPaymentMethod = draft.metodeBayar ?: selectedPaymentMethod
                keptItems.clear()
                keptItems.addAll(draft.items)
                binding.tvShippingSummary.text = buildShippingSummaryText()
                return
            }
        }

        val prefillVariantId = intent.getLongExtra(EXTRA_PREFILL_VARIANT_ID, -1L)
        val prefillQty = intent.getIntExtra(EXTRA_PREFILL_QTY, 1).coerceAtLeast(1)
        if (prefillVariantId > 0L) {
            val variant = stockRepo.getAllVariantStockDetails().firstOrNull { it.idVarian == prefillVariantId }
            if (variant != null && variant.jumlahStok > 0) {
                keptItems.add(
                    ItemPesananModel(
                        idVarian = variant.idVarian,
                        namaProduk = variant.namaProduk,
                        warna = variant.warna,
                        ukuran = variant.ukuran,
                        hargaSatuan = variant.harga,
                        jumlah = prefillQty.coerceAtMost(variant.jumlahStok)
                    )
                )
            }
        }
    }

    private fun setupValidation() {
        updatePhoneValidationUI(binding.etRecordBuyerPhone.text?.toString().orEmpty())

        binding.etRecordBuyerPhone.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val phone = s?.toString()?.trim().orEmpty()
                updatePhoneValidationUI(phone)
                if (PhoneWhatsAppUtils.isValidIndonesianWa(phone) &&
                    binding.etRecordBuyerName.text?.toString()?.trim().isNullOrEmpty()
                ) {
                    val known = orderRepo.findCustomerByPhone(phone)
                    if (known != null) {
                        binding.etRecordBuyerName.setText(known.namaPelanggan, false)
                    }
                }
                updateWaPreview()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.etRecordBuyerName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateWaPreview()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.etWaMessagePreview.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!isUpdatingWaPreviewProgrammatically) {
                    isWaMessageManuallyEdited = true
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun updatePhoneValidationUI(rawPhone: String) {
        if (rawPhone.isBlank()) {
            binding.tvWaFormatStatus.text = "Masukkan nomor WhatsApp pembeli (contoh: 0812...)"
            binding.tvWaFormatStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            return
        }
        if (PhoneWhatsAppUtils.isValidIndonesianWa(rawPhone)) {
            val known = orderRepo.findCustomerByPhone(rawPhone)
            val formatted = PhoneWhatsAppUtils.formatDisplayPhone(rawPhone)
            binding.tvWaFormatStatus.text = if (known != null) {
                "✓ Pembeli lama terdaftar: ${known.namaPelanggan} ($formatted)"
            } else {
                "✓ Format nomor WA valid ($formatted)"
            }
            binding.tvWaFormatStatus.setTextColor(ContextCompat.getColor(this, R.color.status_green))
        } else {
            binding.tvWaFormatStatus.text = "⚠ Format nomor WA belum sesuai (gunakan 08... / 628..., 10-14 digit)"
            binding.tvWaFormatStatus.setTextColor(ContextCompat.getColor(this, R.color.status_red))
        }
    }

    private fun setupClickListeners() {
        binding.btnPickOldBuyer.setOnClickListener {
            showExistingCustomerBottomSheet()
        }

        binding.tvShippingSummary.setOnClickListener {
            showShippingPaymentDialog()
        }

        binding.btnResetWaTemplate.setOnClickListener {
            isWaMessageManuallyEdited = false
            updateWaPreview(force = true)
            Toast.makeText(this, "Template pesan WhatsApp dikembalikan.", Toast.LENGTH_SHORT).show()
        }

        binding.btnSaveAndCheckWa.setOnClickListener {
            saveAndOpenWhatsApp()
        }

        binding.btnSaveOnly.setOnClickListener {
            saveWithoutWhatsApp()
        }
    }

    private fun showExistingCustomerBottomSheet() {
        val customers = orderRepo.getAllCustomers()
        if (customers.isEmpty()) {
            Toast.makeText(this, "Belum ada data pelanggan lama.", Toast.LENGTH_SHORT).show()
            return
        }

        val dialog = BottomSheetDialog(this)
        val sheetBinding = DialogCustomerPickerBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val currentPhoneNorm = PhoneWhatsAppUtils.normalizeToWaNumber(
            binding.etRecordBuyerPhone.text?.toString().orEmpty()
        )

        val adapter = CustomerPickerAdapter(
            selectedPhoneNormalized = currentPhoneNorm,
            onCustomerSelected = { customer ->
                applySelectedCustomer(customer)
                dialog.dismiss()
            }
        )

        sheetBinding.rvCustomerPicker.layoutManager = LinearLayoutManager(this)
        sheetBinding.rvCustomerPicker.adapter = adapter
        adapter.submitList(customers)

        sheetBinding.btnCloseCustomerSheet.setOnClickListener { dialog.dismiss() }

        sheetBinding.etSearchCustomer.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim()?.lowercase().orEmpty()
                val filtered = if (query.isEmpty()) {
                    customers
                } else {
                    customers.filter {
                        it.namaPelanggan.lowercase().contains(query) ||
                            it.nomorWa.contains(query) ||
                            PhoneWhatsAppUtils.formatDisplayPhone(it.nomorWa).lowercase().contains(query)
                    }
                }
                adapter.submitList(filtered)
                sheetBinding.tvEmptyCustomerSheet.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialog.show()
    }

    private fun addOrIncrementVariant(variant: VarianStokDetail, unitPrice: Long = variant.harga): Boolean {
        val totalKeptForVariant = keptItems.filter { it.idVarian == variant.idVarian }.sumOf { it.jumlah }
        if (totalKeptForVariant >= variant.jumlahStok) {
            Toast.makeText(this, "Jumlah sudah mencapai stok maksimal (${variant.jumlahStok} pcs).", Toast.LENGTH_SHORT).show()
            return false
        }

        val idx = keptItems.indexOfFirst { it.idVarian == variant.idVarian && it.hargaSatuan == unitPrice }
        if (idx >= 0) {
            val current = keptItems[idx]
            keptItems[idx] = current.copy(jumlah = current.jumlah + 1)
        } else {
            keptItems.add(
                ItemPesananModel(
                    idVarian = variant.idVarian,
                    namaProduk = variant.namaProduk,
                    warna = variant.warna,
                    ukuran = variant.ukuran,
                    hargaSatuan = unitPrice,
                    jumlah = 1
                )
            )
        }
        renderKeptItems()
        updateWaPreview()
        val colorLabel = ColorPaletteHelper.displayColorName(variant.warna)
        val priceNote = if (unitPrice != variant.harga) " · Harga Live ${FormatUtils.formatRupiah(unitPrice)}" else ""
        Toast.makeText(this, "${variant.namaProduk} ($colorLabel, ${variant.ukuran})$priceNote ditambahkan.", Toast.LENGTH_SHORT).show()
        return true
    }

    private fun showShippingPaymentDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = FormatUtils.dp(this@RecordOrderActivity, 20)
            setPadding(pad, FormatUtils.dp(this@RecordOrderActivity, 12), pad, 0)
        }
        val etExp = EditText(this).apply {
            hint = "Ekspedisi (misal: J&T Express / JNE / Ambil di toko)"
            setText(selectedExpedition.orEmpty())
        }
        val etAddr = EditText(this).apply {
            hint = "Alamat pengiriman (opsional)"
            setText(selectedAddress.orEmpty())
        }
        val etPay = EditText(this).apply {
            hint = "Metode pembayaran (misal: Transfer BCA / COD / QRIS)"
            setText(selectedPaymentMethod.orEmpty())
        }
        container.addView(etExp)
        container.addView(etAddr)
        container.addView(etPay)

        AlertDialog.Builder(this)
            .setTitle("Pengiriman & Pembayaran")
            .setView(container)
            .setPositiveButton("Simpan") { _, _ ->
                selectedExpedition = etExp.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                selectedAddress = etAddr.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                selectedPaymentMethod = etPay.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                binding.tvShippingSummary.text = buildShippingSummaryText()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun renderKeptItems() {
        val totalPcs = keptItems.sumOf { it.jumlah }
        binding.tvKeepItemsCountBadge.text = if (totalPcs > 0) "$totalPcs pcs" else "0 item"

        val stockMap = stockRepo.getAllVariantStockDetails().associateBy { it.idVarian }
        val grandTotal = keptItems.sumOf { it.subtotal }
        val totalSavings = keptItems.sumOf { item ->
            val normal = stockMap[item.idVarian]?.harga ?: item.hargaSatuan
            if (item.hargaSatuan < normal) (normal - item.hargaSatuan) * item.jumlah else 0L
        }
        binding.tvRecordTotalAmount.text = FormatUtils.formatRupiah(grandTotal)
        if (totalSavings > 0L) {
            binding.tvRecordPromoSavings.visibility = View.VISIBLE
            binding.tvRecordPromoSavings.text = "Hemat Promo Live: ${FormatUtils.formatRupiah(totalSavings)}"
        } else {
            binding.tvRecordPromoSavings.visibility = View.GONE
        }

        binding.containerKeepItems.removeAllViews()
        if (keptItems.isEmpty()) {
            val emptyCard = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                radius = FormatUtils.dp(this@RecordOrderActivity, 18).toFloat()
                cardElevation = 0f
                strokeWidth = FormatUtils.dp(this@RecordOrderActivity, 1)
                strokeColor = ContextCompat.getColor(this@RecordOrderActivity, R.color.divider_stroke)
                setCardBackgroundColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.surface_white))
            }
            val tvEmpty = TextView(this).apply {
                text = "Belum ada produk di-keep. Pilih produk, warna, dan ukuran pada form di atas."
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.text_hint_on_light))
                val p = FormatUtils.dp(this@RecordOrderActivity, 18)
                setPadding(p, p, p, p)
            }
            emptyCard.addView(tvEmpty)
            binding.containerKeepItems.addView(emptyCard)
            return
        }

        keptItems.forEachIndexed { index, item ->
            val variantDetail = stockMap[item.idVarian]
            val maxStock = variantDetail?.jumlahStok ?: item.jumlah
            val normalPrice = variantDetail?.harga ?: item.hargaSatuan
            binding.containerKeepItems.addView(buildKeepItemCard(index, item, maxStock, normalPrice))
        }
    }

    private fun buildKeepItemCard(
        index: Int,
        item: ItemPesananModel,
        maxStock: Int,
        normalPrice: Long
    ): MaterialCardView {
        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index > 0) topMargin = FormatUtils.dp(this@RecordOrderActivity, 10)
            }
            radius = FormatUtils.dp(this@RecordOrderActivity, 20).toFloat()
            cardElevation = FormatUtils.dp(this@RecordOrderActivity, 1).toFloat()
            strokeWidth = FormatUtils.dp(this@RecordOrderActivity, 1)
            strokeColor = ContextCompat.getColor(this@RecordOrderActivity, R.color.divider_stroke)
            setCardBackgroundColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.surface_white))
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val p = FormatUtils.dp(this@RecordOrderActivity, 16)
            setPadding(p, p, p, p)
        }

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = FormatUtils.dp(this@RecordOrderActivity, 8)
            }
        }
        val cleanColor = ColorPaletteHelper.displayColorName(item.warna)
        val tvName = TextView(this).apply {
            text = "${item.namaProduk} ($cleanColor, ${item.ukuran})"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.text_primary))
        }
        infoCol.addView(tvName)

        val isSpecialPrice = item.hargaSatuan != normalPrice
        if (isSpecialPrice) {
            val promoRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(this@RecordOrderActivity, 3)
                }
            }
            val tvStrikeNormal = TextView(this).apply {
                text = FormatUtils.formatRupiah(normalPrice)
                textSize = 11f
                paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.text_hint_on_light))
            }
            val tvLiveBadge = TextView(this).apply {
                text = "Harga Live: ${FormatUtils.formatRupiah(item.hargaSatuan)}"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.accent_gold_text))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(this@RecordOrderActivity, R.color.accent_gold_light)
                )
                setPadding(
                    FormatUtils.dp(this@RecordOrderActivity, 8),
                    FormatUtils.dp(this@RecordOrderActivity, 2),
                    FormatUtils.dp(this@RecordOrderActivity, 8),
                    FormatUtils.dp(this@RecordOrderActivity, 2)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = FormatUtils.dp(this@RecordOrderActivity, 6)
                }
            }
            promoRow.addView(tvStrikeNormal)
            promoRow.addView(tvLiveBadge)
            infoCol.addView(promoRow)
        }

        val tvPrice = TextView(this).apply {
            text = "${FormatUtils.formatRupiah(item.subtotal)} (stok: $maxStock)"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.accent_gold_text))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@RecordOrderActivity, 3)
            }
        }
        infoCol.addView(tvPrice)

        val btnEditPrice = TextView(this).apply {
            text = if (isSpecialPrice) "Ubah Harga Live ✎" else "Set Harga Live ✎"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.text_secondary))
            setBackgroundResource(R.drawable.bg_chip_inactive)
            setPadding(
                FormatUtils.dp(this@RecordOrderActivity, 10),
                FormatUtils.dp(this@RecordOrderActivity, 4),
                FormatUtils.dp(this@RecordOrderActivity, 10),
                FormatUtils.dp(this@RecordOrderActivity, 4)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@RecordOrderActivity, 6)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { showEditItemLivePriceDialog(index, item, normalPrice) }
        }
        infoCol.addView(btnEditPrice)
        row.addView(infoCol)

        val btnSize = FormatUtils.dp(this, 48)
        val btnMinus = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(btnSize, btnSize)
            text = if (item.jumlah <= 1) "✕" else "−"
            textSize = if (item.jumlah <= 1) 16f else 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(
                ContextCompat.getColor(
                    this@RecordOrderActivity,
                    if (item.jumlah <= 1) R.color.status_red else R.color.text_primary
                )
            )
            setBackgroundResource(R.drawable.bg_chip_inactive)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (item.jumlah > 1) {
                    keptItems[index] = item.copy(jumlah = item.jumlah - 1)
                } else {
                    keptItems.removeAt(index)
                }
                renderKeptItems()
                updateWaPreview()
                refreshInlineSizesIfVisible()
            }
        }

        val tvQty = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                FormatUtils.dp(this@RecordOrderActivity, 36),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            text = item.jumlah.toString()
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.text_primary))
        }

        val btnPlus = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(btnSize, btnSize)
            text = "+"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.text_primary))
            setBackgroundResource(R.drawable.bg_chip_inactive)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val totalKept = keptItems.filter { it.idVarian == item.idVarian }.sumOf { it.jumlah }
                if (totalKept < maxStock) {
                    keptItems[index] = item.copy(jumlah = item.jumlah + 1)
                    renderKeptItems()
                    updateWaPreview()
                    refreshInlineSizesIfVisible()
                } else {
                    Toast.makeText(
                        this@RecordOrderActivity,
                        "Stok maksimal tersedia hanya $maxStock pcs.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        row.addView(btnMinus)
        row.addView(tvQty)
        row.addView(btnPlus)
        card.addView(row)
        return card
    }

    private fun showEditItemLivePriceDialog(index: Int, item: ItemPesananModel, normalPrice: Long) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = FormatUtils.dp(this@RecordOrderActivity, 20)
            setPadding(pad, FormatUtils.dp(this@RecordOrderActivity, 12), pad, 0)
        }
        val tvInfo = TextView(this).apply {
            text = "Harga Normal Katalog: ${FormatUtils.formatRupiah(normalPrice)}\nPerubahan ini hanya berlaku untuk pesanan ini."
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.text_secondary))
        }
        val etPrice = EditText(this).apply {
            hint = "Masukkan harga khusus / live (Rp)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(item.hargaSatuan.toString())
            setSelection(text.length)
        }
        container.addView(tvInfo)
        container.addView(etPrice)

        val cleanColor = ColorPaletteHelper.displayColorName(item.warna)
        AlertDialog.Builder(this)
            .setTitle("Harga Live: ${item.namaProduk} ($cleanColor, ${item.ukuran})")
            .setView(container)
            .setPositiveButton("Simpan Harga") { _, _ ->
                val newPrice = etPrice.text?.toString()?.trim()?.toLongOrNull()
                if (newPrice == null || newPrice < 0L) {
                    Toast.makeText(this, "Harga harus berupa angka valid (≥ 0).", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                keptItems[index] = item.copy(hargaSatuan = newPrice)
                renderKeptItems()
                updateWaPreview()
            }
            .setNeutralButton("Pakai Harga Normal") { _, _ ->
                keptItems[index] = item.copy(hargaSatuan = normalPrice)
                renderKeptItems()
                updateWaPreview()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun updateWaPreview(force: Boolean = false) {
        if (isWaMessageManuallyEdited && !force) return
        val name = binding.etRecordBuyerName.text?.toString()?.trim().orEmpty()
        val total = keptItems.sumOf { it.subtotal }
        val generated = PhoneWhatsAppUtils.buildConfirmationMessage(
            buyerName = name,
            orderCode = null,
            items = keptItems,
            totalAmount = total
        )
        isUpdatingWaPreviewProgrammatically = true
        binding.etWaMessagePreview.setText(generated)
        isUpdatingWaPreviewProgrammatically = false
    }

    private fun saveAndOpenWhatsApp() {
        val buyerName = binding.etRecordBuyerName.text?.toString()?.trim().orEmpty()
        val buyerPhone = binding.etRecordBuyerPhone.text?.toString()?.trim().orEmpty()
        val editedMessage = binding.etWaMessagePreview.text?.toString()?.trim().orEmpty()

        val result = orderRepo.finalizeOrder(
            existingDraftId = activeDraftId,
            buyerName = buyerName,
            buyerPhone = buyerPhone,
            items = keptItems.toList(),
            expedition = selectedExpedition,
            address = selectedAddress,
            paymentMethod = selectedPaymentMethod
        )

        result.onSuccess { savedOrder ->
            isOrderFinalized = true
            Toast.makeText(
                this,
                "Pesanan ${savedOrder.kodePesanan} tersimpan & stok diperbarui.",
                Toast.LENGTH_SHORT
            ).show()
            val messageToSend = if (isWaMessageManuallyEdited && editedMessage.isNotEmpty()) {
                editedMessage
            } else {
                PhoneWhatsAppUtils.buildConfirmationMessage(
                    buyerName = savedOrder.namaPelanggan,
                    orderCode = savedOrder.kodePesanan,
                    items = savedOrder.items,
                    totalAmount = savedOrder.totalHarga
                )
            }
            PhoneWhatsAppUtils.openWhatsApp(this, savedOrder.nomorWa, messageToSend)
            finish()
        }.onFailure { err ->
            Toast.makeText(this, err.message ?: "Gagal menyimpan pesanan.", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveWithoutWhatsApp() {
        val buyerName = binding.etRecordBuyerName.text?.toString()?.trim().orEmpty()
        val buyerPhone = binding.etRecordBuyerPhone.text?.toString()?.trim().orEmpty()

        val canFinalize = buyerName.isNotEmpty() &&
            PhoneWhatsAppUtils.isValidIndonesianWa(buyerPhone) &&
            keptItems.isNotEmpty()

        if (!canFinalize) {
            if (buyerName.isEmpty() && buyerPhone.isEmpty() && keptItems.isEmpty()) {
                Toast.makeText(this, "Isi nama pembeli, nomor WA, atau pilih produk terlebih dahulu.", Toast.LENGTH_SHORT).show()
                return
            }
            orderRepo.saveDraftOrder(
                existingDraftId = activeDraftId,
                buyerName = buyerName,
                buyerPhone = buyerPhone,
                items = keptItems.toList(),
                expedition = selectedExpedition,
                address = selectedAddress,
                paymentMethod = selectedPaymentMethod
            ).onSuccess { draftId ->
                activeDraftId = draftId
                isOrderFinalized = true
                Toast.makeText(this, "Data belum lengkap — disimpan otomatis sebagai Draft.", Toast.LENGTH_LONG).show()
                finish()
            }.onFailure { err ->
                Toast.makeText(this, err.message ?: "Gagal menyimpan draft.", Toast.LENGTH_SHORT).show()
            }
            return
        }

        orderRepo.finalizeOrder(
            existingDraftId = activeDraftId,
            buyerName = buyerName,
            buyerPhone = buyerPhone,
            items = keptItems.toList(),
            expedition = selectedExpedition,
            address = selectedAddress,
            paymentMethod = selectedPaymentMethod
        ).onSuccess { savedOrder ->
            isOrderFinalized = true
            Toast.makeText(
                this,
                "Pesanan ${savedOrder.kodePesanan} berhasil disimpan (Siap Dicek).",
                Toast.LENGTH_SHORT
            ).show()
            finish()
        }.onFailure { err ->
            Toast.makeText(this, err.message ?: "Gagal menyimpan pesanan.", Toast.LENGTH_LONG).show()
        }
    }

    private fun autoSaveDraftIfNeeded() {
        val buyerName = binding.etRecordBuyerName.text?.toString()?.trim().orEmpty()
        val buyerPhone = binding.etRecordBuyerPhone.text?.toString()?.trim().orEmpty()
        if (buyerName.isEmpty() && buyerPhone.isEmpty() && keptItems.isEmpty()) return

        orderRepo.saveDraftOrder(
            existingDraftId = activeDraftId,
            buyerName = buyerName,
            buyerPhone = buyerPhone,
            items = keptItems.toList(),
            expedition = selectedExpedition,
            address = selectedAddress,
            paymentMethod = selectedPaymentMethod
        ).onSuccess { draftId ->
            activeDraftId = draftId
        }
    }

    private data class ProductGroup(
        val idProduk: Long,
        val kodeProduk: String,
        val namaProduk: String,
        val namaKategori: String,
        val harga: Long,
        val variants: List<VarianStokDetail>
    ) {
        val totalStock: Int get() = variants.sumOf { it.jumlahStok }
    }

    private class CustomerAutocompleteAdapter(
        context: Context,
        private val allCustomers: List<Pelanggan>
    ) : ArrayAdapter<Pelanggan>(context, R.layout.item_customer_dropdown, allCustomers.toMutableList()) {

        private var filtered: List<Pelanggan> = allCustomers

        override fun getCount(): Int = filtered.size

        override fun getItem(position: Int): Pelanggan = filtered[position]

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(context)
                .inflate(R.layout.item_customer_dropdown, parent, false)
            val customer = getItem(position)
            view.findViewById<TextView>(R.id.tvDropdownTitle).text = customer.namaPelanggan
            view.findViewById<TextView>(R.id.tvDropdownSubtitle).text =
                PhoneWhatsAppUtils.formatDisplayPhone(customer.nomorWa)
            return view
        }

        override fun getFilter(): Filter = object : Filter() {
            override fun performFiltering(constraint: CharSequence?): FilterResults {
                val query = constraint?.toString()?.trim()?.lowercase().orEmpty()
                val matches = if (query.isEmpty()) {
                    allCustomers
                } else {
                    allCustomers.filter {
                        it.namaPelanggan.lowercase().contains(query) ||
                            it.nomorWa.contains(query) ||
                            PhoneWhatsAppUtils.formatDisplayPhone(it.nomorWa).lowercase().contains(query)
                    }
                }
                return FilterResults().apply {
                    values = matches
                    count = matches.size
                }
            }

            @Suppress("UNCHECKED_CAST")
            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                filtered = (results?.values as? List<Pelanggan>) ?: emptyList()
                notifyDataSetChanged()
            }

            override fun convertResultToString(resultValue: Any?): CharSequence {
                return (resultValue as? Pelanggan)?.namaPelanggan ?: ""
            }
        }
    }

    private class ProductSearchAdapter(
        context: Context,
        private val allProducts: List<ProductGroup>
    ) : ArrayAdapter<ProductGroup>(context, R.layout.item_customer_dropdown, allProducts.toMutableList()) {

        private var filtered: List<ProductGroup> = allProducts

        override fun getCount(): Int = filtered.size

        override fun getItem(position: Int): ProductGroup = filtered[position]

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(context)
                .inflate(R.layout.item_customer_dropdown, parent, false)
            val item = getItem(position)
            view.findViewById<TextView>(R.id.tvDropdownTitle).text = "${item.namaProduk} (${item.kodeProduk})"
            view.findViewById<TextView>(R.id.tvDropdownSubtitle).text =
                "${item.namaKategori} · ${FormatUtils.formatRupiah(item.harga)} · Total stok: ${item.totalStock}"
            return view
        }

        override fun getFilter(): Filter = object : Filter() {
            override fun performFiltering(constraint: CharSequence?): FilterResults {
                val query = constraint?.toString()?.trim()?.lowercase().orEmpty()
                val matches = if (query.isEmpty()) {
                    allProducts
                } else {
                    allProducts.filter {
                        it.namaProduk.lowercase().contains(query) ||
                            it.kodeProduk.lowercase().contains(query) ||
                            it.namaKategori.lowercase().contains(query)
                    }
                }
                return FilterResults().apply {
                    values = matches
                    count = matches.size
                }
            }

            @Suppress("UNCHECKED_CAST")
            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                filtered = (results?.values as? List<ProductGroup>) ?: emptyList()
                notifyDataSetChanged()
            }

            override fun convertResultToString(resultValue: Any?): CharSequence {
                val group = resultValue as? ProductGroup ?: return ""
                return "${group.namaProduk} (${group.kodeProduk})"
            }
        }
    }

    private class CustomerPickerAdapter(
        private val selectedPhoneNormalized: String,
        private val onCustomerSelected: (Pelanggan) -> Unit
    ) : RecyclerView.Adapter<CustomerPickerAdapter.ViewHolder>() {

        private val items = mutableListOf<Pelanggan>()

        fun submitList(newItems: List<Pelanggan>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_customer_picker, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val customer = items[position]
            holder.tvName.text = customer.namaPelanggan
            holder.tvPhone.text = PhoneWhatsAppUtils.formatDisplayPhone(customer.nomorWa)
            val isSelected = selectedPhoneNormalized.isNotBlank() &&
                PhoneWhatsAppUtils.normalizeToWaNumber(customer.nomorWa) == selectedPhoneNormalized
            holder.cbSelect.isChecked = isSelected
            holder.itemView.setOnClickListener { onCustomerSelected(customer) }
        }

        override fun getItemCount(): Int = items.size

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val cbSelect: CheckBox = itemView.findViewById(R.id.cbCustomerSelect)
            val tvName: TextView = itemView.findViewById(R.id.tvCustomerName)
            val tvPhone: TextView = itemView.findViewById(R.id.tvCustomerPhone)
        }
    }

    companion object {
        const val EXTRA_DRAFT_ORDER_ID = "DRAFT_ORDER_ID"
        const val EXTRA_PREFILL_VARIANT_ID = "PREFILL_VARIANT_ID"
        const val EXTRA_PREFILL_QTY = "PREFILL_QTY"
    }
}
