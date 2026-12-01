package com.example.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.databinding.ActivityOrderListBinding

class OrderListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOrderListBinding
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private var isOwner = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOrderListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = intent.getBooleanExtra("IS_OWNER", false)
        BottomNavHelper.setupSharedNav(this, isOwner, R.id.navOrders)

        setupData()
        setupClickListeners()
    }

    private fun setupData() {
        val orders = orderRepo.getAllOrders()
        if (orders.isNotEmpty()) {
            binding.tvBuyerName1.text = orders[0].buyerName
            binding.tvPhoneTime1.text = "${orders[0].buyerPhone} · ${orders[0].timeOrDate}"
            binding.tvItemsOrder1.text = orders[0].itemsSummary
            binding.tvTotalOrder1.text = "Rp ${orders[0].totalAmount}"

            if (orders.size > 1) {
                binding.tvBuyerName2.text = orders[1].buyerName
                binding.tvPhoneTime2.text = "${orders[1].buyerPhone} · ${orders[1].timeOrDate}"
                binding.tvItemsOrder2.text = orders[1].itemsSummary
                binding.tvTotalOrder2.text = "Rp ${orders[1].totalAmount}"
            }

            if (orders.size > 2) {
                binding.tvBuyerName3.text = orders[2].buyerName
                binding.tvPhoneTime3.text = orders[2].timeOrDate
                binding.tvItemsOrder3.text = orders[2].itemsSummary
                binding.tvTotalOrder3.text = "Rp ${orders[2].totalAmount}"
            }
        }

        if (isOwner) {
            binding.btnChatOrder1.visibility = View.GONE
            binding.btnChatOrder2.visibility = View.GONE
            binding.btnChatOrder3.visibility = View.GONE
        }
    }

    private fun setupClickListeners() {
        binding.btnSearchOrder.setOnClickListener {
            binding.etSearchOrder.visibility = if (binding.etSearchOrder.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        binding.cardOrder1.setOnClickListener { openDetail("#DC-0412") }
        binding.cardOrder2.setOnClickListener { openDetail("#DC-0413") }
        binding.cardOrder3.setOnClickListener { openDetail("#DC-0414") }

        binding.btnChatOrder1.setOnClickListener { openWhatsApp("+6281234567890") }
        binding.btnChatOrder2.setOnClickListener { openWhatsApp("+6285712345678") }
        binding.btnChatOrder3.setOnClickListener { openWhatsApp("+6281987654321") }

        binding.chipOrderAll.setOnClickListener { filterOrders("Semua") }
        binding.chipOrderReady.setOnClickListener { filterOrders("Siap Dicek") }
        binding.chipOrderWaiting.setOnClickListener { filterOrders("Menunggu Balasan") }
        binding.chipOrderConfirmed.setOnClickListener { filterOrders("Terkonfirmasi") }
        binding.chipOrderCancelled.setOnClickListener { filterOrders("Dibatalkan") }
    }

    private fun filterOrders(status: String) {
        val filtered = orderRepo.getOrdersByStatus(status)
        if (filtered.isEmpty()) {
            binding.tvEmptyOrders.visibility = View.VISIBLE
            binding.cardOrder1.visibility = View.GONE
            binding.cardOrder2.visibility = View.GONE
            binding.cardOrder3.visibility = View.GONE
        } else {
            binding.tvEmptyOrders.visibility = View.GONE
            binding.cardOrder1.visibility = View.VISIBLE
            binding.cardOrder2.visibility = View.VISIBLE
            binding.cardOrder3.visibility = View.VISIBLE
        }
    }

    private fun openDetail(code: String) {
        val intent = Intent(this, OrderDetailActivity::class.java)
        intent.putExtra("ORDER_CODE", code)
        intent.putExtra("IS_OWNER", isOwner)
        startActivity(intent)
    }

    private fun openWhatsApp(phone: String) {
        val intent = Intent(Intent.ACTION_VIEW)
        intent.data = Uri.parse("https://api.whatsapp.com/send?phone=$phone")
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // Fallback
        }
    }
}