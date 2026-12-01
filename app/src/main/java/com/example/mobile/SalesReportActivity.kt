package com.example.mobile

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.repository.LocalSalesReportRepository
import com.example.mobile.data.repository.SalesReportRepository
import com.example.mobile.databinding.ActivitySalesReportBinding

class SalesReportActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySalesReportBinding
    private val reportRepo: SalesReportRepository = LocalSalesReportRepository.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySalesReportBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupOwnerNav(this, R.id.navReport)

        setupData()
        setupClickListeners()
    }

    private fun setupData() {
        val report = reportRepo.getSalesReportData()
        binding.tvTotalRevenue.text = "Rp ${report.totalRevenueWeek}"
        binding.tvCompletedOrdersCount.text = "${report.completedOrdersWeek} pesanan"
        binding.tvCancelledOrdersCount.text = "${report.cancelledOrdersWeek} pesanan"
    }

    private fun setupClickListeners() {
        val report = reportRepo.getSalesReportData()

        binding.tabThisWeek.setOnClickListener {
            binding.tabThisWeek.setBackgroundResource(R.drawable.bg_pill_badge)
            binding.tabThisWeek.setBackgroundTintList(getColorStateList(R.color.primary_dark))
            binding.tabThisWeek.setTextColor(getColor(R.color.text_on_dark))

            binding.tabThisMonth.background = null
            binding.tabThisMonth.setTextColor(getColor(R.color.text_secondary))

            binding.tvTotalRevenue.text = "Rp ${report.totalRevenueWeek}"
            binding.tvCompletedOrdersCount.text = "${report.completedOrdersWeek} pesanan"
            binding.tvCancelledOrdersCount.text = "${report.cancelledOrdersWeek} pesanan"
        }

        binding.tabThisMonth.setOnClickListener {
            binding.tabThisMonth.setBackgroundResource(R.drawable.bg_pill_badge)
            binding.tabThisMonth.setBackgroundTintList(getColorStateList(R.color.primary_dark))
            binding.tabThisMonth.setTextColor(getColor(R.color.text_on_dark))

            binding.tabThisWeek.background = null
            binding.tabThisWeek.setTextColor(getColor(R.color.text_secondary))

            binding.tvTotalRevenue.text = "Rp ${report.totalRevenueMonth}"
            binding.tvCompletedOrdersCount.text = "${report.completedOrdersMonth} pesanan"
            binding.tvCancelledOrdersCount.text = "${report.cancelledOrdersMonth} pesanan"
        }
    }
}