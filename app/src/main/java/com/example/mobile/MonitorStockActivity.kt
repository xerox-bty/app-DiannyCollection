package com.example.mobile

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.ActivityMonitorStockBinding

class MonitorStockActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMonitorStockBinding
    private val stockRepo: StockRepository = LocalStockRepository.getInstance()
    private var isOwner = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMonitorStockBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = intent.getBooleanExtra("IS_OWNER", false)
        BottomNavHelper.setupSharedNav(this, isOwner, R.id.navStock)

        setupData()
        setupClickListeners()
    }

    private fun setupData() {
        binding.tabStockOut.text = "Habis ${stockRepo.getOutStockCount()}"
        binding.tabStockLow.text = "Menipis ${stockRepo.getLowStockCount()}"
        binding.tabStockSafe.text = "Aman ${stockRepo.getSafeStockCount()}"

        val stockList = stockRepo.getAllStockItems()
        if (stockList.isNotEmpty()) {
            binding.tvStockName1.text = stockList[0].name
            binding.tvStockSku1.text = stockList[0].sku
            binding.tvStockCount1.text = stockList[0].currentStock.toString()

            if (stockList.size > 1) {
                binding.tvStockName2.text = stockList[1].name
                binding.tvStockSku2.text = stockList[1].sku
                binding.tvStockCount2.text = stockList[1].currentStock.toString()
            }

            if (stockList.size > 2) {
                binding.tvStockName3.text = stockList[2].name
                binding.tvStockSku3.text = stockList[2].sku
                binding.tvStockCount3.text = stockList[2].currentStock.toString()
            }
        }

        if (isOwner) {
            binding.btnRestock1.visibility = View.GONE
            binding.btnRestock2.visibility = View.GONE
            binding.btnRestock3.visibility = View.GONE
        }
    }

    private fun setupClickListeners() {
        binding.tabStockOut.setOnClickListener { filterStock("OUT") }
        binding.tabStockLow.setOnClickListener { filterStock("LOW") }
        binding.tabStockSafe.setOnClickListener { filterStock("SAFE") }
    }

    private fun filterStock(status: String) {
        if (status == "SAFE") {
            binding.cardStockList.visibility = View.GONE
            binding.tvEmptyStock.visibility = View.VISIBLE
        } else {
            binding.cardStockList.visibility = View.VISIBLE
            binding.tvEmptyStock.visibility = View.GONE
        }
    }
}