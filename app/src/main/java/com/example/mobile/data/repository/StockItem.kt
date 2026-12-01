package com.example.mobile.data.repository

data class StockItem(
    val sku: String,
    val name: String,
    val currentStock: Int,
    val lowLimit: Int = 3
) {
    val isOut: Boolean get() = currentStock == 0
    val isLow: Boolean get() = currentStock in 1..lowLimit
}