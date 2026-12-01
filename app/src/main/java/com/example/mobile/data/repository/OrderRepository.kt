package com.example.mobile.data.repository

interface OrderRepository {
    fun getAllOrders(): List<OrderItem>
    fun getOrdersByStatus(status: String): List<OrderItem>
    fun getOrderByCode(code: String): OrderItem?
}

class LocalOrderRepository private constructor() : OrderRepository {

    private val orders = mutableListOf(
        OrderItem("#DC-0412", "Sukarini", "+62 812-3456-7890", "Siap Dicek", "19.42", "Kebaya Brokat ×1, +1 lainnya", 305000),
        OrderItem("#DC-0413", "Ayu", "+62 857-1234-5678", "Menunggu Balasan", "19.15", "Kaos Barong Bali ×2", 150000),
        OrderItem("#DC-0414", "Wayan Sri", "+62 819-8765-4321", "Menunggu Balasan", "1 hari belum dibalas", "Udeng Putih Polos ×3", 135000)
    )

    override fun getAllOrders(): List<OrderItem> = orders

    override fun getOrdersByStatus(status: String): List<OrderItem> {
        if (status.equals("Semua", ignoreCase = true)) return orders
        return orders.filter { it.status.equals(status, ignoreCase = true) }
    }

    override fun getOrderByCode(code: String): OrderItem? {
        return orders.find { it.code.equals(code, ignoreCase = true) } ?: orders.firstOrNull()
    }

    companion object {
        @Volatile
        private var instance: LocalOrderRepository? = null

        fun getInstance(): LocalOrderRepository {
            return instance ?: synchronized(this) {
                instance ?: LocalOrderRepository().also { instance = it }
            }
        }
    }
}