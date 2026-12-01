package com.example.mobile.data.repository

data class ProductItem(
    val id: String,
    val sku: String,
    val name: String,
    val category: String,
    val price: Long,
    val stock: Int,
    val lowStockLimit: Int = 3
)