package com.example.mobile.data.repository

import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.model.AdminSalesStat
import com.example.mobile.data.model.DailySalesPoint
import com.example.mobile.data.model.DetailedSalesReport
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.TopProductStat
import java.util.Calendar

interface SalesReportRepository {
    fun getSalesReportData(): SalesReportData
    fun getDetailedSalesReport(adminIdFilter: Long? = null): DetailedSalesReport
}

class LocalSalesReportRepository private constructor() : SalesReportRepository {

    private val dbHelper get() = DiannyDbHelper.getInstance()

    override fun getSalesReportData(): SalesReportData {
        val detail = getDetailedSalesReport()
        return SalesReportData(
            totalRevenueWeek = detail.totalRevenueWeek,
            totalRevenueMonth = detail.totalRevenueMonth,
            completedOrdersWeek = detail.completedOrdersWeek,
            completedOrdersMonth = detail.completedOrdersMonth,
            cancelledOrdersWeek = detail.cancelledOrdersWeek,
            cancelledOrdersMonth = detail.cancelledOrdersMonth
        )
    }

    override fun getDetailedSalesReport(adminIdFilter: Long?): DetailedSalesReport {
        val now = System.currentTimeMillis()
        val weekStart = now - 7L * 86_400_000L
        val monthStart = now - 30L * 86_400_000L

        val (revWeek, compWeek, cancelWeek) = querySummary(weekStart, adminIdFilter)
        val (revMonth, compMonth, cancelMonth) = querySummary(monthStart, adminIdFilter)
        val dailyTrend = queryDailyTrendLast7Days(adminIdFilter)
        val topWeek = queryTopProducts(weekStart, adminIdFilter)
        val topMonth = queryTopProducts(monthStart, adminIdFilter)
        val adminWeek = queryAdminSalesStats(weekStart, adminIdFilter)
        val adminMonth = queryAdminSalesStats(monthStart, adminIdFilter)

        return DetailedSalesReport(
            totalRevenueWeek = revWeek,
            totalRevenueMonth = revMonth,
            completedOrdersWeek = compWeek,
            completedOrdersMonth = compMonth,
            cancelledOrdersWeek = cancelWeek,
            cancelledOrdersMonth = cancelMonth,
            dailyTrendWeek = dailyTrend,
            topProductsWeek = topWeek,
            topProductsMonth = topMonth,
            adminStatsWeek = adminWeek,
            adminStatsMonth = adminMonth
        )
    }

    private fun querySummary(sinceMillis: Long, adminIdFilter: Long?): Triple<Long, Int, Int> {
        val db = dbHelper.readableDatabase
        var revenue = 0L
        var completed = 0
        var cancelled = 0
        val adminClause = if (adminIdFilter != null) " AND id_pengguna = ?" else ""
        val args = mutableListOf(
            OrderStatus.TERKONFIRMASI.dbValue,
            OrderStatus.TERKONFIRMASI.dbValue,
            OrderStatus.DIBATALKAN.dbValue,
            sinceMillis.toString()
        )
        if (adminIdFilter != null) args.add(adminIdFilter.toString())

        db.rawQuery(
            """
            SELECT
                COALESCE(SUM(CASE WHEN status_pesanan = ? THEN total_harga ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN status_pesanan = ? THEN 1 ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN status_pesanan = ? THEN 1 ELSE 0 END), 0)
            FROM pesanan
            WHERE waktu_dibuat >= ?$adminClause
            """.trimIndent(),
            args.toTypedArray()
        ).use { c ->
            if (c.moveToFirst()) {
                revenue = c.getLong(0)
                completed = c.getInt(1)
                cancelled = c.getInt(2)
            }
        }
        return Triple(revenue, completed, cancelled)
    }

