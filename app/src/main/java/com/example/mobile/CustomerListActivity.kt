package com.example.mobile

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.Pelanggan
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.databinding.ActivityCustomerListBinding
import com.example.mobile.util.CustomerFlagBottomSheetHelper
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.KeyboardVisibilityHelper
import com.example.mobile.util.PhoneWhatsAppUtils
import com.example.mobile.util.TransitionHelper
import com.google.android.material.card.MaterialCardView

class CustomerListActivity : BaseActivity() {

    private lateinit var binding: ActivityCustomerListBinding
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private var isOwner: Boolean = false
    private var showOnlyFraud: Boolean = false
    private var searchQuery: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCustomerListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = SessionManager.getInstance().isOwner()
        binding.tvCustomerRoleHint.text = if (isOwner) {
            "Owner dapat menandai & memulihkan status pelanggan"
        } else {
            "Admin dapat melihat daftar & menandai pelanggan bermasalah"
        }

        attachKeyboardNavbarHider(
            rootView = binding.root,
            bottomNavView = null,
            scrollContentToPad = binding.contentCustomerList
        )
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(binding.scrollCustomerList, binding.etSearchCustomer, topOffsetDp = 48)

        setupClickListeners()
        setupSearchWatcher()
        renderCustomers()
    }

    override fun onResume() {
        super.onResume()
        renderCustomers()
        ApiSyncManager.pullAllFromServer { synced ->
            if (synced && !isFinishing && !isDestroyed) {
                renderCustomers()
            }
        }
    }

    private fun setupClickListeners() {
        binding.btnBackCustomerList.setOnClickListener {
            TransitionHelper.finishDetailActivity(this)
        }
        binding.tabCustomerAll.setOnClickListener {
            showOnlyFraud = false
            renderCustomers()
        }
        binding.tabCustomerFraud.setOnClickListener {
            showOnlyFraud = true
            renderCustomers()
        }
    }

    private fun setupSearchWatcher() {
        binding.etSearchCustomer.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                renderCustomers()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun updateTabHighlight(allCount: Int, fraudCount: Int) {
        binding.tabCustomerAll.text = "Semua ($allCount)"
        binding.tabCustomerFraud.text = "Terindikasi Penipu ($fraudCount)"

        val darkBg = ContextCompat.getColor(this, R.color.primary_dark)
        val redBg = Color.parseColor("#DC2626")
        val onDark = ContextCompat.getColor(this, R.color.text_on_dark)
        val secondary = ContextCompat.getColor(this, R.color.text_secondary)

        if (!showOnlyFraud) {
            binding.tabCustomerAll.setBackgroundResource(R.drawable.bg_pill_badge)
            binding.tabCustomerAll.backgroundTintList = ColorStateList.valueOf(darkBg)
            binding.tabCustomerAll.setTextColor(onDark)

            binding.tabCustomerFraud.background = null
            binding.tabCustomerFraud.setTextColor(secondary)
        } else {
            binding.tabCustomerAll.background = null
            binding.tabCustomerAll.setTextColor(secondary)

            binding.tabCustomerFraud.setBackgroundResource(R.drawable.bg_pill_badge)
            binding.tabCustomerFraud.backgroundTintList = ColorStateList.valueOf(redBg)
            binding.tabCustomerFraud.setTextColor(onDark)
        }
    }

    private fun renderCustomers() {
        val allCustomers = orderRepo.getAllCustomers()
        val fraudCount = allCustomers.count { it.isSuspectedFraud }
        updateTabHighlight(allCustomers.size, fraudCount)

        val q = searchQuery.lowercase()
        val normalizedQ = PhoneWhatsAppUtils.normalizeToWaNumber(searchQuery)

        val filtered = allCustomers.filter { c ->
            val tabOk = !showOnlyFraud || c.isSuspectedFraud
            val searchOk = q.isBlank() ||
                c.namaPelanggan.lowercase().contains(q) ||
                c.nomorWa.contains(q) ||
                PhoneWhatsAppUtils.formatDisplayPhone(c.nomorWa).lowercase().contains(q) ||
                (normalizedQ.length >= 4 && c.nomorWa.contains(normalizedQ)) ||
                (c.catatanPelanggan?.lowercase()?.contains(q) == true)
            tabOk && searchOk
        }

        val container = binding.containerCustomerCards
        container.removeAllViews()

        if (filtered.isEmpty()) {
            binding.tvEmptyCustomers.text = if (showOnlyFraud) {
                "Tidak ada pelanggan berstatus terindikasi penipu."
            } else {
                "Belum ada data pelanggan yang cocok."
            }
            binding.tvEmptyCustomers.visibility = View.VISIBLE
            return
        }

        binding.tvEmptyCustomers.visibility = View.GONE
        filtered.forEachIndexed { index, customer ->
            container.addView(buildCustomerCard(customer, index))
        }
    }

    private fun buildCustomerCard(customer: Pelanggan, index: Int): MaterialCardView {
        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index > 0) topMargin = FormatUtils.dp(this@CustomerListActivity, 10)
            }
            radius = FormatUtils.dp(this@CustomerListActivity, 16).toFloat()
            cardElevation = 0f
            strokeWidth = FormatUtils.dp(this@CustomerListActivity, 1)
            strokeColor = if (customer.isSuspectedFraud) {
                Color.parseColor("#FCA5A5")
            } else {
                ContextCompat.getColor(this@CustomerListActivity, R.color.card_stroke)
            }
            setCardBackgroundColor(ContextCompat.getColor(this@CustomerListActivity, R.color.card_surface))
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = FormatUtils.dp(this@CustomerListActivity, 16)
            setPadding(p, p, p, p)
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val tvName = TextView(this).apply {
            text = customer.namaPelanggan
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@CustomerListActivity, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerRow.addView(tvName)

        if (customer.isSuspectedFraud) {
            val tvBadge = TextView(this).apply {
                text = "⚠ Terindikasi Penipu"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@CustomerListActivity, R.color.status_red))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(this@CustomerListActivity, R.color.status_red_bg)
                )
                setPadding(
                    FormatUtils.dp(this@CustomerListActivity, 10),
                    FormatUtils.dp(this@CustomerListActivity, 4),
                    FormatUtils.dp(this@CustomerListActivity, 10),
                    FormatUtils.dp(this@CustomerListActivity, 4)
                )
            }
            headerRow.addView(tvBadge)
        }
        inner.addView(headerRow)

        val tvPhone = TextView(this).apply {
            text = PhoneWhatsAppUtils.formatDisplayPhone(customer.nomorWa)
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@CustomerListActivity, R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@CustomerListActivity, 3)
            }
        }
        inner.addView(tvPhone)

        // Ringkasan transaksi: Sukses vs Batal
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@CustomerListActivity, 10)
            }
        }

        val pillSuccess = TextView(this).apply {
            text = "✓ ${customer.totalSukses} Sukses"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@CustomerListActivity, R.color.status_green))
            setBackgroundResource(R.drawable.bg_pill_badge)
            backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this@CustomerListActivity, R.color.status_green_bg)
            )
            setPadding(
                FormatUtils.dp(this@CustomerListActivity, 10),
                FormatUtils.dp(this@CustomerListActivity, 4),
                FormatUtils.dp(this@CustomerListActivity, 10),
                FormatUtils.dp(this@CustomerListActivity, 4)
            )
        }

        val pillCancel = TextView(this).apply {
            text = "✕ ${customer.totalBatal} Batal"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            val isHighCancel = customer.totalBatal >= 2 || customer.isSuspectedFraud
            setTextColor(
                ContextCompat.getColor(
                    this@CustomerListActivity,
                    if (isHighCancel) R.color.status_red else R.color.text_secondary
                )
            )
            setBackgroundResource(R.drawable.bg_pill_badge)
            backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(
                    this@CustomerListActivity,
                    if (isHighCancel) R.color.status_red_bg else R.color.surface_white
                )
            )
            setPadding(
                FormatUtils.dp(this@CustomerListActivity, 10),
                FormatUtils.dp(this@CustomerListActivity, 4),
                FormatUtils.dp(this@CustomerListActivity, 10),
                FormatUtils.dp(this@CustomerListActivity, 4)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = FormatUtils.dp(this@CustomerListActivity, 8)
            }
        }

        statsRow.addView(pillSuccess)
        statsRow.addView(pillCancel)
        inner.addView(statsRow)

        // Catatan alasan internal jika terindikasi penipu
        if (customer.isSuspectedFraud && !customer.catatanPelanggan.isNullOrBlank()) {
            val tvNote = TextView(this).apply {
                text = "Catatan: ${customer.catatanPelanggan}"
                textSize = 12f
                setTextColor(Color.parseColor("#991B1B"))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FEE2E2"))
                setPadding(
                    FormatUtils.dp(this@CustomerListActivity, 12),
                    FormatUtils.dp(this@CustomerListActivity, 8),
                    FormatUtils.dp(this@CustomerListActivity, 12),
                    FormatUtils.dp(this@CustomerListActivity, 8)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(this@CustomerListActivity, 10)
                }
            }
            inner.addView(tvNote)
        }

        // Baris tombol aksi sesuai hak akses (Admin & Owner bisa menandai; khusus Owner bisa pulihkan)
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(this@CustomerListActivity, 12)
            }
        }

        val btnFlag = TextView(this).apply {
            text = if (customer.isSuspectedFraud) "✎ Ubah Catatan" else "⚑ Tandai Terindikasi Penipu"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@CustomerListActivity, R.color.status_red))
            setBackgroundResource(R.drawable.bg_pill_badge)
            backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this@CustomerListActivity, R.color.status_red_bg)
            )
            setPadding(
                FormatUtils.dp(this@CustomerListActivity, 14),
                FormatUtils.dp(this@CustomerListActivity, 9),
                FormatUtils.dp(this@CustomerListActivity, 14),
                FormatUtils.dp(this@CustomerListActivity, 9)
            )
            isClickable = true
            isFocusable = true
            setOnClickListener {
                CustomerFlagBottomSheetHelper.show(
                    context = this@CustomerListActivity,
                    customerId = customer.idPelanggan,
                    buyerName = customer.namaPelanggan,
                    buyerPhone = customer.nomorWa,
                    existingNote = customer.catatanPelanggan,
                    isUpdateMode = customer.isSuspectedFraud
                ) {
                    renderCustomers()
                }
            }
        }
        actionsRow.addView(btnFlag)

        if (isOwner && customer.isSuspectedFraud) {
            val btnRestore = TextView(this).apply {
                text = "✓ Pulihkan ke Normal"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(this@CustomerListActivity, R.color.status_green))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(this@CustomerListActivity, R.color.status_green_bg)
                )
                setPadding(
                    FormatUtils.dp(this@CustomerListActivity, 14),
                    FormatUtils.dp(this@CustomerListActivity, 9),
                    FormatUtils.dp(this@CustomerListActivity, 14),
                    FormatUtils.dp(this@CustomerListActivity, 9)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = FormatUtils.dp(this@CustomerListActivity, 8)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener { confirmRestoreCustomer(customer) }
            }
            actionsRow.addView(btnRestore)
        }

        inner.addView(actionsRow)
        card.addView(inner)
        return card
    }

    private fun confirmRestoreCustomer(customer: Pelanggan) {
        AlertDialog.Builder(this)
            .setTitle("Pulihkan Pelanggan ke Normal?")
            .setMessage("Cabut status terindikasi penipu untuk ${customer.namaPelanggan} (${PhoneWhatsAppUtils.formatDisplayPhone(customer.nomorWa)})?")
            .setPositiveButton("Ya, Pulihkan") { _, _ ->
                orderRepo.restoreCustomerToNormal(
                    customerId = customer.idPelanggan,
                    buyerName = customer.namaPelanggan,
                    buyerPhone = customer.nomorWa
                ).onSuccess {
                    Toast.makeText(this, "${customer.namaPelanggan} dipulihkan ke Normal.", Toast.LENGTH_SHORT).show()
                    renderCustomers()
                }.onFailure { err ->
                    Toast.makeText(this, err.message ?: "Gagal memulihkan status pelanggan.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}
