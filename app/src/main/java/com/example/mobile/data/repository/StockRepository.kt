package com.example.mobile.data.repository

import android.content.ContentValues
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.StockChangeType
import com.example.mobile.data.model.VarianStokDetail
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.util.DataChangeTracker

interface StockRepository {
    fun getAllStockItems(): List<StockItem>
    fun getAllVariantStockDetails(): List<VarianStokDetail>
    fun getVariantsByStatus(status: String): List<VarianStokDetail>
    fun getOutStockCount(): Int
    fun getLowStockCount(): Int
    fun getSafeStockCount(): Int
    fun getTotalStock(): Int
    fun restockVariant(variantId: Long, addedQty: Int, note: String? = null): Result<Int>
}

class LocalStockRepository private constructor() : StockRepository {

    private val dbHelper get() = DiannyDbHelper.getInstance()

    override fun getAllVariantStockDetails(): List<VarianStokDetail> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<VarianStokDetail>()
        db.rawQuery(
            """
            SELECT v.id_varian, p.id_produk, p.kode_produk, p.nama_produk, k.nama_kategori,
                   v.warna, v.ukuran, p.harga, v.jumlah_stok, p.batas_stok_menipis, p.path_foto
            FROM varian_produk v
            INNER JOIN produk p ON p.id_produk = v.id_produk
            INNER JOIN kategori k ON k.id_kategori = p.id_kategori
            WHERE p.aktif = 1 AND v.aktif = 1
            ORDER BY v.jumlah_stok ASC, p.nama_produk ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    VarianStokDetail(
                        idVarian = c.getLong(0),
                        idProduk = c.getLong(1),
                        kodeProduk = c.getString(2),
                        namaProduk = c.getString(3),
                        namaKategori = c.getString(4),
                        warna = c.getString(5),
                        ukuran = c.getString(6),
                        harga = c.getLong(7),
                        jumlahStok = c.getInt(8),
                        batasStokMenipis = c.getInt(9),
                        pathFoto = if (c.isNull(10)) null else c.getString(10)
                    )
                )
            }
        }
        return list
    }

    override fun getVariantsByStatus(status: String): List<VarianStokDetail> {
        val all = getAllVariantStockDetails()
        return when (status.uppercase()) {
            "OUT" -> all.filter { it.isOut }
            "LOW" -> all.filter { it.isLow }
            "SAFE" -> all.filter { it.isSafe }
            else -> all
        }
    }

    override fun getAllStockItems(): List<StockItem> {
        return getAllVariantStockDetails().map {
            StockItem(
                sku = "${it.kodeProduk} · ${it.warna} (${it.ukuran})",
                name = it.namaProduk,
                currentStock = it.jumlahStok,
                lowLimit = it.batasStokMenipis
            )
        }
    }

    override fun getOutStockCount(): Int = getAllVariantStockDetails().count { it.isOut }

    override fun getLowStockCount(): Int = getAllVariantStockDetails().count { it.isLow }

    override fun getSafeStockCount(): Int = getAllVariantStockDetails().count { it.isSafe }

    override fun getTotalStock(): Int = getAllVariantStockDetails().sumOf { it.jumlahStok }

    override fun restockVariant(variantId: Long, addedQty: Int, note: String?): Result<Int> {
        if (addedQty <= 0) {
            return Result.failure(Exception("Jumlah restok harus lebih dari 0."))
        }
        val db = dbHelper.writableDatabase
        return try {
            db.beginTransaction()
            var currentStock = -1
            db.rawQuery(
                "SELECT jumlah_stok FROM varian_produk WHERE id_varian = ? LIMIT 1",
                arrayOf(variantId.toString())
            ).use { c ->
                if (c.moveToFirst()) currentStock = c.getInt(0)
            }
            if (currentStock < 0) {
                return Result.failure(Exception("Varian produk tidak ditemukan."))
            }
            val safeUserId = dbHelper.ensureActiveUserInDb(db)
            val newStock = currentStock + addedQty
            db.update(
                "varian_produk",
                ContentValues().apply { put("jumlah_stok", newStock) },
                "id_varian = ?",
                arrayOf(variantId.toString())
            )
            db.insert("riwayat_stok", null, ContentValues().apply {
                put("id_varian", variantId)
                put("id_pengguna", safeUserId)
                putNull("id_pesanan")
                put("jenis_perubahan", StockChangeType.MASUK.dbValue)
                put("jumlah", addedQty)
                put("keterangan", note?.trim().takeUnless { it.isNullOrEmpty() } ?: "Restok manual +$addedQty pcs")
                put("waktu", System.currentTimeMillis())
            })
            db.setTransactionSuccessful()
            DataChangeTracker.markStockChanged()
            ApiSyncManager.pushRestockAsync(variantId, addedQty, note)
            Result.success(newStock)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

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
