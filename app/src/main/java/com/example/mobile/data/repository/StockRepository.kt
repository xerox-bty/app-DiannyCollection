package com.example.mobile.data.repository

interface StockRepository {
    fun getAllStockItems(): List<StockItem>
    fun getOutStockCount(): Int
    fun getLowStockCount(): Int
    fun getSafeStockCount(): Int
    fun getTotalStock(): Int
}

class LocalStockRepository private constructor() : StockRepository {

    private val stockItems = listOf(
        StockItem("SDL-007", "Sandal Teplek Kulit", 0),
        StockItem("KBY-020", "Kebaya Putih Polos", 0),
        StockItem("IBD-011", "Udeng Batik Hitam", 0),
        StockItem("KBY-014", "Kebaya Brokat Marun", 2),
        StockItem("KBY-005", "Kamben Endek Bali", 3)
    )

    override fun getAllStockItems(): List<StockItem> = stockItems

    override fun getOutStockCount(): Int = 3

    override fun getLowStockCount(): Int = 7

    override fun getSafeStockCount(): Int = 126

    override fun getTotalStock(): Int = 1248

    companion object {
        @Volatile
        private var instance: LocalStockRepository? = null

        fun getInstance(): LocalStockRepository {
            return instance ?: synchronized(this) {
                instance ?: LocalStockRepository().also { instance = it }
            }
        }
    }
}