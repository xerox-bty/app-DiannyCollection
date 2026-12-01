package com.example.mobile.data.repository

data class SalesReportData(
    val totalRevenueWeek: Long,
    val totalRevenueMonth: Long,
    val completedOrdersWeek: Int,
    val completedOrdersMonth: Int,
    val cancelledOrdersWeek: Int,
    val cancelledOrdersMonth: Int
)