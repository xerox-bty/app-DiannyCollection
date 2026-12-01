package com.example.mobile.data.repository

data class OrderItem(
    val code: String,
    val buyerName: String,
    val buyerPhone: String,
    val status: String,
    val timeOrDate: String,
    val itemsSummary: String,
    val totalAmount: Long,
    val expedition: String = "J&T Express (Reguler)",
    val address: String = "Jl. Raya Denpasar No. 45, Bali",
    val paymentMethod: String = "Transfer Bank BCA (Lunas)"
)