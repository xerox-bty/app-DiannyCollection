package com.example.mobile.data.repository

interface ProductRepository {
    fun getAllProducts(): List<ProductItem>
    fun getProductsByCategory(category: String): List<ProductItem>
    fun addProduct(item: ProductItem)
}

class LocalProductRepository private constructor() : ProductRepository {

    private val products = mutableListOf(
        ProductItem("p1", "KBY-014", "Kebaya Brokat Marun", "Kebaya", 185000, 2),
        ProductItem("p2", "RSG-008", "Rok Kebaya Songket", "Kebaya", 210000, 15),
        ProductItem("p3", "SLD-003", "Selendang Endek", "Pakaian Bali", 120000, 24),
        ProductItem("p4", "SDL-007", "Sandal Teplek Kulit", "Sandal", 95000, 0)
    )

    override fun getAllProducts(): List<ProductItem> = products

    override fun getProductsByCategory(category: String): List<ProductItem> {
        if (category.equals("Semua", ignoreCase = true)) return products
        return products.filter { it.category.equals(category, ignoreCase = true) }
    }

    override fun addProduct(item: ProductItem) {
        products.add(item)
    }

    companion object {
        @Volatile
        private var instance: LocalProductRepository? = null

        fun getInstance(): LocalProductRepository {
            return instance ?: synchronized(this) {
                instance ?: LocalProductRepository().also { instance = it }
            }
        }
    }
}