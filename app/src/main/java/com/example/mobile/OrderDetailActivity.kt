package com.example.mobile

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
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
import com.example.mobile.util.ColorPaletteHelper
import com.example.mobile.util.CustomerFlagBottomSheetHelper
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.PhoneWhatsAppUtils
import com.example.mobile.util.TransitionHelper

class OrderDetailActivity : BaseActivity() {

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
        bindRoleAndStatusUI(loaded)
    }

    private fun bindOrderData(order: PesananWithItems) {
        binding.tvOrderCode.text = order.kodePesanan
        binding.tvDetailBuyerName.text = order.namaPelanggan
        binding.tvDetailBuyerPhone.text = PhoneWhatsAppUtils.formatDisplayPhone(order.nomorWa)

        val customerRecord = orderRepo.findCustomerByPhone(order.nomorWa)
        val isFlagged = customerRecord?.isSuspectedFraud ?: order.isBuyerSuspectedFraud
        val fraudNote = customerRecord?.catatanPelanggan ?: order.catatanPelanggan
        val hasValidPhone = PhoneWhatsAppUtils.normalizeToWaNumber(order.nomorWa).length >= 10

        binding.tvDetailBuyerFraudBadge.visibility = if (isFlagged) View.VISIBLE else View.GONE
        if (isFlagged && !fraudNote.isNullOrBlank()) {
            binding.tvDetailBuyerFraudNote.text = "Catatan internal: $fraudNote"
            binding.tvDetailBuyerFraudNote.visibility = View.VISIBLE
        } else {
            binding.tvDetailBuyerFraudNote.visibility = View.GONE
        }
        binding.rowBuyerFraudActions.visibility = if (hasValidPhone) View.VISIBLE else View.GONE
        binding.btnFlagFraudBuyer.text = if (isFlagged) "✎ Ubah Catatan Penipu" else "⚑ Tandai Terindikasi Penipu"
        binding.btnRestoreBuyerNormal.visibility = if (isOwner && isFlagged) View.VISIBLE else View.GONE

        binding.tvDetailOrderDate.text = FormatUtils.formatFullDateTime(order.waktuDibuat)
        binding.tvDetailAdminName.text = "Dicatat oleh: ${order.namaAdmin}"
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
            val cleanColor = ColorPaletteHelper.displayColorName(item.warna)
            val tvName = TextView(this).apply {
                text = "${item.namaProduk} ($cleanColor, ${item.ukuran})"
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

    private fun bindRoleAndStatusUI(order: PesananWithItems) {
        val (badgeText, textColorRes, bgColorRes) = when {
            order.isShipped -> Triple("●  Dikirim / Berangkat", R.color.status_green, R.color.status_green_bg)
            order.status == OrderStatus.SIAP_DICEK -> Triple("●  Siap Dicek", R.color.status_blue, R.color.status_blue_bg)
            order.status == OrderStatus.MENUNGGU_BALASAN -> Triple("●  Menunggu Balasan", R.color.status_warning, R.color.status_warning_bg)
            order.status == OrderStatus.TERKONFIRMASI -> Triple("●  Terkonfirmasi", R.color.status_green, R.color.status_green_bg)
            order.status == OrderStatus.DIBATALKAN -> Triple("●  Dibatalkan", R.color.status_cancel, R.color.status_cancel_bg)
            else -> Triple("●  Draft", R.color.text_secondary, R.color.surface_beige)
        }
        binding.tvDetailStatusBadge.text = badgeText
        binding.tvDetailStatusBadge.setTextColor(ContextCompat.getColor(this, textColorRes))
        binding.tvDetailStatusBadge.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, bgColorRes))

        if (isOwner) {
            binding.btnChatBuyer.visibility = View.GONE
            binding.layoutOrderActions.visibility = View.GONE
            return
        }

        if (order.isEditable) {
            binding.btnChatBuyer.visibility = View.VISIBLE
            binding.layoutOrderActions.visibility = View.VISIBLE
            binding.btnCheckWa.visibility = View.VISIBLE
            binding.btnCheckWa.text = if (order.status == OrderStatus.SIAP_DICEK) {
                "Kirim ke WA"
            } else {
                "Kirim Ulang ke WA"
            }
            binding.btnEditOrder.visibility = View.VISIBLE
            binding.btnMarkConfirmed.visibility = View.VISIBLE
            binding.btnMarkConfirmed.text = if (order.status == OrderStatus.TERKONFIRMASI) {
                "Konfirmasi Berangkat / Dikirim"
            } else {
                "Tandai Terkonfirmasi"
            }
            binding.btnCancelOrder.visibility = View.VISIBLE
        } else {
            binding.btnChatBuyer.visibility = if (order.isShipped && order.nomorWa.isNotBlank()) View.VISIBLE else View.GONE
            binding.layoutOrderActions.visibility = View.GONE
        }
    }

    private fun setupClickListeners() {
        binding.btnBackOrderDetail.setOnClickListener {
            TransitionHelper.finishDetailActivity(this)
        }

        binding.btnFlagFraudBuyer.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            val existing = orderRepo.findCustomerByPhone(order.nomorWa)
            CustomerFlagBottomSheetHelper.show(
                context = this,
                customerId = existing?.idPelanggan ?: order.idPelanggan,
                buyerName = order.namaPelanggan,
                buyerPhone = order.nomorWa,
                existingNote = existing?.catatanPelanggan ?: order.catatanPelanggan,
                isUpdateMode = existing?.isSuspectedFraud == true || order.isBuyerSuspectedFraud
            ) {
                loadOrder()
            }
        }

        binding.btnRestoreBuyerNormal.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            val existing = orderRepo.findCustomerByPhone(order.nomorWa) ?: return@setOnClickListener
            AlertDialog.Builder(this)
                .setTitle("Pulihkan Pelanggan ke Normal?")
                .setMessage("Cabut status terindikasi penipu untuk ${existing.namaPelanggan} (${PhoneWhatsAppUtils.formatDisplayPhone(existing.nomorWa)})?")
                .setPositiveButton("Ya, Pulihkan") { _, _ ->
                    orderRepo.restoreCustomerToNormal(
                        customerId = existing.idPelanggan,
                        buyerName = existing.namaPelanggan,
                        buyerPhone = existing.nomorWa
                    ).onSuccess {
                        Toast.makeText(this, "${existing.namaPelanggan} dipulihkan ke status Normal.", Toast.LENGTH_SHORT).show()
                        loadOrder()
                    }.onFailure { err ->
                        Toast.makeText(this, err.message ?: "Gagal memulihkan status pelanggan.", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        binding.cardOrderStatusInfo.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            if (!isOwner && order.isEditable) {
                showEditShippingDialog()
            }
        }

        binding.btnChatBuyer.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            showWhatsAppPreviewDialog(order, advanceToWaitingIfReady = false)
        }

        binding.btnCheckWa.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            showWhatsAppPreviewDialog(
                order = order,
                advanceToWaitingIfReady = order.status == OrderStatus.SIAP_DICEK
            )
        }

        binding.btnEditOrder.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            if (!order.isEditable) {
                Toast.makeText(this, "Pesanan sudah dikirim dan tidak dapat diedit.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val editIntent = Intent(this, RecordOrderActivity::class.java).apply {
                putExtra(RecordOrderActivity.EXTRA_EDIT_ORDER_ID, order.idPesanan)
            }
            TransitionHelper.startDetailActivity(this, editIntent)
        }

        binding.btnMarkConfirmed.setOnClickListener {
            val order = currentOrder ?: return@setOnClickListener
            if (order.status == OrderStatus.TERKONFIRMASI) {
                AlertDialog.Builder(this)
                    .setTitle("Konfirmasi Paket Berangkat / Dikirim?")
                    .setMessage("Setelah ditandai Dikirim / Berangkat, pesanan ${order.kodePesanan} akan dikunci dan tidak dapat diedit lagi.")
                    .setPositiveButton("Ya, Sudah Berangkat") { _, _ ->
                        orderRepo.markOrderShipped(order.idPesanan)
                            .onSuccess {
                                Toast.makeText(
                                    this,
                                    "Pesanan ${order.kodePesanan} ditandai Dikirim / Berangkat.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                loadOrder()
                            }
                            .onFailure { err ->
                                Toast.makeText(this, err.message ?: "Gagal memperbarui status.", Toast.LENGTH_SHORT).show()
                            }
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            } else {
                orderRepo.updateOrderStatus(order.idPesanan, OrderStatus.TERKONFIRMASI)
                    .onSuccess {
                        Toast.makeText(this, "Pesanan ${order.kodePesanan} ditandai Terkonfirmasi.", Toast.LENGTH_SHORT).show()
                        loadOrder()
                    }
                    .onFailure { err ->
                        Toast.makeText(this, err.message ?: "Gagal memperbarui status.", Toast.LENGTH_SHORT).show()
                    }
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
                            val updatedCustomer = orderRepo.findCustomerByPhone(order.nomorWa)
                            if (updatedCustomer != null && !updatedCustomer.isSuspectedFraud && updatedCustomer.totalBatal >= 2) {
                                AlertDialog.Builder(this)
                                    .setTitle("Pembatalan Berulang Terdeteksi")
                                    .setMessage("Pembeli ini sudah ${updatedCustomer.totalBatal} kali membatalkan pesanan. Tandai sebagai terindikasi penipu?")
                                    .setPositiveButton("Ya, Tandai") { _, _ ->
                                        CustomerFlagBottomSheetHelper.show(
                                            context = this,
                                            customerId = updatedCustomer.idPelanggan,
                                            buyerName = updatedCustomer.namaPelanggan,
                                            buyerPhone = updatedCustomer.nomorWa,
                                            prefillReason = "Batal Sepihak Berkali-kali (${updatedCustomer.totalBatal}x batal)"
                                        ) {
                                            loadOrder()
                                        }
                                    }
                                    .setNegativeButton("Nanti Saja", null)
                                    .show()
                            }
                        }
                        .onFailure { err ->
                            Toast.makeText(this, err.message ?: "Gagal membatalkan pesanan.", Toast.LENGTH_SHORT).show()
                        }
                }
                .setNegativeButton("Tidak", null)
                .show()
        }
    }

    private fun showWhatsAppPreviewDialog(order: PesananWithItems, advanceToWaitingIfReady: Boolean) {
        val generatedMsg = PhoneWhatsAppUtils.buildConfirmationMessage(
            buyerName = order.namaPelanggan,
            orderCode = order.kodePesanan,
            items = order.items,
            totalAmount = order.totalHarga
        )

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = FormatUtils.dp(this@OrderDetailActivity, 20)
            setPadding(pad, FormatUtils.dp(this@OrderDetailActivity, 12), pad, 0)
        }
        val tvHint = TextView(this).apply {
            text = "Rincian pesanan & total terbaru otomatis diperbarui. Anda dapat mengedit teks sebelum membuka WhatsApp."
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@OrderDetailActivity, R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = FormatUtils.dp(this@OrderDetailActivity, 10)
            }
        }
        val etMessage = EditText(this).apply {
            setText(generatedMsg)
            setSelection(text.length)
            minLines = 6
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@OrderDetailActivity, R.color.text_primary))
            setBackgroundResource(R.drawable.bg_input_outline)
            val p = FormatUtils.dp(this@OrderDetailActivity, 12)
            setPadding(p, p, p, p)
        }
        container.addView(tvHint)
        container.addView(etMessage)

        val dialogTitle = if (order.status == OrderStatus.SIAP_DICEK) {
            "Kirim Pesan ke WhatsApp"
        } else {
            "Kirim Ulang ke WhatsApp"
        }

        AlertDialog.Builder(this)
            .setTitle(dialogTitle)
            .setView(container)
            .setPositiveButton("Kirim ke WA") { _, _ ->
                val finalMessage = etMessage.text?.toString()?.trim().orEmpty().ifEmpty { generatedMsg }
                if (advanceToWaitingIfReady && order.status == OrderStatus.SIAP_DICEK) {
                    orderRepo.updateOrderStatus(order.idPesanan, OrderStatus.MENUNGGU_BALASAN)
                        .onSuccess {
                            Toast.makeText(this, "Status diubah ke Menunggu Balasan.", Toast.LENGTH_SHORT).show()
                            loadOrder()
                        }
                        .onFailure { err ->
                            Toast.makeText(this, err.message ?: "Gagal memperbarui status.", Toast.LENGTH_SHORT).show()
                        }
                }
                PhoneWhatsAppUtils.openWhatsApp(this, order.nomorWa, finalMessage)
            }
            .setNegativeButton("Batal", null)
            .show()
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
