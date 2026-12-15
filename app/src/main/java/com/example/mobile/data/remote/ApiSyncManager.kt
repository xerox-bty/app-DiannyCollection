package com.example.mobile.data.remote

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.mobile.data.auth.UserRole
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.ItemPesananModel
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.VariantStockInput
import com.example.mobile.util.DataChangeTracker
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

object ApiSyncManager {

    private const val TAG = "DiannySync"
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun testConnection(callback: (Result<String>) -> Unit) {
        executor.execute {
            val res = DiannyApiClient.get("index.php")
            val mapped = res.map { json ->
                val counts = json.optJSONObject("counts")
                val dbName = json.optString("database", "dianny_collection")
                if (counts != null) {
                    "Terhubung ke MySQL ($dbName) — Produk: ${counts.optInt("produk")}, Varian: ${counts.optInt("varian_produk")}, Pesanan: ${counts.optInt("pesanan")}"
                } else {
                    "Terhubung ke MySQL ($dbName)"
                }
            }
            mainHandler.post { callback(mapped) }
        }
    }

    fun pullAllFromServer(onCompleted: ((Boolean) -> Unit)? = null) {
        executor.execute {
            val isOwner = SessionManager.getInstance().getCurrentUser()?.role == UserRole.OWNER
            val prodRes = DiannyApiClient.get("products.php")
            val orderRes = DiannyApiClient.get("orders.php")
            val usersRes = if (isOwner) {
                DiannyApiClient.get("users.php")
            } else {
                Result.failure(Exception("Bukan role owner"))
            }

            if (prodRes.isFailure || orderRes.isFailure) {
                Log.w(TAG, "Sinkronisasi pull dilewati (offline): ${prodRes.exceptionOrNull()?.message ?: orderRes.exceptionOrNull()?.message}")
                if (onCompleted != null) mainHandler.post { onCompleted(false) }
                return@execute
            }

            val prodJson = prodRes.getOrThrow()
            val orderJson = orderRes.getOrThrow()
            val usersJson = usersRes.getOrNull()
            val synced = applyServerSnapshot(prodJson, orderJson, usersJson)
            if (onCompleted != null) mainHandler.post { onCompleted(synced) }
        }
    }

