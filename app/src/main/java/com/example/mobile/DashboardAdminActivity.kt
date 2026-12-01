package com.example.mobile

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.ActivityDashboardAdminBinding

class DashboardAdminActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDashboardAdminBinding
    private val stockRepo: StockRepository = LocalStockRepository.getInstance()
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDashboardAdminBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupAdminNav(this, R.id.navHome)

        setupData()
        setupClickListeners()
    }

    private fun setupData() {
        binding.tvDateAdmin.text = "RABU, 11 NOVEMBER"
        binding.tvGreetingAdmin.text = "Halo, Anni"

        val orders = orderRepo.getAllOrders()
        binding.tvAdminReadyCount.text = orders.count { it.status == "Siap Dicek" }.toString()
        binding.tvAdminWaitingCount.text = orders.count { it.status.contains("Menunggu") }.toString()
        binding.tvAdminConfirmedCount.text = "12"

        binding.tvAdminLowStockCount.text = stockRepo.getLowStockCount().toString()
        binding.tvAdminOutStockCount.text = "${stockRepo.getOutStockCount()} habis"

        binding.tvDraftCustomerName.text = "Ketut"
        binding.tvDraftStatus.text = "belum ada produk"
    }

    private fun setupClickListeners() {
        binding.tvAvatarAdmin.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        binding.btnStartRecord.setOnClickListener {
            startActivity(Intent(this, RecordOrderActivity::class.java))
        }

        binding.btnViewAllDrafts.setOnClickListener {
            startActivity(Intent(this, RecordOrderActivity::class.java))
        }

        binding.cardDraftItem.setOnClickListener {
            startActivity(Intent(this, RecordOrderActivity::class.java))
        }

        binding.btnModeLive.setOnClickListener {
            startActivity(Intent(this, RecordOrderActivity::class.java))
        }

        binding.cardReadyToCheck.setOnClickListener {
            val intent = Intent(this, OrderListActivity::class.java)
            intent.putExtra("FILTER_STATUS", "READY")
            startActivity(intent)
        }

        binding.cardWaiting.setOnClickListener {
            val intent = Intent(this, OrderListActivity::class.java)
            intent.putExtra("FILTER_STATUS", "WAITING")
            startActivity(intent)
        }

        binding.cardConfirmed.setOnClickListener {
            val intent = Intent(this, OrderListActivity::class.java)
            intent.putExtra("FILTER_STATUS", "CONFIRMED")
            startActivity(intent)
        }

        binding.cardLowStock.setOnClickListener {
            startActivity(Intent(this, MonitorStockActivity::class.java))
        }
    }
}