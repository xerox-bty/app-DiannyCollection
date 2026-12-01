package com.example.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.databinding.ActivityOrderDetailBinding

class OrderDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOrderDetailBinding
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private var isOwner = false
    private var orderStatus = "Siap Dicek"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOrderDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = intent.getBooleanExtra("IS_OWNER", false)
        val code = intent.getStringExtra("ORDER_CODE") ?: "#DC-0412"

        setupData(code)
        setupRoleAndStatusUI()
        setupClickListeners()
    }

    private fun setupData(code: String) {
        val order = orderRepo.getOrderByCode(code)
        if (order != null) {
            orderStatus = order.status
            binding.tvOrderCode.text = order.code
            binding.tvDetailBuyerName.text = order.buyerName
            binding.tvDetailBuyerPhone.text = order.buyerPhone
            binding.tvDetailOrderDate.text = "Rabu, 11 Nov 2026 · ${order.timeOrDate}"
            binding.tvShippingExpedition.text = "Ekspedisi: ${order.expedition}"
            binding.tvShippingAddress.text = "Alamat: ${order.address}"
            binding.tvPaymentMethod.text = "Pembayaran: ${order.paymentMethod}"
            binding.tvGrandTotal.text = "Rp ${order.totalAmount}"
        }
    }

    private fun setupRoleAndStatusUI() {
        if (isOwner) {
            binding.btnChatBuyer.visibility = View.GONE
            binding.btnCheckWa.visibility = View.GONE
            binding.btnMarkConfirmed.visibility = View.GONE
            binding.btnCancelOrder.visibility = View.GONE
        } else {
            binding.btnChatBuyer.visibility = View.VISIBLE
            when (orderStatus) {
                "Siap Dicek" -> {
                    binding.tvDetailStatusBadge.text = "●  Siap Dicek"
                    binding.btnCheckWa.visibility = View.VISIBLE
                    binding.btnMarkConfirmed.visibility = View.GONE
                    binding.btnCancelOrder.visibility = View.VISIBLE
                }
                "Menunggu Balasan" -> {
                    binding.tvDetailStatusBadge.text = "●  Menunggu"
                    binding.btnCheckWa.visibility = View.GONE
                    binding.btnMarkConfirmed.visibility = View.VISIBLE
                    binding.btnCancelOrder.visibility = View.VISIBLE
                }
                "Terkonfirmasi" -> {
                    binding.tvDetailStatusBadge.text = "●  Terkonfirmasi"
                    binding.btnCheckWa.visibility = View.GONE
                    binding.btnMarkConfirmed.visibility = View.GONE
                    binding.btnCancelOrder.visibility = View.GONE
                }
                else -> {
                    binding.btnCheckWa.visibility = View.GONE
                    binding.btnMarkConfirmed.visibility = View.GONE
                    binding.btnCancelOrder.visibility = View.GONE
                }
            }
        }
    }

    private fun setupClickListeners() {
        binding.btnBackOrderDetail.setOnClickListener { finish() }

        binding.btnChatBuyer.setOnClickListener {
            val phone = binding.tvDetailBuyerPhone.text.toString()
            openWhatsApp(phone, "Halo Sis ${binding.tvDetailBuyerName.text}, mengenai pesanan ${binding.tvOrderCode.text}...")
        }

        binding.btnCheckWa.setOnClickListener {
            val phone = binding.tvDetailBuyerPhone.text.toString()
            openWhatsApp(phone, "Halo Sis ${binding.tvDetailBuyerName.text}, pesanan ${binding.tvOrderCode.text} sudah siap dicek ya!")
            orderStatus = "Menunggu Balasan"
            setupRoleAndStatusUI()
        }

        binding.btnMarkConfirmed.setOnClickListener {
            orderStatus = "Terkonfirmasi"
            setupRoleAndStatusUI()
        }

        binding.btnCancelOrder.setOnClickListener {
            finish()
        }
    }

    private fun openWhatsApp(phone: String, message: String) {
        val cleanPhone = phone.replace("[^0-9+]".toRegex(), "")
        val formattedPhone = if (cleanPhone.startsWith("0")) "62" + cleanPhone.substring(1) else cleanPhone
        val intent = Intent(Intent.ACTION_VIEW)
        intent.data = Uri.parse("https://api.whatsapp.com/send?phone=$formattedPhone&text=${Uri.encode(message)}")
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // Fallback
        }
    }
}