    private fun applyServerSnapshot(
        prodJson: JSONObject,
        orderJson: JSONObject,
        usersJson: JSONObject?
    ): Boolean {
        val dbHelper = DiannyDbHelper.getInstance()
        val db = dbHelper.writableDatabase
        return try {
            db.beginTransaction()

            val categories = prodJson.optJSONArray("categories") ?: JSONArray()
            val products = prodJson.optJSONArray("products") ?: JSONArray()
            val customers = orderJson.optJSONArray("customers") ?: JSONArray()
            val orders = orderJson.optJSONArray("orders") ?: JSONArray()
            val users = usersJson?.optJSONArray("users") ?: JSONArray()

            // Simpan sementara draft lokal yang belum selesai agar tidak hilang
            val localDraftRows = mutableListOf<ContentValues>()
            val localDraftItems = mutableMapOf<String, MutableList<ContentValues>>()
            db.rawQuery("SELECT * FROM pesanan WHERE status_pesanan = 'draft'", null).use { c ->
                while (c.moveToNext()) {
                    val code = c.getString(c.getColumnIndexOrThrow("kode_pesanan"))
                    val oldId = c.getLong(c.getColumnIndexOrThrow("id_pesanan"))
                    localDraftRows.add(ContentValues().apply {
                        put("kode_pesanan", code)
                        val cidIdx = c.getColumnIndexOrThrow("id_pelanggan")
                        if (!c.isNull(cidIdx)) put("id_pelanggan", c.getLong(cidIdx)) else putNull("id_pelanggan")
                        val ndIdx = c.getColumnIndexOrThrow("nama_draft")
                        if (!c.isNull(ndIdx)) put("nama_draft", c.getString(ndIdx))
                        val wdIdx = c.getColumnIndexOrThrow("wa_draft")
                        if (!c.isNull(wdIdx)) put("wa_draft", c.getString(wdIdx))
                        put("id_pengguna", c.getLong(c.getColumnIndexOrThrow("id_pengguna")))
                        put("status_pesanan", "draft")
                        put("total_harga", c.getLong(c.getColumnIndexOrThrow("total_harga")))
                        put("waktu_dibuat", c.getLong(c.getColumnIndexOrThrow("waktu_dibuat")))
                        put("waktu_diperbarui", c.getLong(c.getColumnIndexOrThrow("waktu_diperbarui")))
                    })
                    val list = mutableListOf<ContentValues>()
                    db.rawQuery("SELECT * FROM item_pesanan WHERE id_pesanan = ?", arrayOf(oldId.toString())).use { ic ->
                        while (ic.moveToNext()) {
                            list.add(ContentValues().apply {
                                put("id_varian", ic.getLong(ic.getColumnIndexOrThrow("id_varian")))
                                put("nama_produk", ic.getString(ic.getColumnIndexOrThrow("nama_produk")))
                                put("warna", ic.getString(ic.getColumnIndexOrThrow("warna")))
                                put("ukuran", ic.getString(ic.getColumnIndexOrThrow("ukuran")))
                                put("harga_satuan", ic.getLong(ic.getColumnIndexOrThrow("harga_satuan")))
                                put("jumlah", ic.getInt(ic.getColumnIndexOrThrow("jumlah")))
                            })
                        }
                    }
                    localDraftItems[code] = list
                }
            }

            // Hapus tabel anak terlebih dahulu agar INSERT OR REPLACE pada tabel induk aman dari FK RESTRICT
            db.delete("riwayat_stok", null, null)
            db.delete("item_pesanan", null, null)
            db.delete("pesanan", null, null)
            db.delete("pelanggan", null, null)
            db.delete("varian_produk", null, null)
            db.delete("produk", null, null)
            db.delete("kategori", null, null)

            // 1. Sinkronkan tabel pengguna (INSERT OR REPLACE) dari MySQL users.php
            for (i in 0 until users.length()) {
                val u = users.getJSONObject(i)
                val uId = u.optLong("id_pengguna", -1L)
                val uidFb = u.optString("uid_firebase").trim()
                val email = u.optString("email").trim().lowercase()
                val nama = u.optString("nama").trim().ifEmpty { "Admin" }
                val roleRaw = u.optString("peran", "admin").trim().lowercase()
                val role = if (roleRaw == "owner") "owner" else "admin"
                val aktif = if (u.optBoolean("aktif", true)) 1 else 0
                if (uId <= 0L || uidFb.isEmpty() || email.isEmpty()) continue

                db.insertWithOnConflict(
                    "pengguna",
                    null,
                    ContentValues().apply {
                        put("id_pengguna", uId)
                        put("uid_firebase", uidFb)
                        put("nama", nama)
                        put("email", email)
                        put("peran", role)
                        put("aktif", aktif)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            // Pastikan sesi user aktif juga terdaftar & memiliki id_pengguna valid di SQLite lokal
            val safeFallbackUserId = dbHelper.ensureActiveUserInDb(db)

            // 2. Sinkronkan tabel kategori (INSERT OR REPLACE)
            val validCategoryIds = mutableSetOf<Long>()
            for (i in 0 until categories.length()) {
                val cat = categories.getJSONObject(i)
                val catId = cat.getLong("id_kategori")
                validCategoryIds.add(catId)
                db.insertWithOnConflict(
                    "kategori",
                    null,
                    ContentValues().apply {
                        put("id_kategori", catId)
                        put("nama_kategori", cat.getString("nama_kategori"))
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }

            // 3. Sinkronkan tabel produk & varian_produk (INSERT OR REPLACE) termasuk id_varian baru (17..197+)
            val validVariantIds = mutableSetOf<Long>()
            for (i in 0 until products.length()) {
                val p = products.getJSONObject(i)
                val prodId = p.getLong("id_produk")
                val catId = p.getLong("id_kategori")
                if (!validCategoryIds.contains(catId)) {
                    val catName = p.optString("nama_kategori").ifBlank { "Kategori #$catId" }
                    db.insertWithOnConflict(
                        "kategori",
                        null,
                        ContentValues().apply {
                            put("id_kategori", catId)
                            put("nama_kategori", catName)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                    validCategoryIds.add(catId)
                }

                db.insertWithOnConflict(
                    "produk",
                    null,
                    ContentValues().apply {
                        put("id_produk", prodId)
                        put("kode_produk", p.getString("kode_produk"))
                        put("nama_produk", p.getString("nama_produk"))
                        put("id_kategori", catId)
                        put("harga", p.getLong("harga"))
                        if (!p.isNull("path_foto")) put("path_foto", p.getString("path_foto")) else putNull("path_foto")
                        put("batas_stok_menipis", p.optInt("batas_stok_menipis", 3))
                        put("aktif", if (p.optBoolean("aktif", true)) 1 else 0)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                val varians = p.optJSONArray("varians") ?: JSONArray()
                for (j in 0 until varians.length()) {
                    val v = varians.getJSONObject(j)
                    val vId = v.getLong("id_varian")
                    validVariantIds.add(vId)
                    db.insertWithOnConflict(
                        "varian_produk",
                        null,
                        ContentValues().apply {
                            put("id_varian", vId)
                            put("id_produk", v.optLong("id_produk", prodId))
                            put("warna", v.getString("warna"))
                            put("ukuran", v.getString("ukuran"))
                            put("jumlah_stok", v.getInt("jumlah_stok"))
                            put("aktif", if (v.optBoolean("aktif", true)) 1 else 0)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                }
            }

            // 4. Sinkronkan pelanggan (INSERT OR REPLACE) termasuk status_pelanggan & statistik
            val validCustomerIds = mutableSetOf<Long>()
            for (i in 0 until customers.length()) {
                val c = customers.getJSONObject(i)
                val cId = c.getLong("id_pelanggan")
                val statusRaw = c.optString("status_pelanggan", "normal").trim().lowercase()
                val safeStatus = if (statusRaw == "terindikasi_penipu") "terindikasi_penipu" else "normal"
                val note = if (c.isNull("catatan_pelanggan")) null else c.optString("catatan_pelanggan").trim().takeIf { it.isNotEmpty() }
                val totalSukses = c.optInt("total_sukses", 0).coerceAtLeast(0)
                val totalBatal = c.optInt("total_batal", 0).coerceAtLeast(0)
                validCustomerIds.add(cId)
                db.insertWithOnConflict(
                    "pelanggan",
                    null,
                    ContentValues().apply {
                        put("id_pelanggan", cId)
                        put("nama_pelanggan", c.getString("nama_pelanggan"))
                        put("nomor_wa", c.getString("nomor_wa"))
                        put("status_pelanggan", safeStatus)
                        if (note != null) put("catatan_pelanggan", note) else putNull("catatan_pelanggan")
                        put("total_sukses", totalSukses)
                        put("total_batal", totalBatal)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }

            // 5. Sinkronkan pesanan & item_pesanan (INSERT OR REPLACE)
            val serverOrderCodes = mutableSetOf<String>()
            for (i in 0 until orders.length()) {
                val o = orders.getJSONObject(i)
                val orderId = o.getLong("id_pesanan")
                val code = o.getString("kode_pesanan")
                serverOrderCodes.add(code)
                val custId = if (o.isNull("id_pelanggan")) null else o.getLong("id_pelanggan")
                val uid = o.optLong("id_pengguna", safeFallbackUserId)
                val resolvedUid = if (userExists(db, uid)) uid else safeFallbackUserId

                db.insertWithOnConflict(
                    "pesanan",
                    null,
                    ContentValues().apply {
                        put("id_pesanan", orderId)
                        put("kode_pesanan", code)
                        if (custId != null && validCustomerIds.contains(custId)) put("id_pelanggan", custId) else putNull("id_pelanggan")
                        put("id_pengguna", resolvedUid)
                        put("status_pesanan", o.getString("status_pesanan"))
                        if (!o.isNull("ekspedisi")) put("ekspedisi", o.getString("ekspedisi")) else putNull("ekspedisi")
                        if (!o.isNull("alamat")) put("alamat", o.getString("alamat")) else putNull("alamat")
                        if (!o.isNull("metode_bayar")) put("metode_bayar", o.getString("metode_bayar")) else putNull("metode_bayar")
                        put("total_harga", o.getLong("total_harga"))
                        if (!o.isNull("catatan")) put("catatan", o.getString("catatan")) else putNull("catatan")
                        put("waktu_dibuat", o.optLong("waktu_dibuat_ms", System.currentTimeMillis()))
                        put("waktu_diperbarui", o.optLong("waktu_diperbarui_ms", System.currentTimeMillis()))
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )

                val items = o.optJSONArray("items") ?: JSONArray()
                for (j in 0 until items.length()) {
                    val it = items.getJSONObject(j)
                    val vId = it.getLong("id_varian")
                    if (!validVariantIds.contains(vId)) continue
                    db.insertWithOnConflict(
                        "item_pesanan",
                        null,
                        ContentValues().apply {
                            put("id_item", it.getLong("id_item"))
                            put("id_pesanan", orderId)
                            put("id_varian", vId)
                            put("nama_produk", it.getString("nama_produk"))
                            put("warna", it.getString("warna"))
                            put("ukuran", it.getString("ukuran"))
                            put("harga_satuan", it.getLong("harga_satuan"))
                            put("jumlah", it.getInt("jumlah"))
                        },
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                }
            }

            // 6. Pulihkan draft lokal yang belum ada di server (pastikan FK id_pengguna & id_pelanggan valid)
            for (draftCv in localDraftRows) {
                val code = draftCv.getAsString("kode_pesanan")
                if (serverOrderCodes.contains(code)) continue
                val cid = draftCv.getAsLong("id_pelanggan")
                if (cid != null && !validCustomerIds.contains(cid)) {
                    draftCv.putNull("id_pelanggan")
                }
                val draftUid = draftCv.getAsLong("id_pengguna") ?: safeFallbackUserId
                if (!userExists(db, draftUid)) {
                    draftCv.put("id_pengguna", safeFallbackUserId)
                }
                val newId = db.insertWithOnConflict("pesanan", null, draftCv, SQLiteDatabase.CONFLICT_IGNORE)
                if (newId > 0L) {
                    localDraftItems[code]?.forEach { itemCv ->
                        val vId = itemCv.getAsLong("id_varian")
                        if (vId != null && validVariantIds.contains(vId)) {
                            itemCv.put("id_pesanan", newId)
                            db.insertWithOnConflict("item_pesanan", null, itemCv, SQLiteDatabase.CONFLICT_IGNORE)
                        }
                    }
                }
            }

            db.setTransactionSuccessful()
            DataChangeTracker.markAllChanged()
            Log.d(
                TAG,
                "Snapshot server diterapkan: users=${users.length()}, categories=${categories.length()}, " +
                    "products=${products.length()}, variants=${validVariantIds.size}, orders=${orders.length()}"
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "Gagal menerapkan snapshot server: ${e.message}", e)
            false
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    private fun userExists(db: android.database.sqlite.SQLiteDatabase, id: Long): Boolean {
        db.rawQuery("SELECT 1 FROM pengguna WHERE id_pengguna = ? LIMIT 1", arrayOf(id.toString())).use {
            return it.moveToFirst()
        }
    }

    fun pushProductAsync(
        productId: Long?,
        sku: String,
        name: String,
        categoryName: String,
        price: Long,
        photoPath: String?,
        lowStockLimit: Int,
        color: String,
        sizes: List<String>,
        initialStock: Int,
        variants: List<VariantStockInput> = emptyList()
    ) {
        executor.execute {
            val variantsArray = JSONArray()
            variants.forEach { v ->
                variantsArray.put(JSONObject().apply {
                    put("warna", v.warna)
                    put("ukuran", v.ukuran)
                    put("jumlah_stok", v.jumlahStok)
                })
            }
            val payload = JSONObject().apply {
                if (productId != null && productId > 0L) put("id_produk", productId)
                put("kode_produk", sku)
                put("nama_produk", name)
                put("nama_kategori", categoryName)
                put("harga", price)
                if (!photoPath.isNullOrBlank()) put("path_foto", photoPath)
                put("batas_stok_menipis", lowStockLimit)
                put("warna", color)
                put("sizes", JSONArray(sizes))
                put("stok_awal", initialStock)
                if (variantsArray.length() > 0) put("variants", variantsArray)
                put("id_pengguna", SessionManager.getInstance().currentUserId())
            }
            val res = DiannyApiClient.post("products.php", payload)
            if (res.isFailure) {
                Log.w(TAG, "Push produk gagal (tersimpan lokal): ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun pushRestockAsync(variantId: Long, addedQty: Int, note: String?) {
        executor.execute {
            val payload = JSONObject().apply {
                put("id_varian", variantId)
                put("jumlah", addedQty)
                put("id_pengguna", SessionManager.getInstance().currentUserId())
                if (!note.isNullOrBlank()) put("keterangan", note)
            }
            val res = DiannyApiClient.post("stock.php", payload)
            if (res.isFailure) {
                Log.w(TAG, "Push restok gagal (tersimpan lokal): ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun pushOrderCreateAsync(
        orderCode: String,
        buyerName: String,
        buyerPhone: String,
        expedition: String?,
        address: String?,
        paymentMethod: String?,
        items: List<ItemPesananModel>,
        userId: Long = SessionManager.getInstance().currentUserId()
    ) {
        executor.execute {
            val itemsArray = JSONArray()
            items.forEach { it ->
                itemsArray.put(JSONObject().apply {
                    put("id_varian", it.idVarian)
                    put("nama_produk", it.namaProduk)
                    put("warna", it.warna)
                    put("ukuran", it.ukuran)
                    put("harga_satuan", it.hargaSatuan)
                    put("jumlah", it.jumlah)
                })
            }
            val payload = JSONObject().apply {
                put("action", "create")
                put("kode_pesanan", orderCode)
                put("nama_pelanggan", buyerName)
                put("nomor_wa", buyerPhone)
                put("id_pengguna", userId)
                if (!expedition.isNullOrBlank()) put("ekspedisi", expedition)
                if (!address.isNullOrBlank()) put("alamat", address)
                if (!paymentMethod.isNullOrBlank()) put("metode_bayar", paymentMethod)
                put("items", itemsArray)
            }
            val res = DiannyApiClient.post("orders.php", payload)
            if (res.isFailure) {
                Log.w(TAG, "Push pesanan baru gagal (tersimpan lokal): ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun pushOrderStatusAsync(orderCode: String, newStatus: OrderStatus) {
        executor.execute {
            val payload = JSONObject().apply {
                put("action", "update_status")
                put("kode_pesanan", orderCode)
                put("status_pesanan", newStatus.dbValue)
                put("id_pengguna", SessionManager.getInstance().currentUserId())
            }
            val res = DiannyApiClient.post("orders.php", payload)
            if (res.isFailure) {
                Log.w(TAG, "Push status pesanan gagal (tersimpan lokal): ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun pushOrderShippingAsync(orderCode: String, expedition: String?, address: String?, paymentMethod: String?) {
        executor.execute {
            val payload = JSONObject().apply {
                put("action", "update_shipping")
                put("kode_pesanan", orderCode)
                put("ekspedisi", expedition ?: "")
                put("alamat", address ?: "")
                put("metode_bayar", paymentMethod ?: "")
            }
            val res = DiannyApiClient.post("orders.php", payload)
            if (res.isFailure) {
                Log.w(TAG, "Push pengiriman gagal (tersimpan lokal): ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun pushCustomerStatusAsync(
        buyerName: String,
        buyerPhone: String,
        status: String,
        note: String?,
        actorRole: String
    ) {
        executor.execute {
            val action = if (status.equals("terindikasi_penipu", ignoreCase = true)) {
                "mark_fraud"
            } else {
                "restore_normal"
            }
            val payload = JSONObject().apply {
                put("action", action)
                put("nama_pelanggan", buyerName)
                put("nomor_wa", buyerPhone)
                put("status_pelanggan", status)
                if (!note.isNullOrBlank()) put("catatan_pelanggan", note)
                put("actor_role", actorRole)
            }
            val res = DiannyApiClient.post("customers.php", payload)
            if (res.isFailure) {
                Log.w(TAG, "Push status pelanggan gagal (tersimpan lokal): ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun pushOrderUpdateAsync(
        orderCode: String,
        buyerName: String,
        buyerPhone: String,
        expedition: String?,
        address: String?,
        paymentMethod: String?,
        items: List<ItemPesananModel>
    ) {
        executor.execute {
            val itemsArray = JSONArray()
            items.forEach { it ->
                itemsArray.put(JSONObject().apply {
                    put("id_varian", it.idVarian)
                    put("nama_produk", it.namaProduk)
                    put("warna", it.warna)
                    put("ukuran", it.ukuran)
                    put("harga_satuan", it.hargaSatuan)
                    put("jumlah", it.jumlah)
                })
            }
            val payload = JSONObject().apply {
                put("action", "update_order")
                put("kode_pesanan", orderCode)
                put("nama_pelanggan", buyerName)
                put("nomor_wa", buyerPhone)
                put("id_pengguna", SessionManager.getInstance().currentUserId())
                if (!expedition.isNullOrBlank()) put("ekspedisi", expedition)
                if (!address.isNullOrBlank()) put("alamat", address)
                if (!paymentMethod.isNullOrBlank()) put("metode_bayar", paymentMethod)
                put("items", itemsArray)
            }
            val res = DiannyApiClient.post("orders.php", payload)
            if (res.isFailure) {
                Log.w(TAG, "Push edit pesanan gagal (tersimpan lokal): ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun pushOrderShippedAsync(orderCode: String, catatan: String) {
        executor.execute {
            val payload = JSONObject().apply {
                put("action", "mark_shipped")
                put("kode_pesanan", orderCode)
                put("catatan", catatan)
                put("id_pengguna", SessionManager.getInstance().currentUserId())
            }
            val res = DiannyApiClient.post("orders.php", payload)
            if (res.isFailure) {
                Log.w(TAG, "Push status dikirim gagal (tersimpan lokal): ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun pushAdminAccountAsync(
        action: String,
        uidFirebase: String,
        nama: String,
        email: String,
        hp: String = "",
        aktif: Boolean
    ) {
        executor.execute {
            val payload = JSONObject().apply {
                put("action", action)
                put("uid_firebase", uidFirebase)
                put("nama", nama)
                put("email", email)
                put("hp", hp)
                put("peran", "admin")
                put("role", "admin")
                put("aktif", if (aktif) 1 else 0)
                put("is_active", if (aktif) 1 else 0)
            }
            val res = DiannyApiClient.post("users.php", payload)
            if (res.isFailure) {
                Log.w(TAG, "Push akun admin gagal (tersimpan lokal): ${res.exceptionOrNull()?.message}")
            }
        }
    }
}
