package com.example.mobile.data.repository

import android.content.ContentValues
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.ItemPesananModel
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.Pelanggan
import com.example.mobile.data.model.PesananWithItems
import com.example.mobile.data.model.StockChangeType
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.PhoneWhatsAppUtils

interface OrderRepository {
    fun getAllOrders(): List<OrderItem>
    fun getOrdersByStatus(status: String): List<OrderItem>
    fun getOrderByCode(code: String): OrderItem?

    fun getAllCustomers(): List<Pelanggan>
    fun findCustomerByPhone(rawPhone: String): Pelanggan?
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
    fun updateOrderStatus(orderId: Long, newStatus: OrderStatus): Result<Unit>
    fun updateShippingAndPayment(orderId: Long, expedition: String?, address: String?, paymentMethod: String?): Result<Unit>
    fun deleteDraft(draftId: Long)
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
            "SELECT id_pelanggan, nama_pelanggan, nomor_wa FROM pelanggan ORDER BY nama_pelanggan ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(Pelanggan(c.getLong(0), c.getString(1), c.getString(2)))
            }
        }
        return list
    }

    override fun findCustomerByPhone(rawPhone: String): Pelanggan? {
        val normalized = PhoneWhatsAppUtils.normalizeToWaNumber(rawPhone)
        if (normalized.length < 10) return null
        val db = dbHelper.readableDatabase
        db.rawQuery(
            "SELECT id_pelanggan, nama_pelanggan, nomor_wa FROM pelanggan WHERE nomor_wa = ? LIMIT 1",
            arrayOf(normalized)
        ).use { c ->
            return if (c.moveToFirst()) {
                Pelanggan(c.getLong(0), c.getString(1), c.getString(2))
            } else {
                null
            }
        }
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
                   o.metode_bayar, o.total_harga, o.catatan, o.waktu_dibuat, o.waktu_diperbarui
            FROM pesanan o
            LEFT JOIN pelanggan pl ON pl.id_pelanggan = o.id_pelanggan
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
                        status = OrderStatus.fromDbValue(c.getString(6)),
                        ekspedisi = if (c.isNull(7)) null else c.getString(7),
                        alamat = if (c.isNull(8)) null else c.getString(8),
                        metodeBayar = if (c.isNull(9)) null else c.getString(9),
                        totalHarga = c.getLong(10),
                        catatan = if (c.isNull(11)) null else c.getString(11),
                        waktuDibuat = c.getLong(12),
                        waktuDiperbarui = c.getLong(13),
                        items = loadOrderItems(orderId)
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
        val userId = SessionManager.getInstance().currentUserId()
        return try {
            db.beginTransaction()
            val customerId = if (PhoneWhatsAppUtils.isValidIndonesianWa(buyerPhone) && buyerName.isNotBlank()) {
                upsertCustomer(buyerName, buyerPhone)
            } else {
                null
            }
            val draftId: Long = if (existingDraftId != null && existingDraftId > 0L) {
                db.update(
                    "pesanan",
                    ContentValues().apply {
                        if (customerId != null) put("id_pelanggan", customerId) else putNull("id_pelanggan")
                        put("nama_draft", buyerName.trim().ifEmpty { "Draft Pembeli" })
                        put("wa_draft", buyerPhone.trim())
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
                existingDraftId
            } else {
                db.insertOrThrow("pesanan", null, ContentValues().apply {
                    put("kode_pesanan", generateOrderCode(isDraft = true))
                    if (customerId != null) put("id_pelanggan", customerId) else putNull("id_pelanggan")
                    put("nama_draft", buyerName.trim().ifEmpty { "Draft Pembeli" })
                    put("wa_draft", buyerPhone.trim())
                    put("id_pengguna", userId)
                    put("status_pesanan", OrderStatus.DRAFT.dbValue)
                    if (!expedition.isNullOrBlank()) put("ekspedisi", expedition) else putNull("ekspedisi")
                    if (!address.isNullOrBlank()) put("alamat", address) else putNull("alamat")
                    if (!paymentMethod.isNullOrBlank()) put("metode_bayar", paymentMethod) else putNull("metode_bayar")
                    put("total_harga", total)
                    put("waktu_dibuat", now)
                    put("waktu_diperbarui", now)
                })
            }

            items.forEach { item ->
                db.insertOrThrow("item_pesanan", null, ContentValues().apply {
                    put("id_pesanan", draftId)
                    put("id_varian", item.idVarian)
                    put("nama_produk", item.namaProduk)
                    put("warna", item.warna)
                    put("ukuran", item.ukuran)
                    put("harga_satuan", item.hargaSatuan)
                    put("jumlah", item.jumlah)
                })
            }

            db.setTransactionSuccessful()
            Result.success(draftId)
        } catch (e: Exception) {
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
        val userId = SessionManager.getInstance().currentUserId()
        val total = items.sumOf { it.subtotal }

        return try {
            db.beginTransaction()

            for ((variantId, variantItems) in items.groupBy { it.idVarian }) {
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

            val customerId = upsertCustomer(buyerName, buyerPhone)
            val orderCode = generateOrderCode(isDraft = false)

            val orderId: Long = if (existingDraftId != null && existingDraftId > 0L) {
                db.update(
                    "pesanan",
                    ContentValues().apply {
                        put("kode_pesanan", orderCode)
                        put("id_pelanggan", customerId)
                        putNull("nama_draft")
                        putNull("wa_draft")
                        put("id_pengguna", userId)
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
                existingDraftId
            } else {
                db.insertOrThrow("pesanan", null, ContentValues().apply {
                    put("kode_pesanan", orderCode)
                    put("id_pelanggan", customerId)
                    put("id_pengguna", userId)
                    put("status_pesanan", OrderStatus.SIAP_DICEK.dbValue)
                    put("ekspedisi", expedition?.takeIf { it.isNotBlank() } ?: "J&T Express (Reguler)")
                    if (!address.isNullOrBlank()) put("alamat", address.trim()) else putNull("alamat")
                    put("metode_bayar", paymentMethod?.takeIf { it.isNotBlank() } ?: "Belum dipilih")
                    put("total_harga", total)
                    put("waktu_dibuat", now)
                    put("waktu_diperbarui", now)
                })
            }

            for (item in items) {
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
                    "UPDATE varian_produk SET jumlah_stok = jumlah_stok - ? WHERE id_varian = ?",
                    arrayOf<Any>(item.jumlah, item.idVarian)
                )
                db.insert("riwayat_stok", null, ContentValues().apply {
                    put("id_varian", item.idVarian)
                    put("id_pengguna", userId)
                    put("id_pesanan", orderId)
                    put("jenis_perubahan", StockChangeType.KELUAR.dbValue)
                    put("jumlah", item.jumlah)
                    put("keterangan", "Pesanan $orderCode")
                    put("waktu", now)
                })
            }

            db.setTransactionSuccessful()
            val saved = getOrderDetailedById(orderId)
                ?: return Result.failure(Exception("Pesanan tersimpan, namun gagal memuat ulang data."))
            ApiSyncManager.pushOrderCreateAsync(
                orderCode = saved.kodePesanan,
                buyerName = saved.namaPelanggan,
                buyerPhone = saved.nomorWa,
                expedition = saved.ekspedisi,
                address = saved.alamat,
                paymentMethod = saved.metodeBayar,
                items = saved.items
            )
            Result.success(saved)
        } catch (e: Exception) {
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
                    db.execSQL(
                        "UPDATE varian_produk SET jumlah_stok = jumlah_stok + ? WHERE id_varian = ?",
                        arrayOf<Any>(item.jumlah, item.idVarian)
                    )
                    db.insert("riwayat_stok", null, ContentValues().apply {
                        put("id_varian", item.idVarian)
                        put("id_pengguna", userId)
                        put("id_pesanan", orderId)
                        put("jenis_perubahan", StockChangeType.BATAL_PESANAN.dbValue)
                        put("jumlah", item.jumlah)
                        put("keterangan", "Batal pesanan ${existing.kodePesanan}")
                        put("waktu", now)
                    })
                }
            }

            db.setTransactionSuccessful()
            ApiSyncManager.pushOrderStatusAsync(existing.kodePesanan, newStatus)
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
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun deleteDraft(draftId: Long) {
        val db = dbHelper.writableDatabase
        db.delete("pesanan", "id_pesanan = ? AND status_pesanan = 'draft'", arrayOf(draftId.toString()))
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
        val db = dbHelper.writableDatabase
        db.rawQuery(
            "SELECT id_pelanggan FROM pelanggan WHERE nomor_wa = ? LIMIT 1",
            arrayOf(normalized)
        ).use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                db.update(
                    "pelanggan",
                    ContentValues().apply { put("nama_pelanggan", name.trim()) },
                    "id_pelanggan = ?",
                    arrayOf(id.toString())
                )
                return id
            }
        }
        return db.insertOrThrow("pelanggan", null, ContentValues().apply {
            put("nama_pelanggan", name.trim())
            put("nomor_wa", normalized)
        })
    }

    private fun generateOrderCode(isDraft: Boolean): String {
        val db = dbHelper.readableDatabase
        var nextNum = 417
        db.rawQuery("SELECT COUNT(*) FROM pesanan", null).use { c ->
            if (c.moveToFirst()) nextNum = 412 + c.getInt(0) + 1
        }
        val suffix = (System.currentTimeMillis() % 90 + 10).toInt()
        return if (isDraft) "#DC-D$nextNum$suffix" else "#DC-0$nextNum"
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
