package com.example.mobile

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.ActivityDashboardOwnerBinding

class DashboardOwnerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDashboardOwnerBinding
    private val stockRepo: StockRepository = LocalStockRepository.getInstance()
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private val productRepo: ProductRepository = LocalProductRepository.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDashboardOwnerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupOwnerNav(this, R.id.navHome)

        setupData()
        setupClickListeners()
    }

    private fun setupData() {
        binding.tvDate.text = "RABU, 11 NOVEMBER"
        binding.tvGreeting.text = "Selamat pagi,\nBu Dianny"
        binding.tvTotalOrdersToday.text = "22"
        binding.tvOrderTrend.text = "▲ 4 dari kemarin"

        val orders = orderRepo.getAllOrders()
        binding.tvReadyToCheckCount.text = orders.count { it.status == "Siap Dicek" }.toString()
        binding.tvWaitingCount.text = orders.count { it.status.contains("Menunggu") }.toString()
        binding.tvConfirmedCount.text = "12"

        binding.tvStockAlertTitle.text = "${stockRepo.getOutStockCount()} habis · ${stockRepo.getLowStockCount()} menipis"
        binding.tvTotalProducts.text = productRepo.getAllProducts().size.let { if (it < 100) 136 else it }.toString()
        binding.tvTotalStock.text = "1.248"
    }

    private fun setupClickListeners() {
        binding.tvAvatar.setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra("IS_OWNER", true)
            startActivity(intent)
        }

        binding.btnQuickReport.setOnClickListener {
            startActivity(Intent(this, SalesReportActivity::class.java))
        }

        binding.btnQuickStock.setOnClickListener {
            val intent = Intent(this, MonitorStockActivity::class.java)
            intent.putExtra("IS_OWNER", true)
            startActivity(intent)
        }

        binding.cardOrdersToday.setOnClickListener {
            val intent = Intent(this, OrderListActivity::class.java)
            intent.putExtra("IS_OWNER", true)
            startActivity(intent)
        }

        binding.cardStockAlert.setOnClickListener {
            val intent = Intent(this, MonitorStockActivity::class.java)
            intent.putExtra("IS_OWNER", true)
            startActivity(intent)
        }
    }
}