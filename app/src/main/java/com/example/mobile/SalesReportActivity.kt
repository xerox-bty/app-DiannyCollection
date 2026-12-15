package com.example.mobile

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.mobile.data.model.AdminSalesStat
import com.example.mobile.data.model.DailySalesPoint
import com.example.mobile.data.model.DetailedSalesReport
import com.example.mobile.data.model.TopProductStat
import com.example.mobile.data.repository.AdminAccountRepository
import com.example.mobile.data.repository.LocalAdminAccountRepository
import com.example.mobile.data.repository.LocalSalesReportRepository
import com.example.mobile.data.repository.SalesReportRepository
import com.example.mobile.databinding.ActivitySalesReportBinding
import com.example.mobile.util.FormatUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SalesReportActivity : BaseActivity() {

    private lateinit var binding: ActivitySalesReportBinding
    private val reportRepo: SalesReportRepository = LocalSalesReportRepository.getInstance()
    private val adminRepo: AdminAccountRepository = LocalAdminAccountRepository.getInstance()
    private var isMonthly: Boolean = false
    private var selectedAdminId: Long? = null
    private var selectedAdminName: String? = null
    private var latestReport: DetailedSalesReport? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySalesReportBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupOwnerNav(this, R.id.navReport)

        setupClickListeners()
        refreshReport()
    }

    override fun onResume() {
        super.onResume()
        refreshReport()
    }

    private fun setupClickListeners() {
        binding.tabThisWeek.setOnClickListener {
            isMonthly = false
            renderSelectedPeriod()
        }

        binding.tabThisMonth.setOnClickListener {
            isMonthly = true
            renderSelectedPeriod()
        }

        binding.btnFilterReportAdmin.setOnClickListener {
            showAdminFilterDialog()
        }
    }

    private fun showAdminFilterDialog() {
        val admins = adminRepo.getAllAdminUsersForFilter()
        val labels = mutableListOf("Semua Admin")
        admins.forEach { admin ->
            val statusSuffix = if (admin.aktif) "" else " (Nonaktif)"
            labels.add("${admin.nama}$statusSuffix")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Filter Laporan per Admin")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == 0) {
                    selectedAdminId = null
                    selectedAdminName = null
                } else {
                    val chosen = admins[which - 1]
                    selectedAdminId = chosen.idPengguna
                    selectedAdminName = chosen.nama
                }
                updateAdminFilterButtonUI()
                refreshReport()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun updateAdminFilterButtonUI() {
        val active = selectedAdminId != null
        val shortName = selectedAdminName?.split(" ")?.firstOrNull().orEmpty()
        binding.btnFilterReportAdmin.text = if (active) "$shortName ▾" else "Semua Admin ▾"
        binding.btnFilterReportAdmin.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, if (active) R.color.accent_gold_light else R.color.surface_white)
        )
        binding.btnFilterReportAdmin.setTextColor(
            ContextCompat.getColor(this, if (active) R.color.accent_gold_text else R.color.text_primary)
        )
    }

    private fun refreshReport() {
        updateAdminFilterButtonUI()
        latestReport = reportRepo.getDetailedSalesReport(selectedAdminId)
        renderSelectedPeriod()
    }

    private fun renderSelectedPeriod() {
        val report = latestReport ?: return
        val darkColor = ContextCompat.getColor(this, R.color.primary_dark)
        val onDark = ContextCompat.getColor(this, R.color.text_on_dark)
        val secondary = ContextCompat.getColor(this, R.color.text_secondary)
        val adminSuffix = selectedAdminName?.let { " · ${it.uppercase()}" }.orEmpty()

        if (!isMonthly) {
            binding.tabThisWeek.setBackgroundResource(R.drawable.bg_pill_badge)
            binding.tabThisWeek.backgroundTintList = ColorStateList.valueOf(darkColor)
            binding.tabThisWeek.setTextColor(onDark)
            binding.tabThisWeek.setTypeface(null, Typeface.BOLD)

            binding.tabThisMonth.background = null
            binding.tabThisMonth.setTextColor(secondary)
            binding.tabThisMonth.setTypeface(null, Typeface.NORMAL)

            binding.tvReportSummaryLabel.text = "TOTAL PENJUALAN MINGGU INI$adminSuffix"
            binding.tvTotalRevenue.text = FormatUtils.formatRupiah(report.totalRevenueWeek)
            binding.tvCompletedOrdersCount.text = "${report.completedOrdersWeek} pesanan"
            binding.tvCancelledOrdersCount.text = "${report.cancelledOrdersWeek} pesanan"
            renderSalesByAdmin(report.adminStatsWeek)
            renderTopProducts(report.topProductsWeek)
        } else {
            binding.tabThisMonth.setBackgroundResource(R.drawable.bg_pill_badge)
            binding.tabThisMonth.backgroundTintList = ColorStateList.valueOf(darkColor)
            binding.tabThisMonth.setTextColor(onDark)
            binding.tabThisMonth.setTypeface(null, Typeface.BOLD)

            binding.tabThisWeek.background = null
            binding.tabThisWeek.setTextColor(secondary)
            binding.tabThisWeek.setTypeface(null, Typeface.NORMAL)

            binding.tvReportSummaryLabel.text = "TOTAL PENJUALAN BULAN INI$adminSuffix"
            binding.tvTotalRevenue.text = FormatUtils.formatRupiah(report.totalRevenueMonth)
            binding.tvCompletedOrdersCount.text = "${report.completedOrdersMonth} pesanan"
            binding.tvCancelledOrdersCount.text = "${report.cancelledOrdersMonth} pesanan"
            renderSalesByAdmin(report.adminStatsMonth)
            renderTopProducts(report.topProductsMonth)
        }

        renderBarChart(report.dailyTrendWeek)
    }

    private fun renderSalesByAdmin(stats: List<AdminSalesStat>) {
        val container = binding.containerSalesByAdmin
        container.removeAllViews()
        if (stats.isEmpty()) {
            val tvEmpty = TextView(this).apply {
                text = "Belum ada penjualan admin tercatat pada periode ini."
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(this@SalesReportActivity, R.color.text_hint_on_light))
            }
            container.addView(tvEmpty)
            return
        }

        stats.forEachIndexed { idx, stat ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (selectedAdminId == stat.idPengguna) {
                        selectedAdminId = null
                        selectedAdminName = null
                    } else {
                        selectedAdminId = stat.idPengguna
                        selectedAdminName = stat.namaAdmin
                    }
                    refreshReport()
                }
            }

            val avatarSize = FormatUtils.dp(this, 36)
            val tvAvatar = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize)
                text = stat.namaAdmin.firstOrNull()?.uppercase() ?: "A"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_avatar_circle)
                backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(
                        this@SalesReportActivity,
                        if (idx == 0) R.color.accent_gold_light else R.color.surface_white
                    )
                )
                setTextColor(
                    ContextCompat.getColor(
                        this@SalesReportActivity,
                        if (idx == 0) R.color.accent_gold_text else R.color.text_primary
                    )
                )
            }

            val colInfo = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = FormatUtils.dp(this@SalesReportActivity, 12)
                    marginEnd = FormatUtils.dp(this@SalesReportActivity, 10)
                }
            }
            val tvName = TextView(this).apply {
                text = stat.namaAdmin
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@SalesReportActivity, R.color.text_primary))
            }
            val tvDetail = TextView(this).apply {
                text = "${stat.jumlahPesanan} pesanan · ${stat.totalProdukTerjual} produk terjual"
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@SalesReportActivity, R.color.text_secondary))
            }
            colInfo.addView(tvName)
            colInfo.addView(tvDetail)

            val tvOmzet = TextView(this).apply {
                text = FormatUtils.formatRupiah(stat.totalOmzet)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@SalesReportActivity, R.color.accent_gold_text))
            }

            row.addView(tvAvatar)
            row.addView(colInfo)
            row.addView(tvOmzet)
            container.addView(row)

            if (idx < stats.lastIndex) {
                container.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        FormatUtils.dp(this@SalesReportActivity, 1)
                    ).apply {
                        topMargin = FormatUtils.dp(this@SalesReportActivity, 12)
                        bottomMargin = FormatUtils.dp(this@SalesReportActivity, 12)
                    }
                    setBackgroundColor(ContextCompat.getColor(this@SalesReportActivity, R.color.divider_stroke))
                })
            }
        }
    }

    private fun renderBarChart(points: List<DailySalesPoint>) {
        val chartRow = binding.cardBarChart.getChildAt(0) as? LinearLayout ?: return
        chartRow.removeAllViews()

        val maxRevenue = points.maxOfOrNull { it.revenue }?.coerceAtLeast(1L) ?: 1L
        val maxBarPx = FormatUtils.dp(this, 110)
        val minBarPx = FormatUtils.dp(this, 10)

        points.forEachIndexed { index, point ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            }
            val barHeight = if (point.revenue <= 0L) {
                minBarPx
            } else {
                ((point.revenue.toDouble() / maxRevenue.toDouble()) * maxBarPx).toInt().coerceAtLeast(minBarPx)
            }
            val isPeak = point.revenue == maxRevenue && point.revenue > 0L
            val isToday = index == points.lastIndex
            val barColorRes = when {
                isPeak -> R.color.accent_gold
                isToday -> R.color.primary_dark
                else -> R.color.text_hint
            }
            val barView = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(FormatUtils.dp(this@SalesReportActivity, 16), barHeight)
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this@SalesReportActivity, barColorRes))
            }
            val label = TextView(this).apply {
                text = point.dayLabel
                textSize = 12f
                setTextColor(
                    ContextCompat.getColor(
                        this@SalesReportActivity,
                        if (isPeak || isToday) R.color.text_primary else R.color.text_secondary
                    )
                )
                if (isPeak || isToday) setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(this@SalesReportActivity, 8)
                }
            }
            col.addView(barView)
            col.addView(label)
            chartRow.addView(col)
        }
    }

    private fun renderTopProducts(items: List<TopProductStat>) {
        binding.containerTopProducts.removeAllViews()
        if (items.isEmpty()) {
            val tvEmpty = TextView(this).apply {
                text = "Belum ada penjualan tercatat pada periode ini."
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(this@SalesReportActivity, R.color.text_hint_on_light))
            }
            binding.containerTopProducts.addView(tvEmpty)
            return
        }

        items.forEachIndexed { idx, stat ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val rankSize = FormatUtils.dp(this, 28)
            val tvRank = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(rankSize, rankSize)
                text = (idx + 1).toString()
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(
                        this@SalesReportActivity,
                        if (idx == 0) R.color.primary_dark else R.color.surface_white
                    )
                )
                setTextColor(
                    ContextCompat.getColor(
                        this@SalesReportActivity,
                        if (idx == 0) R.color.text_on_dark else R.color.text_primary
                    )
                )
            }

            val colInfo = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = FormatUtils.dp(this@SalesReportActivity, 12)
                    marginEnd = FormatUtils.dp(this@SalesReportActivity, 12)
                }
            }
            val tvName = TextView(this).apply {
                text = stat.namaProduk
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@SalesReportActivity, R.color.text_primary))
            }
            val tvQty = TextView(this).apply {
                text = "Terjual ${stat.totalTerjual} pcs"
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@SalesReportActivity, R.color.text_secondary))
            }
            colInfo.addView(tvName)
            colInfo.addView(tvQty)

            val tvRev = TextView(this).apply {
                text = FormatUtils.formatRupiah(stat.totalOmzet)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@SalesReportActivity, R.color.accent_gold_text))
            }

            row.addView(tvRank)
            row.addView(colInfo)
            row.addView(tvRev)
            binding.containerTopProducts.addView(row)

            if (idx < items.lastIndex) {
                binding.containerTopProducts.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        FormatUtils.dp(this@SalesReportActivity, 1)
                    ).apply {
                        topMargin = FormatUtils.dp(this@SalesReportActivity, 14)
                        bottomMargin = FormatUtils.dp(this@SalesReportActivity, 14)
                    }
                    setBackgroundColor(ContextCompat.getColor(this@SalesReportActivity, R.color.divider_stroke))
                })
            }
        }
    }
}
