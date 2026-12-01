package com.example.mobile

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.databinding.ActivityProductListBinding

class ProductListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProductListBinding
    private val productRepo: ProductRepository = LocalProductRepository.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProductListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BottomNavHelper.setupAdminNav(this, R.id.navProducts)

        setupClickListeners()
    }

    private fun setupClickListeners() {
        binding.btnAddProduct.setOnClickListener {
            startActivity(Intent(this, AddEditProductActivity::class.java))
        }

        binding.btnSearchProduct.setOnClickListener {
            binding.etSearchProduct.visibility = if (binding.etSearchProduct.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        binding.itemProduct1.setOnClickListener { openDetail() }
        binding.itemProduct2.setOnClickListener { openDetail() }
        binding.itemProduct3.setOnClickListener { openDetail() }
        binding.itemProduct4.setOnClickListener { openDetail() }

        binding.chipAll.setOnClickListener { filterCategory("Semua") }
        binding.chipBaliWear.setOnClickListener { filterCategory("Pakaian Bali") }
        binding.chipKebaya.setOnClickListener { filterCategory("Kebaya") }
        binding.chipKaos.setOnClickListener { filterCategory("Kaos") }
        binding.chipSandal.setOnClickListener { filterCategory("Sandal") }
        binding.chipWorship.setOnClickListener { filterCategory("Perlengkapan Ibadah") }
    }

    private fun filterCategory(category: String) {
        val filtered = productRepo.getProductsByCategory(category)
        if (filtered.isEmpty()) {
            binding.tvEmptyProducts.visibility = View.VISIBLE
        } else {
            binding.tvEmptyProducts.visibility = View.GONE
        }
    }

    private fun openDetail() {
        startActivity(Intent(this, ProductDetailActivity::class.java))
    }
}