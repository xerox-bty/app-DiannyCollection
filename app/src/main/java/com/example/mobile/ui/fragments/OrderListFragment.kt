package com.example.mobile.ui.fragments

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
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.example.mobile.CustomerListActivity
import com.example.mobile.OrderDetailActivity
import com.example.mobile.R
import com.example.mobile.RecordOrderActivity
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.PesananWithItems
import com.example.mobile.data.repository.AdminAccountRepository
import com.example.mobile.data.repository.LocalAdminAccountRepository
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.databinding.ActivityOrderListBinding
import com.example.mobile.databinding.DialogOrderDateFilterBinding
import com.example.mobile.util.DataChangeTracker
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.KeyboardVisibilityHelper
import com.example.mobile.util.PhoneWhatsAppUtils
import com.example.mobile.util.RefreshableTab
import com.example.mobile.util.TransitionHelper
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class OrderListFragment : Fragment(), RefreshableTab {

    private var _binding: ActivityOrderListBinding? = null
    private val binding get() = _binding!!
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private val adminRepo: AdminAccountRepository = LocalAdminAccountRepository.getInstance()
    private var isOwner: Boolean = false
    private var selectedStatus: OrderStatus? = null
    private var selectedAdminId: Long? = null
    private var selectedAdminName: String? = null
    private var searchQuery: String = ""

    private var dateFilterMode: DateFilterMode = DateFilterMode.ALL
    private var dateStartMs: Long? = null
    private var dateEndMs: Long? = null
    private var dateFilterLabel: String? = null
    private var lastLoadedVersion: Long = -1L
    private var keyboardHelperHandle: KeyboardVisibilityHelper.Handle? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isOwner = arguments?.getBoolean(ARG_IS_OWNER, false) ?: false
        selectedStatus = parseStatusExtra(arguments?.getString(ARG_FILTER_STATUS))
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = ActivityOrderListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.bottomNavAdmin)?.visibility = View.GONE
        view.findViewById<View>(R.id.bottomNavOwner)?.visibility = View.GONE

        setupClickListeners()
        setupSearchWatcher()
        setupKeyboardInsets()
        if (isOwner) {
            binding.btnFilterOrderAdmin.visibility = View.VISIBLE
            updateOrderAdminFilterUI()
        }
        updateDateFilterIndicatorUI()
        refreshData(force = true)
    }

    private fun setupKeyboardInsets() {
        keyboardHelperHandle?.detach()
        keyboardHelperHandle = KeyboardVisibilityHelper.attach(
            rootView = binding.root,
            scrollContentToPad = binding.scrollOrderList.getChildAt(0)
        )
        KeyboardVisibilityHelper.attachAutoScrollOnFocus(
            scrollView = binding.scrollOrderList,
            targetInput = binding.etSearchOrder,
            topOffsetDp = 48
        )
    }

    override fun onResume() {
        super.onResume()
        if (!isHidden) {
            refreshData(force = false)
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) {
            refreshData(force = false)
        }
    }

    override fun onDestroyView() {
        keyboardHelperHandle?.detach()
        keyboardHelperHandle = null
        _binding = null
        super.onDestroyView()
    }

    fun applyStatusFilterExtra(filterCode: String?) {
        selectedStatus = parseStatusExtra(filterCode)
        if (_binding != null) {
            refreshData(force = true)
        }
    }

    override fun refreshData(force: Boolean) {
        if (_binding == null || !isAdded) return
        val currentVersion = DataChangeTracker.currentVersion()
        if (!force && lastLoadedVersion == currentVersion) return
        lastLoadedVersion = currentVersion
        refreshOrders()
    }

    private fun parseStatusExtra(code: String?): OrderStatus? = when (code?.uppercase()) {
        "READY" -> OrderStatus.SIAP_DICEK
        "WAITING" -> OrderStatus.MENUNGGU_BALASAN
        "CONFIRMED" -> OrderStatus.TERKONFIRMASI
        "CANCELLED" -> OrderStatus.DIBATALKAN
        else -> null
    }

    private fun setupSearchWatcher() {
        binding.etSearchOrder.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                refreshOrders()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupClickListeners() {
        binding.btnOpenCustomersOrder.setOnClickListener {
            TransitionHelper.startDetailActivity(
                requireActivity(),
                Intent(requireContext(), CustomerListActivity::class.java)
            )
        }

        binding.btnSearchOrder.setOnClickListener {
            val visible = binding.etSearchOrder.visibility == View.VISIBLE
            binding.etSearchOrder.visibility = if (visible) View.GONE else View.VISIBLE
            if (visible) {
                binding.etSearchOrder.setText("")
            } else {
                binding.etSearchOrder.requestFocus()
            }
        }

        binding.btnDateFilterOrder.setOnClickListener { showDateFilterBottomSheet() }
        binding.btnClearDateFilter.setOnClickListener { applyDateFilter(DateFilterMode.ALL, null, null, null) }
        binding.btnFilterOrderAdmin.setOnClickListener { showOrderAdminFilterDialog() }

        binding.chipOrderAll.setOnClickListener { selectFilter(null) }
        binding.chipOrderReady.setOnClickListener { selectFilter(OrderStatus.SIAP_DICEK) }
        binding.chipOrderWaiting.setOnClickListener { selectFilter(OrderStatus.MENUNGGU_BALASAN) }
        binding.chipOrderConfirmed.setOnClickListener { selectFilter(OrderStatus.TERKONFIRMASI) }
        binding.chipOrderCancelled.setOnClickListener { selectFilter(OrderStatus.DIBATALKAN) }
    }

    private fun showDateFilterBottomSheet() {
        val ctx = context ?: return
        val dialog = BottomSheetDialog(ctx)
        val sheetBinding = DialogOrderDateFilterBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        val darkColor = ContextCompat.getColor(ctx, R.color.primary_dark)
        val onDark = ContextCompat.getColor(ctx, R.color.text_on_dark)
        val primaryText = ContextCompat.getColor(ctx, R.color.text_primary)

        fun styleQuickBtn(tv: TextView, active: Boolean) {
            if (active) {
                tv.setBackgroundResource(R.drawable.bg_pill_badge)
                tv.backgroundTintList = ColorStateList.valueOf(darkColor)
                tv.setTextColor(onDark)
            } else {
                tv.setBackgroundResource(R.drawable.bg_chip_inactive)
                tv.backgroundTintList = null
                tv.setTextColor(primaryText)
            }
        }

        styleQuickBtn(sheetBinding.btnQuickDateAll, dateFilterMode == DateFilterMode.ALL)
        styleQuickBtn(sheetBinding.btnQuickDateToday, dateFilterMode == DateFilterMode.TODAY)
        styleQuickBtn(sheetBinding.btnQuickDate7Days, dateFilterMode == DateFilterMode.LAST_7_DAYS)

        sheetBinding.btnCloseDateFilterSheet.setOnClickListener { dialog.dismiss() }
        sheetBinding.btnQuickDateAll.setOnClickListener {
            applyDateFilter(DateFilterMode.ALL, null, null, null)
            dialog.dismiss()
        }
        sheetBinding.btnQuickDateToday.setOnClickListener {
            applyDateFilter(DateFilterMode.TODAY, FormatUtils.localStartOfDay(0), FormatUtils.localEndOfDay(0), "Hari Ini")
            dialog.dismiss()
        }
        sheetBinding.btnQuickDate7Days.setOnClickListener {
            applyDateFilter(DateFilterMode.LAST_7_DAYS, FormatUtils.localStartOfDay(-6), FormatUtils.localEndOfDay(0), "7 Hari Terakhir")
            dialog.dismiss()
        }
        sheetBinding.btnPickSingleDate.setOnClickListener {
            dialog.dismiss()
            openSingleDatePicker()
        }
        sheetBinding.btnPickDateRange.setOnClickListener {
            dialog.dismiss()
            openDateRangePicker()
        }

        dialog.show()
    }

    private fun openSingleDatePicker() {
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText("Pilih Tanggal Pesanan")
            .setSelection(MaterialDatePicker.todayInUtcMilliseconds())
            .build()

        picker.addOnPositiveButtonClickListener { utcSelection ->
            val (startMs, endMs) = FormatUtils.utcPickerMillisToLocalDayRange(utcSelection, utcSelection)
            applyDateFilter(DateFilterMode.CUSTOM_SINGLE, startMs, endMs, FormatUtils.formatShortDate(startMs))
        }
        picker.show(parentFragmentManager, "ORDER_SINGLE_DATE_PICKER")
    }

    private fun openDateRangePicker() {
        val picker = MaterialDatePicker.Builder.dateRangePicker()
            .setTitleText("Pilih Rentang Tanggal Pesanan")
            .build()

        picker.addOnPositiveButtonClickListener { pair ->
            val utcStart = pair.first ?: return@addOnPositiveButtonClickListener
            val utcEnd = pair.second ?: utcStart
            val (startMs, endMs) = FormatUtils.utcPickerMillisToLocalDayRange(utcStart, utcEnd)
            val label = if (FormatUtils.localDayKey(startMs) == FormatUtils.localDayKey(endMs)) {
                FormatUtils.formatShortDate(startMs)
            } else {
                "${FormatUtils.formatShortDate(startMs)} – ${FormatUtils.formatShortDate(endMs)}"
            }
            applyDateFilter(DateFilterMode.CUSTOM_RANGE, startMs, endMs, label)
        }
        picker.show(parentFragmentManager, "ORDER_DATE_RANGE_PICKER")
    }

    private fun applyDateFilter(mode: DateFilterMode, startMs: Long?, endMs: Long?, label: String?) {
        dateFilterMode = mode
        dateStartMs = startMs
        dateEndMs = endMs
        dateFilterLabel = label
        updateDateFilterIndicatorUI()
        refreshOrders()
    }

    private fun updateDateFilterIndicatorUI() {
        val ctx = context ?: return
        val isActive = dateFilterMode != DateFilterMode.ALL && dateStartMs != null && dateEndMs != null
        val darkColor = ContextCompat.getColor(ctx, R.color.primary_dark)
        val surfaceWhite = ContextCompat.getColor(ctx, R.color.surface_white)
        val onDark = ContextCompat.getColor(ctx, R.color.text_on_dark)
        val primaryText = ContextCompat.getColor(ctx, R.color.text_primary)

        if (isActive) {
            binding.btnDateFilterOrder.setCardBackgroundColor(darkColor)
            binding.ivDateFilterOrder.imageTintList = ColorStateList.valueOf(onDark)
            binding.rowActiveDateFilter.visibility = View.VISIBLE
            binding.tvActiveDateFilterLabel.text = "Tanggal: ${dateFilterLabel.orEmpty()}"
        } else {
            binding.btnDateFilterOrder.setCardBackgroundColor(surfaceWhite)
            binding.ivDateFilterOrder.imageTintList = ColorStateList.valueOf(primaryText)
            binding.rowActiveDateFilter.visibility = View.GONE
        }
    }

    private fun selectFilter(status: OrderStatus?) {
        selectedStatus = status
        refreshOrders()
    }

    private fun showOrderAdminFilterDialog() {
        val ctx = context ?: return
        val admins = adminRepo.getAllAdminUsersForFilter()
        val labels = mutableListOf("Semua Admin")
        admins.forEach { admin ->
            val suffix = if (admin.aktif) "" else " (Nonaktif)"
            labels.add("${admin.nama}$suffix")
        }

        MaterialAlertDialogBuilder(ctx)
            .setTitle("Filter Pesanan per Admin")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == 0) {
                    selectedAdminId = null
                    selectedAdminName = null
                } else {
                    val chosen = admins[which - 1]
                    selectedAdminId = chosen.idPengguna
                    selectedAdminName = chosen.nama
                }
                updateOrderAdminFilterUI()
                refreshOrders()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun updateOrderAdminFilterUI() {
        val ctx = context ?: return
        val active = selectedAdminId != null
        binding.btnFilterOrderAdmin.text = if (active) {
            "Admin: ${selectedAdminName.orEmpty()} ▾"
        } else {
            "Admin: Semua Admin ▾"
        }
        binding.btnFilterOrderAdmin.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(ctx, if (active) R.color.accent_gold_light else R.color.surface_white)
        )
        binding.btnFilterOrderAdmin.setTextColor(
            ContextCompat.getColor(ctx, if (active) R.color.accent_gold_text else R.color.text_primary)
        )
    }

    private fun refreshOrders() {
        val ctx = context ?: return
        val allNonDraft = orderRepo.getAllOrdersDetailed(includeDrafts = false)

        val adminFiltered = if (isOwner && selectedAdminId != null) {
            allNonDraft.filter { it.idPengguna == selectedAdminId }
        } else {
            allNonDraft
        }

        val dateFiltered = if (dateStartMs != null && dateEndMs != null) {
            val start = dateStartMs!!
            val end = dateEndMs!!
            adminFiltered.filter { it.waktuDibuat in start..end }
        } else {
            adminFiltered
        }

        binding.chipOrderAll.text = "Semua (${dateFiltered.size})"
        binding.chipOrderReady.text = "Siap Dicek ${dateFiltered.count { it.status == OrderStatus.SIAP_DICEK }}"
        binding.chipOrderWaiting.text = "Menunggu ${dateFiltered.count { it.status == OrderStatus.MENUNGGU_BALASAN }}"
        binding.chipOrderConfirmed.text = "Terkonfirmasi ${dateFiltered.count { it.status == OrderStatus.TERKONFIRMASI }}"
        binding.chipOrderCancelled.text = "Dibatalkan ${dateFiltered.count { it.status == OrderStatus.DIBATALKAN }}"

        updateChipHighlight()

        val statusFiltered = if (selectedStatus != null) {
            dateFiltered.filter { it.status == selectedStatus }
        } else {
            dateFiltered
        }

        val queryLower = searchQuery.lowercase()
        val finalOrders = if (queryLower.isBlank()) {
            statusFiltered
        } else {
            statusFiltered.filter { order ->
                order.kodePesanan.lowercase().contains(queryLower) ||
                    order.namaPelanggan.lowercase().contains(queryLower) ||
                    order.nomorWa.contains(queryLower) ||
                    PhoneWhatsAppUtils.formatDisplayPhone(order.nomorWa).lowercase().contains(queryLower) ||
                    order.itemsSummary.lowercase().contains(queryLower)
            }
        }.sortedByDescending { it.waktuDibuat }

        val container = binding.containerOrdersGrouped
        container.removeAllViews()

        if (finalOrders.isEmpty()) {
            binding.tvEmptyOrders.visibility = View.VISIBLE
            return
        }
        binding.tvEmptyOrders.visibility = View.GONE

        val groupedByDate = LinkedHashMap<String, MutableList<PesananWithItems>>()
        finalOrders.forEach { order ->
            val dayKey = FormatUtils.localDayKey(order.waktuDibuat)
            groupedByDate.getOrPut(dayKey) { mutableListOf() }.add(order)
        }

        var isFirstGroup = true
        groupedByDate.values.forEach { ordersInDay ->
            val groupHeader = TextView(ctx).apply {
                text = FormatUtils.formatDateGroupHeader(ordersInDay.first().waktuDibuat)
                textSize = 12f
                letterSpacing = 0.08f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(ctx, if (isFirstGroup) 10 else 18)
                    bottomMargin = FormatUtils.dp(ctx, 10)
                }
            }
            container.addView(groupHeader)
            isFirstGroup = false

            ordersInDay.forEachIndexed { idx, order ->
                container.addView(buildOrderCard(order, idx > 0))
            }
        }
    }

    private fun updateChipHighlight() {
        val ctx = context ?: return
        val chips = listOf(
            binding.chipOrderAll to null,
            binding.chipOrderReady to OrderStatus.SIAP_DICEK,
            binding.chipOrderWaiting to OrderStatus.MENUNGGU_BALASAN,
            binding.chipOrderConfirmed to OrderStatus.TERKONFIRMASI,
            binding.chipOrderCancelled to OrderStatus.DIBATALKAN
        )
        val darkColor = ContextCompat.getColor(ctx, R.color.primary_dark)
        val onDark = ContextCompat.getColor(ctx, R.color.text_on_dark)
        val secondary = ContextCompat.getColor(ctx, R.color.text_secondary)

        chips.forEach { (chip, status) ->
            if (status == selectedStatus) {
                chip.setBackgroundResource(R.drawable.bg_pill_badge)
                chip.backgroundTintList = ColorStateList.valueOf(darkColor)
                chip.setTextColor(onDark)
                chip.setTypeface(null, Typeface.BOLD)
            } else {
                chip.setBackgroundResource(R.drawable.bg_chip_inactive)
                chip.backgroundTintList = null
                chip.setTextColor(secondary)
                chip.setTypeface(null, Typeface.NORMAL)
            }
        }
    }

    private fun buildOrderCard(order: PesananWithItems, withTopMargin: Boolean): MaterialCardView {
        val ctx = requireContext()
        val card = MaterialCardView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (withTopMargin) topMargin = FormatUtils.dp(ctx, 12)
            }
            radius = FormatUtils.dp(ctx, 16).toFloat()
            cardElevation = 0f
            strokeWidth = FormatUtils.dp(ctx, 1)
            strokeColor = ContextCompat.getColor(ctx, R.color.card_stroke)
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.card_surface))
            isClickable = true
            isFocusable = true
            setOnClickListener { openDetail(order.idPesanan, order.kodePesanan) }
        }

        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = FormatUtils.dp(ctx, 16)
            setPadding(p, p, p, p)
        }

        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tvBuyer = TextView(ctx).apply {
            text = "${order.namaPelanggan} · ${order.kodePesanan}"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val (statusText, statusTextColor, statusBgColor) = statusColors(order)
        val tvBadge = TextView(ctx).apply {
            text = "●  $statusText"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, statusTextColor))
            setBackgroundResource(R.drawable.bg_pill_badge)
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, statusBgColor))
            setPadding(
                FormatUtils.dp(ctx, 10),
                FormatUtils.dp(ctx, 4),
                FormatUtils.dp(ctx, 10),
                FormatUtils.dp(ctx, 4)
            )
        }
        topRow.addView(tvBuyer)
        topRow.addView(tvBadge)
        inner.addView(topRow)

        if (order.isBuyerSuspectedFraud) {
            val tvFraudBadge = TextView(ctx).apply {
                text = "⚠ Terindikasi Penipu"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, R.color.status_red))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.status_red_bg))
                setPadding(
                    FormatUtils.dp(ctx, 10),
                    FormatUtils.dp(ctx, 3),
                    FormatUtils.dp(ctx, 10),
                    FormatUtils.dp(ctx, 3)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(ctx, 6)
                }
            }
            inner.addView(tvFraudBadge)
        }

        val tvPhoneTime = TextView(ctx).apply {
            text = "${PhoneWhatsAppUtils.formatDisplayPhone(order.nomorWa)} · ${FormatUtils.formatTimeShort(order.waktuDibuat)}"
            textSize = 12f
            setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(ctx, 4)
            }
        }
        inner.addView(tvPhoneTime)

        if (isOwner) {
            val tvRecordedBy = TextView(ctx).apply {
                text = "Dicatat oleh: ${order.namaAdmin}"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_gold_text))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(ctx, 3)
                }
            }
            inner.addView(tvRecordedBy)
        }

        val tvItems = TextView(ctx).apply {
            text = order.itemsSummary
            textSize = 13f
            setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(ctx, 8)
            }
        }
        inner.addView(tvItems)

        val bottomRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = FormatUtils.dp(ctx, 12)
            }
        }
        val tvTotal = TextView(ctx).apply {
            text = FormatUtils.formatRupiah(order.totalHarga)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, R.color.accent_gold_text))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        bottomRow.addView(tvTotal)

        if (!isOwner && order.isEditable) {
            val btnEdit = TextView(ctx).apply {
                text = "Edit"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(ctx, R.color.accent_gold_text))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.accent_gold_light))
                setPadding(
                    FormatUtils.dp(ctx, 14),
                    FormatUtils.dp(ctx, 8),
                    FormatUtils.dp(ctx, 14),
                    FormatUtils.dp(ctx, 8)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = FormatUtils.dp(ctx, 8)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    TransitionHelper.startDetailActivity(
                        requireActivity(),
                        Intent(ctx, RecordOrderActivity::class.java)
                            .putExtra(RecordOrderActivity.EXTRA_EDIT_ORDER_ID, order.idPesanan)
                    )
                }
            }
            bottomRow.addView(btnEdit)
        }

        if (!isOwner && order.nomorWa.isNotBlank()) {
            val btnWa = TextView(ctx).apply {
                text = "Chat WA"
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.surface_white))
                setPadding(
                    FormatUtils.dp(ctx, 14),
                    FormatUtils.dp(ctx, 8),
                    FormatUtils.dp(ctx, 14),
                    FormatUtils.dp(ctx, 8)
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val msg = PhoneWhatsAppUtils.buildConfirmationMessage(
                        order.namaPelanggan,
                        order.kodePesanan,
                        order.items,
                        order.totalHarga
                    )
                    PhoneWhatsAppUtils.openWhatsApp(ctx, order.nomorWa, msg)
                }
            }
            bottomRow.addView(btnWa)
        }

        inner.addView(bottomRow)
        card.addView(inner)
        return card
    }

    private fun statusColors(order: PesananWithItems): Triple<String, Int, Int> {
        if (order.isShipped) {
            return Triple("Dikirim", R.color.status_green, R.color.status_green_bg)
        }
        return when (order.status) {
            OrderStatus.SIAP_DICEK -> Triple("Siap Dicek", R.color.status_blue, R.color.status_blue_bg)
            OrderStatus.MENUNGGU_BALASAN -> Triple("Menunggu", R.color.status_warning, R.color.status_warning_bg)
            OrderStatus.TERKONFIRMASI -> Triple("Terkonfirmasi", R.color.status_green, R.color.status_green_bg)
            OrderStatus.DIBATALKAN -> Triple("Dibatalkan", R.color.status_cancel, R.color.status_cancel_bg)
            OrderStatus.DRAFT -> Triple("Draft", R.color.text_secondary, R.color.surface_beige)
        }
    }

    private fun openDetail(orderId: Long, code: String) {
        TransitionHelper.startDetailActivity(
            requireActivity(),
            Intent(requireContext(), OrderDetailActivity::class.java)
                .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, orderId)
                .putExtra("ORDER_CODE", code)
                .putExtra("IS_OWNER", isOwner)
        )
    }

    private enum class DateFilterMode {
        ALL, TODAY, LAST_7_DAYS, CUSTOM_SINGLE, CUSTOM_RANGE
    }

    companion object {
        private const val ARG_IS_OWNER = "IS_OWNER"
        private const val ARG_FILTER_STATUS = "FILTER_STATUS"

        fun newInstance(isOwner: Boolean, filterStatus: String? = null): OrderListFragment {
            return OrderListFragment().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_IS_OWNER, isOwner)
                    if (filterStatus != null) putString(ARG_FILTER_STATUS, filterStatus)
                }
            }
        }
    }
}
