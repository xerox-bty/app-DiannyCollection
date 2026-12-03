package com.example.mobile

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.PesananWithItems
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.ActivityDashboardAdminBinding
import com.example.mobile.util.FormatUtils

class DashboardAdminActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDashboardAdminBinding
    private val stockRepo: StockRepository = LocalStockRepository.getInstance()
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private var latestDraft: PesananWithItems? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDashboardAdminBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupAdminNav(this, R.id.navHome)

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
        val firstName = currentUser?.name?.split(" ")?.firstOrNull() ?: "Admin"
        binding.tvDateAdmin.text = FormatUtils.todayHeaderDate()
        binding.tvGreetingAdmin.text = "Halo, $firstName"
        binding.tvAvatarAdmin.text = firstName.firstOrNull()?.uppercase() ?: "A"

        val orders = orderRepo.getAllOrdersDetailed(includeDrafts = false)
        binding.tvAdminReadyCount.text = orders.count { it.status == OrderStatus.SIAP_DICEK }.toString()
        binding.tvAdminWaitingCount.text = orders.count { it.status == OrderStatus.MENUNGGU_BALASAN }.toString()
        binding.tvAdminConfirmedCount.text = orders.count { it.status == OrderStatus.TERKONFIRMASI }.toString()

        binding.tvAdminLowStockCount.text = stockRepo.getLowStockCount().toString()
        binding.tvAdminOutStockCount.text = "${stockRepo.getOutStockCount()} habis"

        val drafts = orderRepo.getDraftOrders()
        latestDraft = drafts.firstOrNull()
        val draft = latestDraft
        if (draft == null) {
            binding.cardDraftItem.visibility = View.GONE
            binding.tvDraftEmpty.visibility = View.VISIBLE
            binding.btnViewAllDrafts.text = "Belum ada draft"
        } else {
            binding.cardDraftItem.visibility = View.VISIBLE
            binding.tvDraftEmpty.visibility = View.GONE
            binding.tvDraftCustomerName.text = draft.namaPelanggan
            val summary = if (draft.items.isEmpty()) "belum ada produk" else draft.itemsSummary
            binding.tvDraftStatus.text = "$summary · ${FormatUtils.formatTimeShort(draft.waktuDiperbarui)}"
            binding.btnViewAllDrafts.text = "Lihat semua (${drafts.size})"
        }
    }

    private fun setupClickListeners() {
        binding.tvAvatarAdmin.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java).putExtra("IS_OWNER", false))
        }

        binding.btnStartRecord.setOnClickListener {
            startActivity(Intent(this, RecordOrderActivity::class.java))
        }

        binding.btnModeLive.setOnClickListener {
            startActivity(Intent(this, RecordOrderActivity::class.java))
        }

        binding.cardDraftItem.setOnClickListener {
            val draft = latestDraft
            val intent = Intent(this, RecordOrderActivity::class.java)
            if (draft != null) {
                intent.putExtra(RecordOrderActivity.EXTRA_DRAFT_ORDER_ID, draft.idPesanan)
            }
            startActivity(intent)
        }

        binding.btnViewAllDrafts.setOnClickListener {
            showAllDraftsDialog()
        }

        binding.cardReadyToCheck.setOnClickListener {
            startActivity(
                Intent(this, OrderListActivity::class.java)
                    .putExtra("IS_OWNER", false)
                    .putExtra("FILTER_STATUS", "READY")
            )
        }

        binding.cardWaiting.setOnClickListener {
            startActivity(
                Intent(this, OrderListActivity::class.java)
                    .putExtra("IS_OWNER", false)
                    .putExtra("FILTER_STATUS", "WAITING")
            )
        }

        binding.cardConfirmed.setOnClickListener {
            startActivity(
                Intent(this, OrderListActivity::class.java)
                    .putExtra("IS_OWNER", false)
                    .putExtra("FILTER_STATUS", "CONFIRMED")
            )
        }

        binding.cardLowStock.setOnClickListener {
            startActivity(Intent(this, MonitorStockActivity::class.java).putExtra("IS_OWNER", false))
        }
    }

    private fun showAllDraftsDialog() {
        val drafts = orderRepo.getDraftOrders()
        if (drafts.isEmpty()) {
            Toast.makeText(this, "Belum ada draft pesanan tersimpan.", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = drafts.map { draft ->
            val info = if (draft.items.isEmpty()) "belum ada produk" else draft.itemsSummary
            "${draft.namaPelanggan} — $info"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Draft Pesanan Live (${drafts.size})")
            .setItems(labels) { _, which ->
                val selected = drafts[which]
                startActivity(
                    Intent(this, RecordOrderActivity::class.java)
                        .putExtra(RecordOrderActivity.EXTRA_DRAFT_ORDER_ID, selected.idPesanan)
                )
            }
            .setNegativeButton("Tutup", null)
            .show()
    }
}