    private fun queryDailyTrendLast7Days(adminIdFilter: Long?): List<DailySalesPoint> {
        val db = dbHelper.readableDatabase
        val dayLabels = arrayOf("Min", "Sen", "Sel", "Rab", "Kam", "Jum", "Sab")
        val points = mutableListOf<DailySalesPoint>()
        val adminClause = if (adminIdFilter != null) " AND id_pengguna = ?" else ""

        for (offset in 6 downTo 0) {
            val calStart = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -offset)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startMs = calStart.timeInMillis
            val endMs = startMs + 86_400_000L
            val dayLabel = dayLabels[calStart.get(Calendar.DAY_OF_WEEK) - 1]

            val args = mutableListOf(startMs.toString(), endMs.toString())
            if (adminIdFilter != null) args.add(adminIdFilter.toString())

            var rev = 0L
            db.rawQuery(
                """
                SELECT COALESCE(SUM(total_harga), 0)
                FROM pesanan
                WHERE status_pesanan != 'draft' AND status_pesanan != 'dibatalkan'
                  AND waktu_dibuat >= ? AND waktu_dibuat < ?$adminClause
                """.trimIndent(),
                args.toTypedArray()
            ).use { c ->
                if (c.moveToFirst()) rev = c.getLong(0)
            }
            points.add(DailySalesPoint(dayLabel, rev))
        }
        return points
    }

    private fun queryTopProducts(sinceMillis: Long, adminIdFilter: Long?): List<TopProductStat> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<TopProductStat>()
        val adminClause = if (adminIdFilter != null) " AND o.id_pengguna = ?" else ""
        val args = mutableListOf(sinceMillis.toString())
        if (adminIdFilter != null) args.add(adminIdFilter.toString())

        db.rawQuery(
            """
            SELECT i.nama_produk,
                   SUM(i.jumlah) AS total_qty,
                   SUM(i.jumlah * i.harga_satuan) AS total_rev
            FROM item_pesanan i
            INNER JOIN pesanan o ON o.id_pesanan = i.id_pesanan
            WHERE o.status_pesanan != 'draft' AND o.status_pesanan != 'dibatalkan'
              AND o.waktu_dibuat >= ?$adminClause
            GROUP BY i.nama_produk
            ORDER BY total_qty DESC, total_rev DESC
            LIMIT 5
            """.trimIndent(),
            args.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    TopProductStat(
                        namaProduk = c.getString(0),
                        totalTerjual = c.getInt(1),
                        totalOmzet = c.getLong(2)
                    )
                )
            }
        }
        return list
    }

    private fun queryAdminSalesStats(sinceMillis: Long, adminIdFilter: Long?): List<AdminSalesStat> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<AdminSalesStat>()
        val adminClause = if (adminIdFilter != null) " AND o.id_pengguna = ?" else ""
        val args = mutableListOf(sinceMillis.toString())
        if (adminIdFilter != null) args.add(adminIdFilter.toString())

        db.rawQuery(
            """
            SELECT o.id_pengguna,
                   COALESCE(u.nama, 'Admin') AS nama_admin,
                   COUNT(o.id_pesanan) AS jumlah_pesanan,
                   COALESCE(SUM(iq.qty_sum), 0) AS total_produk,
                   COALESCE(SUM(o.total_harga), 0) AS total_omzet
            FROM pesanan o
            LEFT JOIN pengguna u ON u.id_pengguna = o.id_pengguna
            LEFT JOIN (
                SELECT id_pesanan, SUM(jumlah) AS qty_sum
                FROM item_pesanan
                GROUP BY id_pesanan
            ) iq ON iq.id_pesanan = o.id_pesanan
            WHERE o.status_pesanan != 'draft' AND o.status_pesanan != 'dibatalkan'
              AND o.waktu_dibuat >= ?$adminClause
            GROUP BY o.id_pengguna
            ORDER BY total_omzet DESC, jumlah_pesanan DESC
            """.trimIndent(),
            args.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    AdminSalesStat(
                        idPengguna = c.getLong(0),
                        namaAdmin = c.getString(1),
                        jumlahPesanan = c.getInt(2),
                        totalProdukTerjual = c.getInt(3),
                        totalOmzet = c.getLong(4)
                    )
                )
            }
        }
        return list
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
