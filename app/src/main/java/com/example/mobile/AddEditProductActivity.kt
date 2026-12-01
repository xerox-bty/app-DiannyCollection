package com.example.mobile

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.databinding.ActivityAddEditProductBinding

class AddEditProductActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddEditProductBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddEditProductBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val isEdit = intent.getBooleanExtra("IS_EDIT", false)
        if (isEdit) {
            binding.tvTitleAddProduct.text = "Ubah Produk"
        } else {
            binding.tvTitleAddProduct.text = "Tambah Produk"
        }

        binding.btnBackAddProduct.setOnClickListener { finish() }
        binding.btnCancelProduct.setOnClickListener { finish() }

        binding.btnSaveProduct.setOnClickListener {
            validateAndSave()
        }
    }

    private fun validateAndSave() {
        val name = binding.etProductName.text?.toString()?.trim() ?: ""
        val price = binding.etProductPrice.text?.toString()?.trim() ?: ""

        var isValid = true

        if (name.isEmpty()) {
            binding.tvErrorName.visibility = View.VISIBLE
            isValid = false
        } else {
            binding.tvErrorName.visibility = View.GONE
        }

        if (price.isEmpty() || price.toLongOrNull() == null) {
            binding.tvErrorPrice.visibility = View.VISIBLE
            isValid = false
        } else {
            binding.tvErrorPrice.visibility = View.GONE
        }

        if (isValid) {
            finish()
        }
    }
}