package com.example.mobile.data.repository

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.ItemPesananModel
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.Pelanggan
import com.example.mobile.data.model.PesananWithItems
import com.example.mobile.data.model.StockChangeType
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.util.DataChangeTracker
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.PhoneWhatsAppUtils

interface OrderRepository {
    fun getAllOrders(): List<OrderItem>
    fun getOrdersByStatus(status: String): List<OrderItem>
    fun getOrderByCode(code: String): OrderItem?

    fun getAllCustomers(): List<Pelanggan>
    fun findCustomerByPhone(rawPhone: String): Pelanggan?
    fun markCustomerSuspectedFraud(
        customerId: Long?,
        buyerName: String,
        buyerPhone: String,
        note: String
    ): Result<Pelanggan>
    fun restoreCustomerToNormal(
        customerId: Long,
        buyerName: String,
        buyerPhone: String
    ): Result<Pelanggan>
    fun getAllOrdersDetailed(includeDrafts: Boolean = false): List<PesananWithItems>
    fun getOrdersDetailedByStatus(status: OrderStatus?, query: String = ""): List<PesananWithItems>
    fun getOrderDetailedById(orderId: Long): PesananWithItems?
    fun getOrderDetailedByCode(code: String): PesananWithItems?
    fun getDraftOrders(): List<PesananWithItems>
    fun saveDraftOrder(
        existingDraftId: Long?,
        buyerName: String,
        buyerPhone: String,
        items: List<ItemPesananModel>,
        expedition: String? = null,
        address: String? = null,
        paymentMethod: String? = null
    ): Result<Long>
    fun finalizeOrder(
        existingDraftId: Long?,
        buyerName: String,
        buyerPhone: String,
        items: List<ItemPesananModel>,
        expedition: String? = "J&T Express (Reguler)",
        address: String? = null,
        paymentMethod: String? = "Belum dipilih"
    ): Result<PesananWithItems>
    fun updateExistingOrder(
        orderId: Long,
        buyerName: String,
        buyerPhone: String,
        items: List<ItemPesananModel>,
        expedition: String? = null,
        address: String? = null,
        paymentMethod: String? = null
    ): Result<PesananWithItems>
    fun updateOrderStatus(orderId: Long, newStatus: OrderStatus): Result<Unit>
    fun markOrderShipped(orderId: Long): Result<Unit>
    fun updateShippingAndPayment(orderId: Long, expedition: String?, address: String?, paymentMethod: String?): Result<Unit>
    fun deleteDraft(draftId: Long)
    fun deleteAllDrafts()
    fun getOrdersRecordedByUserCount(userId: Long): Pair<Int, Int>
}

class LocalOrderRepository private constructor() : OrderRepository {

    private val dbHelper get() = DiannyDbHelper.getInstance()

    override fun getAllOrders(): List<OrderItem> {
        return getAllOrdersDetailed(includeDrafts = false).map { it.toLegacyOrderItem() }
    }

    override fun getOrdersByStatus(status: String): List<OrderItem> {
        if (status.equals("Semua", ignoreCase = true)) return getAllOrders()
        val parsed = OrderStatus.fromDbValue(status)
        return getOrdersDetailedByStatus(parsed).map { it.toLegacyOrderItem() }
    }

    override fun getOrderByCode(code: String): OrderItem? {
        return getOrderDetailedByCode(code)?.toLegacyOrderItem()
    }

