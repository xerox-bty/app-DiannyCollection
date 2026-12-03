package com.example.mobile

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.PesananWithItems
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.databinding.ActivityOrderDetailBinding
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.PhoneWhatsAppUtils

class OrderDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOrderDetailBinding
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private var isOwner: Boolean = false
    private var orderId: Long = -1L
    private var orderCode: String = ""
    private var currentOrder: PesananWithItems? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOrderDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = BottomNavHelper.resolveIsOwner(this)
        orderId = intent.getLongExtra(EXTRA_ORDER_ID, -1L)
        orderCode = intent.getStringExtra("ORDER_CODE").orEmpty()

        setupClickListeners()
        loadOrder()
    }

    override fun onResume() {
        super.onResume()
        loadOrder()
    }

    private fun loadOrder() {
        val loaded = when {
            orderId > 0L -> orderRepo.getOrderDetailedById(orderId)
            orderCode.isNotBlank() -> orderRepo.getOrderDetailedByCode(orderCode)
            else -> orderRepo.getAllOrdersDetailed(includeDrafts = false).firstOrNull()
        }
        if (loaded == null) {
            Toast.makeText(this, "Detail pesanan tidak ditemukan.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        currentOrder = loaded
        orderId = loaded.idPesanan
        orderCode = loaded.kodePesanan

        bindOrderData(loaded)
        bindRoleAndStatusUI(loaded.status)
    }

    private fun bindOrderData(order: PesananWithItems) {
        binding.tvOrderCode.text = order.kodePesanan
        binding.tvDetailBuyerName.text = order.namaPelanggan
        binding.tvDetailBuyerPhone.text = PhoneWhatsAppUtils.formatDisplayPhone(order.nomorWa)
        binding.tvDetailOrderDate.text = FormatUtils.formatFullDateTime(order.waktuDibuat)
        binding.tvShippingExpedition.text = "Ekspedisi: ${order.ekspedisi ?: "Belum dipilih"}"
        binding.tvShippingAddress.text = "Alamat: ${order.alamat ?: "Belum diisi (opsional)"}"
        binding.tvPaymentMethod.text = "Pembayaran: ${order.metodeBayar ?: "Belum dipilih"}"
        binding.tvGrandTotal.text = FormatUtils.formatRupiah(order.totalHarga)

        binding.containerOrderItems.removeAllViews()
        order.items.forEachIndexed { idx, item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = FormatUtils.dp(this@OrderDetailActivity, 8)
                }
            }
            val tvName = TextView(this).apply {
                text = item.displayLabel
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@OrderDetailActivity, R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = FormatUtils.dp(this@OrderDetailActivity, 8)
                }
            }
            val tvPrice = TextView(this).apply {
                text = "${item.jumlah}× ${FormatUtils.formatRupiah(item.hargaSatuan)}"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@OrderDetailActivity, R.color.text_primary))
            }
            row.addView(tvName)
            row.addView(tvPrice)
            binding.containerOrderItems.addView(row)
        }
    }

    private fun bindRoleAndStatusUI(status: OrderStatus) {
        val (badgeText, textColorRes, bgColorRes) = when (status) {
            OrderStatus.SIAP_DICEK -> Triple("●  Siap Dicek", R.color.status_blue, R.color.status_blue_bg)
            OrderStatus.MENUNGGU_BALASAN -> Triple("●  Menunggu Balasan", R.color.status_warning, R.color.status_warning_bg)
            OrderStatus.TERKONFIRMASI -> Triple("●  Terkonfirmasi", R.color.status_green, R.color.status_green_bg)
            OrderStatus.DIBATALKAN -> Triple("●  Dibatalkan", R.color.status_cancel, R.color.status_cancel_bg)
            OrderStatus.DRAFT -> Triple("●  Draft", R.color.text_secondary, R.color.surface_beige)
        }
        binding.tvDetailStatusBadge.text = badgeText
        binding.tvDetailStatusBadge.setTextColor(ContextCompat.getColor(this, textColorRes))
        binding.tvDetailStatusBadge.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, bgColorRes))

        if (isOwner) {
            binding.btnChatBuyer.visibility = View.GONE
            binding.btnCheckWa.visibility = View.GONE
            binding.btnMarkConfirmed.visibility = View.GONE
            binding.btnCancelOrder.visibility = View.GONE
            return
        }

        binding.btnChatBuyer.visibility = View.VISIBLE
        when (status) {
            OrderStatus.SIAP_DICEK -> {
                binding.btnCheckWa.visibility = View.VISIBLE
                binding.btnMarkConfirmed.visibility = View.GONE
                binding.btnCancelOrder.visibility = View.VISIBLE
            }
            OrderStatus.MENUNGGU_BALASAN -> {
                binding.btnCheckWa.visibility = View.GONE
                binding.btnMarkConfirmed.visibility = View.VISIBLE
                binding.btnCancelOrder.visibility = View.VISIBLE
            }
            OrderStatus.TERKONFIRMASI, OrderStatus.DIBATALKAN, OrderStatus.DRAFT -> {
                binding.btnCheckWa.visibility = View.GONE
                binding.btnMarkConfirmed.visibility = View.GONE
                binding.btnCancelOrder.visibility = View.GONE
            }
        }
    }

    private fun setupClickListeners() {
        binding.btnBackOrderDetail.setOnClickListener { finish() }

        binding.cardOrderStatusInfo.setOnClickListener {
            if (!isOwner) {
                showEditShippingDialog()
            }
        }

        binding.btnChatBuyer.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            val msg = PhoneWhatsAppUtils.buildConfirmationMessage(
                order.namaPelanggan,
                order.kodePesanan,
                order.items,
                order.totalHarga
            )
            PhoneWhatsAppUtils.openWhatsApp(this, order.nomorWa, msg)
        }

        binding.btnCheckWa.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            val msg = PhoneWhatsAppUtils.buildConfirmationMessage(
                order.namaPelanggan,
                order.kodePesanan,
                order.items,
                order.totalHarga
            )
            orderRepo.updateOrderStatus(order.idPesanan, OrderStatus.MENUNGGU_BALASAN)
                .onSuccess {
                    Toast.makeText(this, "Status diubah ke Menunggu Balasan.", Toast.LENGTH_SHORT).show()
                    loadOrder()
                    PhoneWhatsAppUtils.openWhatsApp(this, order.nomorWa, msg)
                }
                .onFailure { err ->
                    Toast.makeText(this, err.message ?: "Gagal memperbarui status.", Toast.LENGTH_SHORT).show()
                }
        }

        binding.btnMarkConfirmed.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            orderRepo.updateOrderStatus(order.idPesanan, OrderStatus.TERKONFIRMASI)
                .onSuccess {
                    Toast.makeText(this, "Pesanan ${order.kodePesanan} ditandai Terkonfirmasi.", Toast.LENGTH_SHORT).show()
                    loadOrder()
                }
                .onFailure { err ->
                    Toast.makeText(this, err.message ?: "Gagal memperbarui status.", Toast.LENGTH_SHORT).show()
                }
        }

        binding.btnCancelOrder.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            AlertDialog.Builder(this)
                .setTitle("Batalkan Pesanan ${order.kodePesanan}?")
                .setMessage("Stok seluruh item pada pesanan ini akan dikembalikan otomatis ke persediaan dan dicatat ke riwayat stok.")
                .setPositiveButton("Ya, Batalkan") { _, _ ->
                    orderRepo.updateOrderStatus(order.idPesanan, OrderStatus.DIBATALKAN)
                        .onSuccess {
                            Toast.makeText(this, "Pesanan dibatalkan & stok dikembalikan.", Toast.LENGTH_LONG).show()
                            loadOrder()
                        }
                        .onFailure { err ->
                            Toast.makeText(this, err.message ?: "Gagal membatalkan pesanan.", Toast.LENGTH_SHORT).show()
                        }
                }
                .setNegativeButton("Tidak", null)
                .show()
        }
    }

    private fun showEditShippingDialog() {
        val order = currentOrder ?: return
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = FormatUtils.dp(this@OrderDetailActivity, 20)
            setPadding(pad, FormatUtils.dp(this@OrderDetailActivity, 12), pad, 0)
        }
        val etExp = EditText(this).apply {
            hint = "Ekspedisi"
            setText(order.ekspedisi.orEmpty())
        }
        val etAddr = EditText(this).apply {
            hint = "Alamat pengiriman (opsional)"
            setText(order.alamat.orEmpty())
        }
        val etPay = EditText(this).apply {
            hint = "Metode pembayaran"
            setText(order.metodeBayar.orEmpty())
        }
        container.addView(etExp)
        container.addView(etAddr)
        container.addView(etPay)

        AlertDialog.Builder(this)
            .setTitle("Ubah Pengiriman & Pembayaran")
            .setView(container)
            .setPositiveButton("Simpan") { _, _ ->
                orderRepo.updateShippingAndPayment(
                    orderId = order.idPesanan,
                    expedition = etExp.text?.toString(),
                    address = etAddr.text?.toString(),
                    paymentMethod = etPay.text?.toString()
                ).onSuccess {
                    Toast.makeText(this, "Info pengiriman & pembayaran diperbarui.", Toast.LENGTH_SHORT).show()
                    loadOrder()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    companion object {
        const val EXTRA_ORDER_ID = "ORDER_ID"
    }
}
