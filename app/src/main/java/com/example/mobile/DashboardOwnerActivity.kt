package com.example.mobile

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.ActivityDashboardOwnerBinding
import com.example.mobile.util.FormatUtils
import java.util.Calendar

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

        setupClickListeners()
        refreshDashboardData()
    }

    override fun onResume() {
        super.onResume()
        refreshDashboardData()
        ApiSyncManager.pullAllFromServer { synced ->
            if (synced && !isFinishing) refreshDashboardData()
        }
    }

    private fun refreshDashboardData() {
        val currentUser = SessionManager.getInstance().getCurrentUser()
        val displayName = currentUser?.name ?: "Bu Dianny"
        binding.tvDate.text = FormatUtils.todayHeaderDate()
        binding.tvGreeting.text = "Selamat datang,\n$displayName"
        binding.tvAvatar.text = displayName.firstOrNull()?.uppercase() ?: "D"

        val orders = orderRepo.getAllOrdersDetailed(includeDrafts = false)
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val startOfYesterday = startOfToday - 86_400_000L

        val todayCount = orders.count { it.waktuDibuat >= startOfToday }
        val yesterdayCount = orders.count { it.waktuDibuat in startOfYesterday until startOfToday }
        val diff = todayCount - yesterdayCount
        val trendText = when {
            diff > 0 -> "▲ $diff dari kemarin"
            diff < 0 -> "▼ ${-diff} dari kemarin"
            else -> "● Sama dengan kemarin"
        }

        binding.tvTotalOrdersToday.text = todayCount.toString()
        binding.tvOrderTrend.text = trendText

        binding.tvReadyToCheckCount.text = orders.count { it.status == OrderStatus.SIAP_DICEK }.toString()
        binding.tvWaitingCount.text = orders.count { it.status == OrderStatus.MENUNGGU_BALASAN }.toString()
        binding.tvConfirmedCount.text = orders.count { it.status == OrderStatus.TERKONFIRMASI }.toString()

        binding.tvStockAlertTitle.text =
            "${stockRepo.getOutStockCount()} habis · ${stockRepo.getLowStockCount()} menipis"
        binding.tvTotalProducts.text = FormatUtils.formatNumber(productRepo.getAllProductsWithVariants().size)
        binding.tvTotalStock.text = FormatUtils.formatNumber(stockRepo.getTotalStock())
    }

    private fun setupClickListeners() {
        binding.tvAvatar.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java).putExtra("IS_OWNER", true))
        }

        binding.btnQuickReport.setOnClickListener {
            startActivity(Intent(this, SalesReportActivity::class.java))
        }

        binding.btnQuickStock.setOnClickListener {
            startActivity(Intent(this, MonitorStockActivity::class.java).putExtra("IS_OWNER", true))
        }

        binding.cardOrdersToday.setOnClickListener {
            startActivity(Intent(this, OrderListActivity::class.java).putExtra("IS_OWNER", true))
        }

        binding.cardStockAlert.setOnClickListener {
            startActivity(Intent(this, MonitorStockActivity::class.java).putExtra("IS_OWNER", true))
        }
    }
}