    override fun getAllCustomers(): List<Pelanggan> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<Pelanggan>()
        db.rawQuery(
            """
            SELECT pl.id_pelanggan, pl.nama_pelanggan, pl.nomor_wa,
                   COALESCE(pl.status_pelanggan, 'normal') AS status_pelanggan,
                   pl.catatan_pelanggan,
                   MAX(COALESCE(pl.total_sukses, 0), SUM(CASE WHEN o.status_pesanan = 'terkonfirmasi' THEN 1 ELSE 0 END)) AS total_sukses,
                   MAX(COALESCE(pl.total_batal, 0), SUM(CASE WHEN o.status_pesanan = 'dibatalkan' THEN 1 ELSE 0 END)) AS total_batal
            FROM pelanggan pl
            LEFT JOIN pesanan o ON o.id_pelanggan = pl.id_pelanggan
            GROUP BY pl.id_pelanggan, pl.nama_pelanggan, pl.nomor_wa, pl.status_pelanggan, pl.catatan_pelanggan, pl.total_sukses, pl.total_batal
            ORDER BY CASE WHEN pl.status_pelanggan = 'terindikasi_penipu' THEN 0 ELSE 1 END, pl.nama_pelanggan ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Pelanggan(
                        idPelanggan = c.getLong(0),
                        namaPelanggan = c.getString(1),
                        nomorWa = c.getString(2),
                        statusPelanggan = c.getString(3) ?: Pelanggan.STATUS_NORMAL,
                        catatanPelanggan = if (c.isNull(4)) null else c.getString(4),
                        totalSukses = c.getInt(5),
                        totalBatal = c.getInt(6)
                    )
                )
            }
        }
        return list
    }

    override fun findCustomerByPhone(rawPhone: String): Pelanggan? {
        val normalized = PhoneWhatsAppUtils.normalizeToWaNumber(rawPhone)
        if (normalized.length < 10) return null
        val db = dbHelper.readableDatabase
        db.rawQuery(
            """
            SELECT pl.id_pelanggan, pl.nama_pelanggan, pl.nomor_wa,
                   COALESCE(pl.status_pelanggan, 'normal') AS status_pelanggan,
                   pl.catatan_pelanggan,
                   MAX(COALESCE(pl.total_sukses, 0), SUM(CASE WHEN o.status_pesanan = 'terkonfirmasi' THEN 1 ELSE 0 END)) AS total_sukses,
                   MAX(COALESCE(pl.total_batal, 0), SUM(CASE WHEN o.status_pesanan = 'dibatalkan' THEN 1 ELSE 0 END)) AS total_batal
            FROM pelanggan pl
            LEFT JOIN pesanan o ON o.id_pelanggan = pl.id_pelanggan
            WHERE pl.nomor_wa = ? OR REPLACE(REPLACE(REPLACE(pl.nomor_wa, ' ', ''), '-', ''), '+', '') = ?
            GROUP BY pl.id_pelanggan, pl.nama_pelanggan, pl.nomor_wa, pl.status_pelanggan, pl.catatan_pelanggan, pl.total_sukses, pl.total_batal
            LIMIT 1
            """.trimIndent(),
            arrayOf(normalized, normalized)
        ).use { c ->
            return if (c.moveToFirst()) {
                Pelanggan(
                    idPelanggan = c.getLong(0),
                    namaPelanggan = c.getString(1),
                    nomorWa = c.getString(2),
                    statusPelanggan = c.getString(3) ?: Pelanggan.STATUS_NORMAL,
                    catatanPelanggan = if (c.isNull(4)) null else c.getString(4),
                    totalSukses = c.getInt(5),
                    totalBatal = c.getInt(6)
                )
            } else {
                null
            }
        }
    }

    override fun markCustomerSuspectedFraud(
        customerId: Long?,
        buyerName: String,
        buyerPhone: String,
        note: String
    ): Result<Pelanggan> {
        val normalized = PhoneWhatsAppUtils.normalizeToWaNumber(buyerPhone)
        if (normalized.length < 10) {
            return Result.failure(Exception("Nomor WhatsApp pelanggan tidak valid."))
        }
        val cleanNote = note.trim().ifEmpty { "Terindikasi penipu" }
        val cleanName = buyerName.trim().ifEmpty { "Pembeli" }
        val db = dbHelper.writableDatabase
        return try {
            db.beginTransaction()
            val resolvedId = if (customerId != null && customerId > 0L && dbHelper.customerExistsInDb(db, customerId)) {
                customerId
            } else {
                upsertCustomer(cleanName, normalized)
            }
            db.update(
                "pelanggan",
                ContentValues().apply {
                    put("status_pelanggan", Pelanggan.STATUS_SUSPECTED_FRAUD)
                    put("catatan_pelanggan", cleanNote)
                    if (buyerName.isNotBlank()) put("nama_pelanggan", cleanName)
                },
                "id_pelanggan = ?",
                arrayOf(resolvedId.toString())
            )
            refreshCustomerStats(db, resolvedId)
            db.setTransactionSuccessful()
            DataChangeTracker.markAllChanged()
            val updated = findCustomerByPhone(normalized)
                ?: Pelanggan(
                    idPelanggan = resolvedId,
                    namaPelanggan = cleanName,
                    nomorWa = normalized,
                    statusPelanggan = Pelanggan.STATUS_SUSPECTED_FRAUD,
                    catatanPelanggan = cleanNote
                )
            val actorRole = if (SessionManager.getInstance().isOwner()) "owner" else "admin"
            ApiSyncManager.pushCustomerStatusAsync(
                buyerName = updated.namaPelanggan,
                buyerPhone = updated.nomorWa,
                status = Pelanggan.STATUS_SUSPECTED_FRAUD,
                note = cleanNote,
                actorRole = actorRole
            )
            Result.success(updated)
        } catch (e: Exception) {
            Log.e("OrderRepository", "markCustomerSuspectedFraud gagal: ${e.message}", e)
            Result.failure(e)
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun restoreCustomerToNormal(
        customerId: Long,
        buyerName: String,
        buyerPhone: String
    ): Result<Pelanggan> {
        if (!SessionManager.getInstance().isOwner()) {
            return Result.failure(Exception("Hanya Owner yang dapat memulihkan pelanggan ke status Normal."))
        }
        val normalized = PhoneWhatsAppUtils.normalizeToWaNumber(buyerPhone)
        val db = dbHelper.writableDatabase
        return try {
            db.beginTransaction()
            db.update(
                "pelanggan",
                ContentValues().apply {
                    put("status_pelanggan", Pelanggan.STATUS_NORMAL)
                    putNull("catatan_pelanggan")
                },
                "id_pelanggan = ? OR nomor_wa = ?",
                arrayOf(customerId.toString(), normalized)
            )
            refreshCustomerStats(db, customerId)
            db.setTransactionSuccessful()
            DataChangeTracker.markAllChanged()
            val updated = findCustomerByPhone(normalized)
                ?: Pelanggan(
                    idPelanggan = customerId,
                    namaPelanggan = buyerName,
                    nomorWa = normalized,
                    statusPelanggan = Pelanggan.STATUS_NORMAL,
                    catatanPelanggan = null
                )
            ApiSyncManager.pushCustomerStatusAsync(
                buyerName = updated.namaPelanggan,
                buyerPhone = updated.nomorWa,
                status = Pelanggan.STATUS_NORMAL,
                note = null,
                actorRole = "owner"
            )
            Result.success(updated)
        } catch (e: Exception) {
            Log.e("OrderRepository", "restoreCustomerToNormal gagal: ${e.message}", e)
            Result.failure(e)
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    private fun refreshCustomerStats(db: SQLiteDatabase, customerId: Long?) {
        if (customerId == null || customerId <= 0L) return
        var sukses = 0
        var batal = 0
        db.rawQuery(
            """
            SELECT
                SUM(CASE WHEN status_pesanan = 'terkonfirmasi' THEN 1 ELSE 0 END),
                SUM(CASE WHEN status_pesanan = 'dibatalkan' THEN 1 ELSE 0 END)
            FROM pesanan
            WHERE id_pelanggan = ?
            """.trimIndent(),
            arrayOf(customerId.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                sukses = c.getInt(0)
                batal = c.getInt(1)
            }
        }
        db.update(
            "pelanggan",
            ContentValues().apply {
                put("total_sukses", sukses)
                put("total_batal", batal)
            },
            "id_pelanggan = ?",
            arrayOf(customerId.toString())
        )
    }

    override fun getAllOrdersDetailed(includeDrafts: Boolean): List<PesananWithItems> {
        val whereClause = if (includeDrafts) "" else "WHERE o.status_pesanan != 'draft'"
        return queryOrders(whereClause, emptyArray())
    }

    override fun getOrdersDetailedByStatus(status: OrderStatus?, query: String): List<PesananWithItems> {
        val conditions = mutableListOf<String>()
        val args = mutableListOf<String>()

        if (status == null) {
            conditions.add("o.status_pesanan != 'draft'")
        } else {
            conditions.add("o.status_pesanan = ?")
            args.add(status.dbValue)
        }

        if (query.isNotBlank()) {
            conditions.add(
                "(LOWER(o.kode_pesanan) LIKE LOWER(?) OR LOWER(COALESCE(pl.nama_pelanggan, o.nama_draft, '')) LIKE LOWER(?) OR COALESCE(pl.nomor_wa, o.wa_draft, '') LIKE ?)"
            )
            val pattern = "%${query.trim()}%"
            args.add(pattern)
            args.add(pattern)
            args.add(pattern)
        }

        val whereClause = "WHERE " + conditions.joinToString(" AND ")
        return queryOrders(whereClause, args.toTypedArray())
    }

    override fun getOrderDetailedById(orderId: Long): PesananWithItems? {
        return queryOrders("WHERE o.id_pesanan = ?", arrayOf(orderId.toString())).firstOrNull()
    }

    override fun getOrderDetailedByCode(code: String): PesananWithItems? {
        return queryOrders("WHERE LOWER(o.kode_pesanan) = LOWER(?)", arrayOf(code.trim())).firstOrNull()
    }

    override fun getDraftOrders(): List<PesananWithItems> {
        return queryOrders("WHERE o.status_pesanan = 'draft'", emptyArray())
    }

    private fun queryOrders(whereClause: String, args: Array<String>): List<PesananWithItems> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<PesananWithItems>()
        db.rawQuery(
            """
            SELECT o.id_pesanan, o.kode_pesanan, o.id_pelanggan,
                   COALESCE(pl.nama_pelanggan, o.nama_draft, 'Pembeli Baru') AS nama_pembeli,
                   COALESCE(pl.nomor_wa, o.wa_draft, '') AS nomor_wa,
                   o.id_pengguna, o.status_pesanan, o.ekspedisi, o.alamat,
                   o.metode_bayar, o.total_harga, o.catatan, o.waktu_dibuat, o.waktu_diperbarui,
                   COALESCE(u.nama, 'Admin') AS nama_admin,
                   COALESCE(pl.status_pelanggan, 'normal') AS status_pelanggan,
                   pl.catatan_pelanggan,
                   COALESCE(pl.total_batal, 0) AS total_batal
            FROM pesanan o
            LEFT JOIN pelanggan pl ON pl.id_pelanggan = o.id_pelanggan
            LEFT JOIN pengguna u ON u.id_pengguna = o.id_pengguna
            $whereClause
            ORDER BY o.waktu_diperbarui DESC, o.id_pesanan DESC
            """.trimIndent(),
            args
        ).use { c ->
            while (c.moveToNext()) {
                val orderId = c.getLong(0)
                list.add(
                    PesananWithItems(
                        idPesanan = orderId,
                        kodePesanan = c.getString(1),
                        idPelanggan = if (c.isNull(2)) null else c.getLong(2),
                        namaPelanggan = c.getString(3),
                        nomorWa = c.getString(4),
                        idPengguna = c.getLong(5),
                        namaAdmin = c.getString(14),
                        status = OrderStatus.fromDbValue(c.getString(6)),
                        ekspedisi = if (c.isNull(7)) null else c.getString(7),
                        alamat = if (c.isNull(8)) null else c.getString(8),
                        metodeBayar = if (c.isNull(9)) null else c.getString(9),
                        totalHarga = c.getLong(10),
                        catatan = if (c.isNull(11)) null else c.getString(11),
                        waktuDibuat = c.getLong(12),
                        waktuDiperbarui = c.getLong(13),
                        items = loadOrderItems(orderId),
                        statusPelanggan = c.getString(15) ?: Pelanggan.STATUS_NORMAL,
                        catatanPelanggan = if (c.isNull(16)) null else c.getString(16),
                        totalBatalPelanggan = c.getInt(17)
                    )
                )
            }
        }
        return list
    }

    private fun loadOrderItems(orderId: Long): List<ItemPesananModel> {
        val db = dbHelper.readableDatabase
        val items = mutableListOf<ItemPesananModel>()
        db.rawQuery(
            """
            SELECT id_item, id_pesanan, id_varian, nama_produk, warna, ukuran, harga_satuan, jumlah
            FROM item_pesanan
            WHERE id_pesanan = ?
            ORDER BY id_item ASC
            """.trimIndent(),
            arrayOf(orderId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                items.add(
                    ItemPesananModel(
                        idItem = c.getLong(0),
                        idPesanan = c.getLong(1),
                        idVarian = c.getLong(2),
                        namaProduk = c.getString(3),
                        warna = c.getString(4),
                        ukuran = c.getString(5),
                        hargaSatuan = c.getLong(6),
                        jumlah = c.getInt(7)
                    )
                )
            }
        }
        return items
    }

    override fun saveDraftOrder(
        existingDraftId: Long?,
        buyerName: String,
        buyerPhone: String,
        items: List<ItemPesananModel>,
        expedition: String?,
        address: String?,
        paymentMethod: String?
    ): Result<Long> {
        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        val total = items.sumOf { it.subtotal }
        var resolvedUserId = SessionManager.getInstance().currentUserId()
        var resolvedCustomerId: Long? = null
        var resolvedDraftId: Long? = existingDraftId
        return try {
            db.beginTransaction()
            resolvedUserId = dbHelper.ensureActiveUserInDb(db)
            val customerId = if (PhoneWhatsAppUtils.isValidIndonesianWa(buyerPhone) && buyerName.isNotBlank()) {
                upsertCustomer(buyerName, buyerPhone).takeIf { dbHelper.customerExistsInDb(db, it) }
            } else {
                null
            }
            resolvedCustomerId = customerId

            val canReuseDraft = existingDraftId != null &&
                existingDraftId > 0L &&
                dbHelper.orderExistsInDb(db, existingDraftId)

            val draftId: Long = if (canReuseDraft) {
                db.update(
                    "pesanan",
                    ContentValues().apply {
                        if (customerId != null) put("id_pelanggan", customerId) else putNull("id_pelanggan")
                        put("nama_draft", buyerName.trim().ifEmpty { "Draft Pembeli" })
                        put("wa_draft", buyerPhone.trim())
                        put("id_pengguna", resolvedUserId)
                        put("status_pesanan", OrderStatus.DRAFT.dbValue)
                        if (!expedition.isNullOrBlank()) put("ekspedisi", expedition) else putNull("ekspedisi")
                        if (!address.isNullOrBlank()) put("alamat", address) else putNull("alamat")
                        if (!paymentMethod.isNullOrBlank()) put("metode_bayar", paymentMethod) else putNull("metode_bayar")
                        put("total_harga", total)
                        put("waktu_diperbarui", now)
                    },
                    "id_pesanan = ?",
                    arrayOf(existingDraftId.toString())
                )
                db.delete("item_pesanan", "id_pesanan = ?", arrayOf(existingDraftId.toString()))
                existingDraftId!!
            } else {
                db.insertOrThrow("pesanan", null, ContentValues().apply {
                    put("kode_pesanan", generateOrderCode(isDraft = true))
                    if (customerId != null) put("id_pelanggan", customerId) else putNull("id_pelanggan")
                    put("nama_draft", buyerName.trim().ifEmpty { "Draft Pembeli" })
                    put("wa_draft", buyerPhone.trim())
                    put("id_pengguna", resolvedUserId)
                    put("status_pesanan", OrderStatus.DRAFT.dbValue)
                    if (!expedition.isNullOrBlank()) put("ekspedisi", expedition) else putNull("ekspedisi")
                    if (!address.isNullOrBlank()) put("alamat", address) else putNull("alamat")
                    if (!paymentMethod.isNullOrBlank()) put("metode_bayar", paymentMethod) else putNull("metode_bayar")
                    put("total_harga", total)
                    put("waktu_dibuat", now)
                    put("waktu_diperbarui", now)
                })
            }
            resolvedDraftId = draftId

            items.forEach { item ->
                val safeVariantId = dbHelper.ensureVariantExistsInDb(db, item)
                db.insertOrThrow("item_pesanan", null, ContentValues().apply {
                    put("id_pesanan", draftId)
                    put("id_varian", safeVariantId)
                    put("nama_produk", item.namaProduk)
                    put("warna", item.warna)
                    put("ukuran", item.ukuran)
                    put("harga_satuan", item.hargaSatuan)
                    put("jumlah", item.jumlah)
                })
            }

            db.setTransactionSuccessful()
            DataChangeTracker.markOrdersChanged()
            Result.success(draftId)
        } catch (e: SQLiteConstraintException) {
            val diag = dbHelper.buildForeignKeyDiagnostic(db, resolvedUserId, resolvedCustomerId, resolvedDraftId, items)
            Log.e("SaveOrderError", "saveDraftOrder constraint gagal: ${e.message} | $diag", e)
            Result.failure(Exception("Gagal menyimpan draft pesanan: ${e.message}"))
        } catch (e: Exception) {
            Log.e("SaveOrderError", "saveDraftOrder gagal: ${e.message}", e)
            Result.failure(e)
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun finalizeOrder(
        existingDraftId: Long?,
        buyerName: String,
        buyerPhone: String,
        items: List<ItemPesananModel>,
        expedition: String?,
        address: String?,
        paymentMethod: String?
    ): Result<PesananWithItems> {
        if (buyerName.trim().isEmpty()) {
            return Result.failure(Exception("Nama pembeli wajib diisi."))
        }
        if (!PhoneWhatsAppUtils.isValidIndonesianWa(buyerPhone)) {
            return Result.failure(Exception("Format nomor WhatsApp tidak valid (gunakan 08... atau 628...)."))
        }
        if (items.isEmpty()) {
            return Result.failure(Exception("Tambahkan minimal 1 produk untuk dicatat."))
        }

        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        var resolvedUserId = SessionManager.getInstance().currentUserId()
        var resolvedCustomerId: Long? = null
        var resolvedOrderId: Long? = existingDraftId
        val total = items.sumOf { it.subtotal }

        return try {
            db.beginTransaction()

            // 1. Pastikan pengguna aktif terdaftar di tabel induk `pengguna` SQLite lokal
            resolvedUserId = dbHelper.ensureActiveUserInDb(db)

            // 2. Pastikan setiap item punya baris induk `produk` & `varian_produk` sebelum cek stok / insert
            val resolvedItems = items.map { item ->
                val safeVariantId = dbHelper.ensureVariantExistsInDb(db, item)
                if (safeVariantId == item.idVarian) item else item.copy(idVarian = safeVariantId)
            }

            for ((variantId, variantItems) in resolvedItems.groupBy { it.idVarian }) {
                val totalRequested = variantItems.sumOf { it.jumlah }
                var available = 0
                db.rawQuery(
                    "SELECT jumlah_stok FROM varian_produk WHERE id_varian = ? LIMIT 1",
                    arrayOf(variantId.toString())
                ).use { c ->
                    if (c.moveToFirst()) available = c.getInt(0)
                }
                if (available < totalRequested) {
                    val sample = variantItems.first()
                    return Result.failure(
                        Exception("Stok ${sample.displayLabel} tersisa $available pcs, tidak cukup untuk $totalRequested pcs.")
                    )
                }
            }

            // 3. Pastikan pelanggan tersimpan dan mengembalikan id_pelanggan yang valid
            val customerId = upsertCustomer(buyerName, buyerPhone)
            val validCustomerId = customerId.takeIf { dbHelper.customerExistsInDb(db, it) }
            resolvedCustomerId = validCustomerId
            val orderCode = generateOrderCode(isDraft = false)

            // 4. Cek apakah draft lama masih ada di tabel pesanan sebelum UPDATE (mencegah FK error bila draft ter-reset sync)
            val canReuseDraft = existingDraftId != null &&
                existingDraftId > 0L &&
                dbHelper.orderExistsInDb(db, existingDraftId)

            val orderId: Long = if (canReuseDraft) {
                db.update(
                    "pesanan",
                    ContentValues().apply {
                        put("kode_pesanan", orderCode)
                        if (validCustomerId != null) put("id_pelanggan", validCustomerId) else putNull("id_pelanggan")
                        putNull("nama_draft")
                        putNull("wa_draft")
                        put("id_pengguna", resolvedUserId)
                        put("status_pesanan", OrderStatus.SIAP_DICEK.dbValue)
                        put("ekspedisi", expedition?.takeIf { it.isNotBlank() } ?: "J&T Express (Reguler)")
                        if (!address.isNullOrBlank()) put("alamat", address.trim()) else putNull("alamat")
                        put("metode_bayar", paymentMethod?.takeIf { it.isNotBlank() } ?: "Belum dipilih")
                        put("total_harga", total)
                        put("waktu_dibuat", now)
                        put("waktu_diperbarui", now)
                    },
                    "id_pesanan = ?",
                    arrayOf(existingDraftId.toString())
                )
                db.delete("item_pesanan", "id_pesanan = ?", arrayOf(existingDraftId.toString()))
                existingDraftId!!
            } else {
                db.insertOrThrow("pesanan", null, ContentValues().apply {
                    put("kode_pesanan", orderCode)
                    if (validCustomerId != null) put("id_pelanggan", validCustomerId) else putNull("id_pelanggan")
                    put("id_pengguna", resolvedUserId)
                    put("status_pesanan", OrderStatus.SIAP_DICEK.dbValue)
                    put("ekspedisi", expedition?.takeIf { it.isNotBlank() } ?: "J&T Express (Reguler)")
                    if (!address.isNullOrBlank()) put("alamat", address.trim()) else putNull("alamat")
                    put("metode_bayar", paymentMethod?.takeIf { it.isNotBlank() } ?: "Belum dipilih")
                    put("total_harga", total)
                    put("waktu_dibuat", now)
                    put("waktu_diperbarui", now)
                })
            }
            resolvedOrderId = orderId

            for (item in resolvedItems) {
                db.insertOrThrow("item_pesanan", null, ContentValues().apply {
                    put("id_pesanan", orderId)
                    put("id_varian", item.idVarian)
                    put("nama_produk", item.namaProduk)
                    put("warna", item.warna)
                    put("ukuran", item.ukuran)
                    put("harga_satuan", item.hargaSatuan)
                    put("jumlah", item.jumlah)
                })
                db.execSQL(
                    "UPDATE varian_produk SET jumlah_stok = MAX(0, jumlah_stok - ?) WHERE id_varian = ?",
                    arrayOf<Any>(item.jumlah, item.idVarian)
                )
                db.insertOrThrow("riwayat_stok", null, ContentValues().apply {
                    put("id_varian", item.idVarian)
                    put("id_pengguna", resolvedUserId)
                    put("id_pesanan", orderId)
                    put("jenis_perubahan", StockChangeType.KELUAR.dbValue)
                    put("jumlah", item.jumlah)
                    put("keterangan", "Pesanan $orderCode")
                    put("waktu", now)
                })
            }

            db.setTransactionSuccessful()
            DataChangeTracker.markOrdersChanged()
            val saved = getOrderDetailedById(orderId)
                ?: return Result.failure(Exception("Pesanan tersimpan, namun gagal memuat ulang data."))
            ApiSyncManager.pushOrderCreateAsync(
                orderCode = saved.kodePesanan,
                buyerName = saved.namaPelanggan,
                buyerPhone = saved.nomorWa,
                expedition = saved.ekspedisi,
                address = saved.alamat,
                paymentMethod = saved.metodeBayar,
                items = saved.items,
                userId = resolvedUserId
            )
            Result.success(saved)
        } catch (e: SQLiteConstraintException) {
            val diag = dbHelper.buildForeignKeyDiagnostic(db, resolvedUserId, resolvedCustomerId, resolvedOrderId, items)
            Log.e("SaveOrderError", "finalizeOrder constraint gagal: ${e.message} | $diag", e)
            Result.failure(Exception("Gagal menyimpan pesanan: ${e.message}"))
        } catch (e: Exception) {
            Log.e("SaveOrderError", "finalizeOrder gagal: ${e.message}", e)
            Result.failure(e)
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun updateExistingOrder(
        orderId: Long,
        buyerName: String,
        buyerPhone: String,
        items: List<ItemPesananModel>,
        expedition: String?,
        address: String?,
        paymentMethod: String?
    ): Result<PesananWithItems> {
        if (buyerName.trim().isEmpty()) {
            return Result.failure(Exception("Nama pembeli wajib diisi."))
        }
        if (!PhoneWhatsAppUtils.isValidIndonesianWa(buyerPhone)) {
            return Result.failure(Exception("Format nomor WhatsApp tidak valid (gunakan 08... atau 628...)."))
        }
        if (items.isEmpty()) {
            return Result.failure(Exception("Pesanan harus memiliki minimal 1 produk."))
        }

        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        var resolvedUserId = SessionManager.getInstance().currentUserId()
        var resolvedCustomerId: Long? = null
        val total = items.sumOf { it.subtotal }

        return try {
            db.beginTransaction()
            resolvedUserId = dbHelper.ensureActiveUserInDb(db)
            val existing = getOrderDetailedById(orderId)
                ?: return Result.failure(Exception("Pesanan tidak ditemukan."))
            if (!existing.isEditable) {
                return Result.failure(Exception("Pesanan yang sudah dikirim atau dibatalkan tidak dapat diubah."))
            }

            val resolvedItems = items.map { item ->
                val safeVariantId = dbHelper.ensureVariantExistsInDb(db, item)
                if (safeVariantId == item.idVarian) item else item.copy(idVarian = safeVariantId)
            }

            val oldQtyByVariant = existing.items
                .groupBy { it.idVarian }
                .mapValues { (_, list) -> list.sumOf { it.jumlah } }
            val newQtyByVariant = resolvedItems
                .groupBy { it.idVarian }
                .mapValues { (_, list) -> list.sumOf { it.jumlah } }
            val allVariantIds = (oldQtyByVariant.keys + newQtyByVariant.keys).toSet()

            for (variantId in allVariantIds) {
                val oldQty = oldQtyByVariant[variantId] ?: 0
                val newQty = newQtyByVariant[variantId] ?: 0
                val delta = newQty - oldQty
                if (delta > 0) {
                    var available = 0
                    db.rawQuery(
                        "SELECT jumlah_stok FROM varian_produk WHERE id_varian = ? LIMIT 1",
                        arrayOf(variantId.toString())
                    ).use { c ->
                        if (c.moveToFirst()) available = c.getInt(0)
                    }
                    if (available < delta) {
                        val sample = resolvedItems.firstOrNull { it.idVarian == variantId }
                        val maxAllowed = available + oldQty
                        return Result.failure(
                            Exception("Stok ${sample?.displayLabel ?: "varian"} tersisa $available pcs (maksimal $maxAllowed pcs untuk pesanan ini).")
                        )
                    }
                }
            }

            val customerId = upsertCustomer(buyerName, buyerPhone)
            val validCustomerId = customerId.takeIf { dbHelper.customerExistsInDb(db, it) }
            resolvedCustomerId = validCustomerId
            db.update(
                "pesanan",
                ContentValues().apply {
                    if (validCustomerId != null) put("id_pelanggan", validCustomerId) else putNull("id_pelanggan")
                    put("ekspedisi", expedition?.takeIf { it.isNotBlank() } ?: (existing.ekspedisi ?: "J&T Express (Reguler)"))
                    if (!address.isNullOrBlank()) put("alamat", address.trim()) else putNull("alamat")
                    put("metode_bayar", paymentMethod?.takeIf { it.isNotBlank() } ?: (existing.metodeBayar ?: "Belum dipilih"))
                    put("total_harga", total)
                    put("waktu_diperbarui", now)
                },
                "id_pesanan = ?",
                arrayOf(orderId.toString())
            )

            db.delete("item_pesanan", "id_pesanan = ?", arrayOf(orderId.toString()))
            for (item in resolvedItems) {
                db.insertOrThrow("item_pesanan", null, ContentValues().apply {
                    put("id_pesanan", orderId)
                    put("id_varian", item.idVarian)
                    put("nama_produk", item.namaProduk)
                    put("warna", item.warna)
                    put("ukuran", item.ukuran)
                    put("harga_satuan", item.hargaSatuan)
                    put("jumlah", item.jumlah)
                })
            }

            for (variantId in allVariantIds) {
                val oldQty = oldQtyByVariant[variantId] ?: 0
                val newQty = newQtyByVariant[variantId] ?: 0
                val delta = newQty - oldQty
                if (delta != 0 && dbHelper.variantExistsInDb(db, variantId)) {
                    db.execSQL(
                        "UPDATE varian_produk SET jumlah_stok = MAX(0, jumlah_stok - ?) WHERE id_varian = ?",
                        arrayOf<Any>(delta, variantId)
                    )
                    val absDelta = kotlin.math.abs(delta)
                    db.insertOrThrow("riwayat_stok", null, ContentValues().apply {
                        put("id_varian", variantId)
                        put("id_pengguna", resolvedUserId)
                        put("id_pesanan", orderId)
                        put(
                            "jenis_perubahan",
                            if (delta > 0) StockChangeType.KELUAR.dbValue else StockChangeType.KOREKSI.dbValue
                        )
                        put("jumlah", absDelta)
                        put(
                            "keterangan",
                            if (delta > 0) {
                                "Edit pesanan ${existing.kodePesanan} (+$absDelta pcs)"
                            } else {
                                "Edit pesanan ${existing.kodePesanan} (kembali $absDelta pcs)"
                            }
                        )
                        put("waktu", now)
                    })
                }
            }

            db.setTransactionSuccessful()
            DataChangeTracker.markOrdersChanged()
            val saved = getOrderDetailedById(orderId)
                ?: return Result.failure(Exception("Perubahan tersimpan, namun gagal memuat ulang data."))
            ApiSyncManager.pushOrderUpdateAsync(
                orderCode = saved.kodePesanan,
                buyerName = saved.namaPelanggan,
                buyerPhone = saved.nomorWa,
                expedition = saved.ekspedisi,
                address = saved.alamat,
                paymentMethod = saved.metodeBayar,
                items = saved.items
            )
            Result.success(saved)
        } catch (e: SQLiteConstraintException) {
            val diag = dbHelper.buildForeignKeyDiagnostic(db, resolvedUserId, resolvedCustomerId, orderId, items)
            Log.e("SaveOrderError", "updateExistingOrder constraint gagal: ${e.message} | $diag", e)
            Result.failure(Exception("Gagal memperbarui pesanan: ${e.message}"))
        } catch (e: Exception) {
            Log.e("SaveOrderError", "updateExistingOrder gagal: ${e.message}", e)
            Result.failure(e)
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun updateOrderStatus(orderId: Long, newStatus: OrderStatus): Result<Unit> {
        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        val userId = SessionManager.getInstance().currentUserId()
        return try {
            db.beginTransaction()
            val safeUserId = dbHelper.ensureActiveUserInDb(db)
            val existing = getOrderDetailedById(orderId)
                ?: return Result.failure(Exception("Pesanan tidak ditemukan."))

            if (existing.status == newStatus) {
                db.setTransactionSuccessful()
                return Result.success(Unit)
            }

            db.update(
                "pesanan",
                ContentValues().apply {
                    put("status_pesanan", newStatus.dbValue)
                    put("waktu_diperbarui", now)
                },
                "id_pesanan = ?",
                arrayOf(orderId.toString())
            )

            if (newStatus == OrderStatus.DIBATALKAN && existing.status != OrderStatus.DRAFT) {
                for (item in existing.items) {
                    val safeVariantId = dbHelper.ensureVariantExistsInDb(db, item)
                    db.execSQL(
                        "UPDATE varian_produk SET jumlah_stok = jumlah_stok + ? WHERE id_varian = ?",
                        arrayOf<Any>(item.jumlah, safeVariantId)
                    )
                    db.insert("riwayat_stok", null, ContentValues().apply {
                        put("id_varian", safeVariantId)
                        put("id_pengguna", safeUserId)
                        put("id_pesanan", orderId)
                        put("jenis_perubahan", StockChangeType.BATAL_PESANAN.dbValue)
                        put("jumlah", item.jumlah)
                        put("keterangan", "Batal pesanan ${existing.kodePesanan}")
                        put("waktu", now)
                    })
                }
            }

            refreshCustomerStats(db, existing.idPelanggan)
            db.setTransactionSuccessful()
            DataChangeTracker.markOrdersChanged()
            ApiSyncManager.pushOrderStatusAsync(existing.kodePesanan, newStatus)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun markOrderShipped(orderId: Long): Result<Unit> {
        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        return try {
            db.beginTransaction()
            val existing = getOrderDetailedById(orderId)
                ?: return Result.failure(Exception("Pesanan tidak ditemukan."))
            if (existing.status == OrderStatus.DIBATALKAN || existing.status == OrderStatus.DRAFT) {
                return Result.failure(Exception("Pesanan dibatalkan/draft tidak dapat ditandai dikirim."))
            }
            val updatedNote = when {
                existing.catatan?.contains(PesananWithItems.SHIPPED_TAG, ignoreCase = true) == true -> existing.catatan
                existing.catatan.isNullOrBlank() -> PesananWithItems.SHIPPED_TAG
                else -> "${existing.catatan.trim()} ${PesananWithItems.SHIPPED_TAG}"
            }
            db.update(
                "pesanan",
                ContentValues().apply {
                    put("status_pesanan", OrderStatus.TERKONFIRMASI.dbValue)
                    put("catatan", updatedNote)
                    put("waktu_diperbarui", now)
                },
                "id_pesanan = ?",
                arrayOf(orderId.toString())
            )
            db.setTransactionSuccessful()
            DataChangeTracker.markOrdersChanged()
            ApiSyncManager.pushOrderShippedAsync(existing.kodePesanan, updatedNote)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun updateShippingAndPayment(
        orderId: Long,
        expedition: String?,
        address: String?,
        paymentMethod: String?
    ): Result<Unit> {
        val db = dbHelper.writableDatabase
        return try {
            db.update(
                "pesanan",
                ContentValues().apply {
                    if (!expedition.isNullOrBlank()) put("ekspedisi", expedition.trim()) else putNull("ekspedisi")
                    if (!address.isNullOrBlank()) put("alamat", address.trim()) else putNull("alamat")
                    if (!paymentMethod.isNullOrBlank()) put("metode_bayar", paymentMethod.trim()) else putNull("metode_bayar")
                    put("waktu_diperbarui", System.currentTimeMillis())
                },
                "id_pesanan = ?",
                arrayOf(orderId.toString())
            )
            getOrderDetailedById(orderId)?.let {
                ApiSyncManager.pushOrderShippingAsync(it.kodePesanan, expedition, address, paymentMethod)
            }
            DataChangeTracker.markOrdersChanged()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun deleteDraft(draftId: Long) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete(
                "item_pesanan",
                "id_pesanan IN (SELECT id_pesanan FROM pesanan WHERE id_pesanan = ? AND status_pesanan = 'draft')",
                arrayOf(draftId.toString())
            )
            db.delete("pesanan", "id_pesanan = ? AND status_pesanan = 'draft'", arrayOf(draftId.toString()))
            db.setTransactionSuccessful()
            DataChangeTracker.markOrdersChanged()
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun deleteAllDrafts() {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete(
                "item_pesanan",
                "id_pesanan IN (SELECT id_pesanan FROM pesanan WHERE status_pesanan = 'draft')",
                null
            )
            db.delete("pesanan", "status_pesanan = 'draft'", null)
            db.setTransactionSuccessful()
            DataChangeTracker.markOrdersChanged()
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun getOrdersRecordedByUserCount(userId: Long): Pair<Int, Int> {
        val db = dbHelper.readableDatabase
        var total = 0
        var confirmed = 0
        db.rawQuery(
            """
            SELECT COUNT(*),
                   SUM(CASE WHEN status_pesanan = 'terkonfirmasi' THEN 1 ELSE 0 END)
            FROM pesanan
            WHERE id_pengguna = ? AND status_pesanan != 'draft'
            """.trimIndent(),
            arrayOf(userId.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                total = c.getInt(0)
                confirmed = c.getInt(1)
            }
        }
        return Pair(total, confirmed)
    }

    private fun upsertCustomer(name: String, rawPhone: String): Long {
        val normalized = PhoneWhatsAppUtils.normalizeToWaNumber(rawPhone)
        val cleanName = name.trim().ifEmpty { "Pembeli" }
        val db = dbHelper.writableDatabase
        db.rawQuery(
            "SELECT id_pelanggan FROM pelanggan WHERE nomor_wa = ? OR REPLACE(nomor_wa, ' ', '') = ? LIMIT 1",
            arrayOf(normalized, normalized)
        ).use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                db.update(
                    "pelanggan",
                    ContentValues().apply { put("nama_pelanggan", cleanName) },
                    "id_pelanggan = ?",
                    arrayOf(id.toString())
                )
                return id
            }
        }
        val insertedId = db.insertWithOnConflict(
            "pelanggan",
            null,
            ContentValues().apply {
                put("nama_pelanggan", cleanName)
                put("nomor_wa", normalized)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
        if (insertedId > 0L) return insertedId
        db.rawQuery(
            "SELECT id_pelanggan FROM pelanggan WHERE nomor_wa = ? LIMIT 1",
            arrayOf(normalized)
        ).use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }
        return -1L
    }

    private fun generateOrderCode(isDraft: Boolean): String {
        val db = dbHelper.readableDatabase
        val existingCodes = mutableSetOf<String>()
        var maxNumeric = 416
        db.rawQuery("SELECT kode_pesanan FROM pesanan", null).use { c ->
            while (c.moveToNext()) {
                val code = c.getString(0) ?: continue
                existingCodes.add(code.uppercase())
                val match = Regex("^#DC-0*(\\d+)$").find(code.uppercase())
                if (match != null) {
                    val num = match.groupValues[1].toIntOrNull()
                    if (num != null && num > maxNumeric) maxNumeric = num
                }
            }
        }

        if (isDraft) {
            var attempt = 0
            while (attempt < 50) {
                val suffix = ((System.currentTimeMillis() + attempt) % 900 + 100).toInt()
                val candidate = "#DC-D${maxNumeric + 1}$suffix"
                if (!existingCodes.contains(candidate.uppercase())) return candidate
                attempt++
            }
            return "#DC-D${System.currentTimeMillis()}"
        }

        var nextNum = maxNumeric + 1
        while (existingCodes.contains("#DC-0$nextNum".uppercase())) {
            nextNum++
        }
        return "#DC-0$nextNum"
    }

    private fun PesananWithItems.toLegacyOrderItem(): OrderItem {
        return OrderItem(
            code = kodePesanan,
            buyerName = namaPelanggan,
            buyerPhone = PhoneWhatsAppUtils.formatDisplayPhone(nomorWa),
            status = status.label,
            timeOrDate = FormatUtils.formatTimeShort(waktuDibuat),
            itemsSummary = itemsSummary,
            totalAmount = totalHarga,
            expedition = ekspedisi ?: "Belum dipilih",
            address = alamat ?: "Belum diisi (opsional)",
            paymentMethod = metodeBayar ?: "Belum dipilih"
        )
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
