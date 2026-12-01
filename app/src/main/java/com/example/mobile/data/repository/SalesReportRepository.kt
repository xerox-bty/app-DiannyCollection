package com.example.mobile.data.repository

interface SalesReportRepository {
    fun getSalesReportData(): SalesReportData
}

class LocalSalesReportRepository private constructor() : SalesReportRepository {

    override fun getSalesReportData(): SalesReportData {
        return SalesReportData(
            totalRevenueWeek = 14850000,
            totalRevenueMonth = 58400000,
            completedOrdersWeek = 94,
            completedOrdersMonth = 368,
            cancelledOrdersWeek = 2,
            cancelledOrdersMonth = 7
        )
    }

    companion object {
        @Volatile
        private var instance: LocalSalesReportRepository? = null

        fun getInstance(): LocalSalesReportRepository {
            return instance ?: synchronized(this) {
                instance ?: LocalSalesReportRepository().also { instance = it }
            }
        }
    }
}