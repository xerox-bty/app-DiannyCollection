package com.example.mobile

import android.content.Intent
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.databinding.ActivityProductDetailBinding

class ProductDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProductDetailBinding
    private var selectedSize = "M"
    private var isOwner = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProductDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = intent.getBooleanExtra("IS_OWNER", false)

        if (isOwner) {
            binding.bottomActionBar.visibility = View.GONE
        }

        setupVariantUI()
        setupClickListeners()
    }

    private fun setupVariantUI() {
        binding.tvCategorySku.text = "KEBAYA · KBY-014"
        binding.tvDetailProductName.text = "Kebaya Brokat Marun"
        binding.tvDetailProductPrice.text = "Rp 185.000"
        binding.tvRemainingStock.text = "Tersisa 2 pcs (Varian $selectedSize)"

        // Size XL Out of Stock styling: strikethrough + disabled
        binding.btnSizeXL.paintFlags = binding.btnSizeXL.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        binding.btnSizeXL.alpha = 0.5f
        binding.btnSizeXL.isClickable = false
        binding.btnSizeXL.isEnabled = false
    }

    private fun setupClickListeners() {
        binding.btnBackDetail.setOnClickListener { finish() }

        binding.btnSizeS.setOnClickListener { selectSize("S") }
        binding.btnSizeM.setOnClickListener { selectSize("M") }
        binding.btnSizeL.setOnClickListener { selectSize("L") }

        binding.btnEditProduct.setOnClickListener {
            val intent = Intent(this, AddEditProductActivity::class.java)
            intent.putExtra("IS_EDIT", true)
            startActivity(intent)
        }

        binding.btnKeepProduct.setOnClickListener {
            val intent = Intent(this, RecordOrderActivity::class.java)
            intent.putExtra("PRODUCT_NAME", "Kebaya Brokat Marun ($selectedSize)")
            startActivity(intent)
        }
    }

    private fun selectSize(size: String) {
        selectedSize = size
        binding.tvRemainingStock.text = "Tersisa 2 pcs (Varian $selectedSize)"

        binding.btnSizeS.setBackgroundResource(if (size == "S") R.drawable.bg_pill_badge else R.drawable.bg_chip_inactive)
        binding.btnSizeM.setBackgroundResource(if (size == "M") R.drawable.bg_pill_badge else R.drawable.bg_chip_inactive)
        binding.btnSizeL.setBackgroundResource(if (size == "L") R.drawable.bg_pill_badge else R.drawable.bg_chip_inactive)
    }
}