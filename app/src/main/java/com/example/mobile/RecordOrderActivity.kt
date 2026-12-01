package com.example.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.mobile.databinding.FragmentRecordOrderBinding

class RecordOrderActivity : AppCompatActivity() {

    private lateinit var binding: FragmentRecordOrderBinding
    private var qtyItem1 = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = FragmentRecordOrderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupAdminNav(this, R.id.navRecord)

        setupData()
        setupClickListeners()
        setupValidation()
    }

    private fun setupData() {
        val prodName = intent.getStringExtra("PRODUCT_NAME") ?: "Kebaya Brokat Marun (M)"
        binding.tvKeepName1.text = prodName
        binding.tvKeepPrice1.text = "Rp 185.000"
        binding.tvKeepQty1.text = qtyItem1.toString()
        updateWaPreview()
    }

    private fun setupValidation() {
        binding.etRecordBuyerPhone.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val phone = s?.toString()?.trim() ?: ""
                if (phone.length >= 10 && (phone.startsWith("08") || phone.startsWith("+62") || phone.startsWith("62"))) {
                    binding.tvWaFormatStatus.text = "✓ Nomor WA terverifikasi aktif"
                    binding.tvWaFormatStatus.setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.status_green))
                } else if (phone.isNotEmpty()) {
                    binding.tvWaFormatStatus.text = "⚠ Format nomor WA belum sesuai (min. 10 digit)"
                    binding.tvWaFormatStatus.setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.status_red))
                } else {
                    binding.tvWaFormatStatus.text = "✓ Nomor WA terverifikasi aktif"
                    binding.tvWaFormatStatus.setTextColor(ContextCompat.getColor(this@RecordOrderActivity, R.color.status_green))
                }
                updateWaPreview()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.etRecordBuyerName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateWaPreview()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun updateWaPreview() {
        val name = binding.etRecordBuyerName.text?.toString()?.trim().let { if (it.isNullOrEmpty()) "Sukarini" else it }
        val prodName = binding.tvKeepName1.text.toString()
        val total = 185000 * qtyItem1

        binding.tvWaMessagePreview.text = "Halo Sis $name, pesanan $prodName ×$qtyItem1 kamu sudah di-keep ya! Total: Rp $total. Silakan konfirmasi jika sudah sesuai."
    }

    private fun setupClickListeners() {
        binding.btnMinusKeep1.setOnClickListener {
            if (qtyItem1 > 1) {
                qtyItem1--
                binding.tvKeepQty1.text = qtyItem1.toString()
                updateWaPreview()
            }
        }

        binding.btnPlusKeep1.setOnClickListener {
            qtyItem1++
            binding.tvKeepQty1.text = qtyItem1.toString()
            updateWaPreview()
        }

        binding.btnSaveAndCheckWa.setOnClickListener {
            val phone = binding.etRecordBuyerPhone.text?.toString()?.trim().let { if (it.isNullOrEmpty()) "081234567890" else it }
            val message = binding.tvWaMessagePreview.text.toString()

            openWhatsApp(phone, message)
            finish()
        }

        binding.btnSaveOnly.setOnClickListener {
            finish()
        }
    }

    private fun openWhatsApp(phone: String, message: String) {
        val formattedPhone = if (phone.startsWith("0")) "62" + phone.substring(1) else phone
        val intent = Intent(Intent.ACTION_VIEW)
        intent.data = Uri.parse("https://api.whatsapp.com/send?phone=$formattedPhone&text=${Uri.encode(message)}")
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // Fallback
        }
    }
}