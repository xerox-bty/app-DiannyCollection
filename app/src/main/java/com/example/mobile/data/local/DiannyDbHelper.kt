package com.example.mobile.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.example.mobile.data.auth.UserRole
import com.example.mobile.data.model.ItemPesananModel

class DiannyDbHelper private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE kategori (
                id_kategori INTEGER PRIMARY KEY AUTOINCREMENT,
                nama_kategori TEXT NOT NULL UNIQUE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE pengguna (
                id_pengguna INTEGER PRIMARY KEY AUTOINCREMENT,
                uid_firebase TEXT NOT NULL UNIQUE,
                nama TEXT NOT NULL,
                email TEXT NOT NULL UNIQUE,
                peran TEXT NOT NULL CHECK (peran IN ('owner', 'admin')),
                aktif INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE produk (
                id_produk INTEGER PRIMARY KEY AUTOINCREMENT,
                kode_produk TEXT NOT NULL UNIQUE,
                nama_produk TEXT NOT NULL,
                id_kategori INTEGER NOT NULL,
                harga INTEGER NOT NULL CHECK (harga >= 0),
                path_foto TEXT,
                batas_stok_menipis INTEGER NOT NULL DEFAULT 3 CHECK (batas_stok_menipis >= 0),
                aktif INTEGER NOT NULL DEFAULT 1,
                FOREIGN KEY (id_kategori) REFERENCES kategori(id_kategori)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE varian_produk (
                id_varian INTEGER PRIMARY KEY AUTOINCREMENT,
                id_produk INTEGER NOT NULL,
                warna TEXT NOT NULL,
                ukuran TEXT NOT NULL,
                jumlah_stok INTEGER NOT NULL DEFAULT 0 CHECK (jumlah_stok >= 0),
                aktif INTEGER NOT NULL DEFAULT 1,
                UNIQUE (id_produk, warna, ukuran),
                FOREIGN KEY (id_produk) REFERENCES produk(id_produk)
                    ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE pelanggan (
                id_pelanggan INTEGER PRIMARY KEY AUTOINCREMENT,
                nama_pelanggan TEXT NOT NULL,
                nomor_wa TEXT NOT NULL UNIQUE,
                status_pelanggan TEXT NOT NULL DEFAULT 'normal' CHECK (
                    status_pelanggan IN ('normal', 'terindikasi_penipu')
                ),
                catatan_pelanggan TEXT,
                total_sukses INTEGER NOT NULL DEFAULT 0,
                total_batal INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE pesanan (
                id_pesanan INTEGER PRIMARY KEY AUTOINCREMENT,
                kode_pesanan TEXT NOT NULL UNIQUE,
                id_pelanggan INTEGER,
                nama_draft TEXT,
                wa_draft TEXT,
                id_pengguna INTEGER NOT NULL,
                status_pesanan TEXT NOT NULL CHECK (
                    status_pesanan IN ('draft', 'siap_dicek', 'menunggu_balasan', 'terkonfirmasi', 'dibatalkan')
                ),
                ekspedisi TEXT,
                alamat TEXT,
                metode_bayar TEXT,
                total_harga INTEGER NOT NULL DEFAULT 0 CHECK (total_harga >= 0),
                catatan TEXT,
                waktu_dibuat INTEGER NOT NULL,
                waktu_diperbarui INTEGER NOT NULL,
                FOREIGN KEY (id_pelanggan) REFERENCES pelanggan(id_pelanggan)
                    ON UPDATE CASCADE ON DELETE SET NULL,
                FOREIGN KEY (id_pengguna) REFERENCES pengguna(id_pengguna)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE item_pesanan (
                id_item INTEGER PRIMARY KEY AUTOINCREMENT,
                id_pesanan INTEGER NOT NULL,
                id_varian INTEGER NOT NULL,
                nama_produk TEXT NOT NULL,
                warna TEXT NOT NULL,
                ukuran TEXT NOT NULL,
                harga_satuan INTEGER NOT NULL CHECK (harga_satuan >= 0),
                jumlah INTEGER NOT NULL CHECK (jumlah > 0),
                FOREIGN KEY (id_pesanan) REFERENCES pesanan(id_pesanan)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY (id_varian) REFERENCES varian_produk(id_varian)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE riwayat_stok (
                id_riwayat INTEGER PRIMARY KEY AUTOINCREMENT,
                id_varian INTEGER NOT NULL,
                id_pengguna INTEGER NOT NULL,
                id_pesanan INTEGER,
                jenis_perubahan TEXT NOT NULL CHECK (
                    jenis_perubahan IN ('masuk', 'keluar', 'koreksi', 'batal_pesanan')
                ),
                jumlah INTEGER NOT NULL CHECK (jumlah > 0),
                keterangan TEXT,
                waktu INTEGER NOT NULL,
                FOREIGN KEY (id_varian) REFERENCES varian_produk(id_varian)
                    ON UPDATE CASCADE ON DELETE RESTRICT,
                FOREIGN KEY (id_pengguna) REFERENCES pengguna(id_pengguna)
                    ON UPDATE CASCADE ON DELETE RESTRICT,
                FOREIGN KEY (id_pesanan) REFERENCES pesanan(id_pesanan)
                    ON UPDATE CASCADE ON DELETE SET NULL
            )
            """.trimIndent()
        )

        seedInitialData(db)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) {
            ensureCustomerFraudColumns(db)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            ensureCustomerFraudColumns(db)
        }
    }

    fun ensureCustomerFraudColumns(db: SQLiteDatabase) {
        val existingCols = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info(pelanggan)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0) existingCols.add(c.getString(nameIdx).lowercase())
            }
        }
        if (existingCols.isEmpty()) return

        if (!existingCols.contains("status_pelanggan")) {
            db.execSQL("ALTER TABLE pelanggan ADD COLUMN status_pelanggan TEXT NOT NULL DEFAULT 'normal'")
        }
        if (!existingCols.contains("catatan_pelanggan")) {
            db.execSQL("ALTER TABLE pelanggan ADD COLUMN catatan_pelanggan TEXT")
        }
        if (!existingCols.contains("total_sukses")) {
            db.execSQL("ALTER TABLE pelanggan ADD COLUMN total_sukses INTEGER NOT NULL DEFAULT 0")
        }
        if (!existingCols.contains("total_batal")) {
            db.execSQL("ALTER TABLE pelanggan ADD COLUMN total_batal INTEGER NOT NULL DEFAULT 0")
        }
    }

    private fun seedInitialData(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val day = 86_400_000L

        val categories = listOf(
            "Pakaian Bali",
            "Kebaya",
            "Kaos",
            "Sandal",
            "Perlengkapan Ibadah"
        )
        val catIds = mutableMapOf<String, Long>()
        categories.forEach { name ->
            val id = db.insert("kategori", null, ContentValues().apply {
                put("nama_kategori", name)
            })
            catIds[name] = id
        }

        val adminId = db.insert("pengguna", null, ContentValues().apply {
            put("uid_firebase", "uid_admin_anni_01")
            put("nama", "Anni Sukartini")
            put("email", "anni@diannycollection.id")
            put("peran", "admin")
            put("aktif", 1)
        })
        db.insert("pengguna", null, ContentValues().apply {
            put("uid_firebase", "uid_owner_dianny_01")
            put("nama", "Bu Dianny")
            put("email", "dianny@diannycollection.id")
            put("peran", "owner")
            put("aktif", 1)
        })

        fun insertProduct(sku: String, name: String, category: String, price: Long, limit: Int = 3): Long {
            return db.insert("produk", null, ContentValues().apply {
                put("kode_produk", sku)
                put("nama_produk", name)
                put("id_kategori", catIds.getValue(category))
                put("harga", price)
                put("batas_stok_menipis", limit)
                put("aktif", 1)
            })
        }

        fun insertVariant(productId: Long, color: String, size: String, stock: Int): Long {
            return db.insert("varian_produk", null, ContentValues().apply {
                put("id_produk", productId)
                put("warna", color)
                put("ukuran", size)
                put("jumlah_stok", stock)
                put("aktif", 1)
            })
        }

        val pKebaya = insertProduct("KBY-014", "Kebaya Brokat Marun", "Kebaya", 185000L, 3)
        val vKebayaS = insertVariant(pKebaya, "Marun", "S", 4)
        val vKebayaM = insertVariant(pKebaya, "Marun", "M", 2)
        val vKebayaL = insertVariant(pKebaya, "Marun", "L", 3)
        insertVariant(pKebaya, "Marun", "XL", 0)
        insertVariant(pKebaya, "Hitam", "M", 5)

        val pRok = insertProduct("RSG-008", "Rok Kebaya Songket", "Kebaya", 210000L, 3)
        val vRokM = insertVariant(pRok, "Marun", "M", 8)
        insertVariant(pRok, "Krem", "L", 7)

        val pSelendang = insertProduct("SLD-003", "Selendang Endek Bali", "Pakaian Bali", 120000L, 3)
        val vSelendangMarun = insertVariant(pSelendang, "Marun", "All Size", 14)
        insertVariant(pSelendang, "Krem", "All Size", 10)

        val pSandal = insertProduct("SDL-007", "Sandal Teplek Kulit", "Sandal", 95000L, 3)
        insertVariant(pSandal, "Hitam", "M", 0)
        insertVariant(pSandal, "Krem", "L", 0)

        val pKaos = insertProduct("KOS-012", "Kaos Barong Bali", "Kaos", 75000L, 4)
        val vKaosHitamL = insertVariant(pKaos, "Hitam", "L", 12)
        insertVariant(pKaos, "Krem", "M", 9)

        val pUdeng = insertProduct("IBD-011", "Udeng Batik Hitam", "Perlengkapan Ibadah", 45000L, 3)
        val vUdengHitam = insertVariant(pUdeng, "Hitam", "All Size", 2)

        fun insertCustomer(name: String, wa: String): Long {
            return db.insert("pelanggan", null, ContentValues().apply {
                put("nama_pelanggan", name)
                put("nomor_wa", wa)
            })
        }

        val cSukarini = insertCustomer("Made Sukarini", "6281234567890")
        val cAyu = insertCustomer("Ni Luh Ayu", "6285712345678")
        val cWayan = insertCustomer("Wayan Sri", "6281987654321")
        val cKetut = insertCustomer("Ketut Sari", "6281345678901")

        fun insertOrder(
            code: String,
            customerId: Long?,
            status: String,
            expedition: String?,
            address: String?,
            payment: String?,
            total: Long,
            createdAt: Long,
            draftName: String? = null,
            draftWa: String? = null
        ): Long {
            return db.insert("pesanan", null, ContentValues().apply {
                put("kode_pesanan", code)
                if (customerId != null) put("id_pelanggan", customerId) else putNull("id_pelanggan")
                if (draftName != null) put("nama_draft", draftName)
                if (draftWa != null) put("wa_draft", draftWa)
                put("id_pengguna", adminId)
                put("status_pesanan", status)
                if (expedition != null) put("ekspedisi", expedition) else putNull("ekspedisi")
                if (address != null) put("alamat", address) else putNull("alamat")
                if (payment != null) put("metode_bayar", payment) else putNull("metode_bayar")
                put("total_harga", total)
                put("waktu_dibuat", createdAt)
                put("waktu_diperbarui", createdAt)
            })
        }

        fun insertOrderItem(
            orderId: Long,
            variantId: Long,
            prodName: String,
            color: String,
            size: String,
            unitPrice: Long,
            qty: Int
        ) {
            db.insert("item_pesanan", null, ContentValues().apply {
                put("id_pesanan", orderId)
                put("id_varian", variantId)
                put("nama_produk", prodName)
                put("warna", color)
                put("ukuran", size)
                put("harga_satuan", unitPrice)
                put("jumlah", qty)
            })
        }

        fun insertHistory(variantId: Long, orderId: Long?, type: String, qty: Int, note: String, time: Long) {
            db.insert("riwayat_stok", null, ContentValues().apply {
                put("id_varian", variantId)
                put("id_pengguna", adminId)
                if (orderId != null) put("id_pesanan", orderId) else putNull("id_pesanan")
                put("jenis_perubahan", type)
                put("jumlah", qty)
                put("keterangan", note)
                put("waktu", time)
            })
        }

        val o1 = insertOrder(
            "#DC-0412", cSukarini, "siap_dicek",
            "J&T Express (Reguler)", "Jl. Raya Denpasar No. 45, Bali",
            "Transfer Bank BCA", 305000L, now - 1 * hour
        )
        insertOrderItem(o1, vKebayaM, "Kebaya Brokat Marun", "Marun", "M", 185000L, 1)
        insertOrderItem(o1, vSelendangMarun, "Selendang Endek Bali", "Marun", "All Size", 120000L, 1)
        insertHistory(vKebayaM, o1, "keluar", 1, "Pesanan #DC-0412", now - 1 * hour)
        insertHistory(vSelendangMarun, o1, "keluar", 1, "Pesanan #DC-0412", now - 1 * hour)

        val o2 = insertOrder(
            "#DC-0413", cAyu, "menunggu_balasan",
            "JNE Reguler", "Jl. Gatot Subroto No. 12, Denpasar",
            "Transfer Bank BRI", 150000L, now - 2 * hour
        )
        insertOrderItem(o2, vKaosHitamL, "Kaos Barong Bali", "Hitam", "L", 75000L, 2)
        insertHistory(vKaosHitamL, o2, "keluar", 2, "Pesanan #DC-0413", now - 2 * hour)

        val o3 = insertOrder(
            "#DC-0414", cWayan, "terkonfirmasi",
            "SiCepat Reguler", "Jl. Sunset Road No. 88, Badung",
            "Transfer Bank BCA (Lunas)", 395000L, now - 1 * day
        )
        insertOrderItem(o3, vKebayaS, "Kebaya Brokat Marun", "Marun", "S", 185000L, 1)
        insertOrderItem(o3, vRokM, "Rok Kebaya Songket", "Marun", "M", 210000L, 1)
        insertHistory(vKebayaS, o3, "keluar", 1, "Pesanan #DC-0414", now - 1 * day)
        insertHistory(vRokM, o3, "keluar", 1, "Pesanan #DC-0414", now - 1 * day)

        val o4 = insertOrder(
            "#DC-0415", cSukarini, "terkonfirmasi",
            "J&T Express", "Jl. Raya Denpasar No. 45, Bali",
            "QRIS (Lunas)", 255000L, now - 3 * day
        )
        insertOrderItem(o4, vSelendangMarun, "Selendang Endek Bali", "Marun", "All Size", 120000L, 1)
        insertOrderItem(o4, vUdengHitam, "Udeng Batik Hitam", "Hitam", "All Size", 45000L, 3)

        val o5 = insertOrder(
            "#DC-0416", cAyu, "dibatalkan",
            "JNE Reguler", null,
            "Belum dipilih", 185000L, now - 2 * day
        )
        insertOrderItem(o5, vKebayaL, "Kebaya Brokat Marun", "Marun", "L", 185000L, 1)

        insertOrder(
            "#DC-DRF1", cKetut, "draft",
            null, null, null, 0L, now - 30 * 60_000L,
            draftName = "Ketut Sari", draftWa = "081345678901"
        )
    }

    /**
     * Memastikan baris `pengguna` untuk sesi login aktif sudah tersedia di SQLite lokal
     * sebelum transaksi yang mereferensikan `id_pengguna` dijalankan.
     * Jika belum ada, menyisipkan otomatis (INSERT OR IGNORE) dari data SessionManager
     * atau fallback ke baris pengguna valid pertama yang ada.
     */
    fun ensureActiveUserInDb(db: SQLiteDatabase): Long {
        val session = runCatching { SessionManager.getInstance() }.getOrNull()
        val currentUser = session?.getCurrentUser()

        if (currentUser != null) {
            if (currentUser.idPengguna > 0L && userExistsInDb(db, currentUser.idPengguna)) {
                return currentUser.idPengguna
            }

            // Cek berdasarkan uid_firebase atau email agar tidak melanggar UNIQUE constraint
            val trimmedUid = currentUser.uid.trim()
            val trimmedEmail = currentUser.email.trim().lowercase()
            db.rawQuery(
                "SELECT id_pengguna FROM pengguna WHERE uid_firebase = ? OR LOWER(email) = LOWER(?) LIMIT 1",
                arrayOf(trimmedUid, trimmedEmail)
            ).use { c ->
                if (c.moveToFirst()) {
                    val matchedId = c.getLong(0)
                    if (matchedId != currentUser.idPengguna) {
                        session.saveUser(currentUser.copy(idPengguna = matchedId))
                    }
                    return matchedId
                }
            }

            // Sisipkan otomatis dari data sesi aktif
            val safeUid = trimmedUid.ifBlank { "uid_session_${currentUser.idPengguna}" }
            val safeEmail = trimmedEmail.ifBlank { "admin_${currentUser.idPengguna}@diannycollection.id" }
            val safeName = currentUser.name.trim().ifBlank { "Admin" }
            val safeRole = if (currentUser.role == UserRole.OWNER) "owner" else "admin"

            val cv = ContentValues().apply {
                if (currentUser.idPengguna > 0L) put("id_pengguna", currentUser.idPengguna)
                put("uid_firebase", safeUid)
                put("nama", safeName)
                put("email", safeEmail)
                put("peran", safeRole)
                put("aktif", 1)
            }
            val insertedId = db.insertWithOnConflict("pengguna", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            if (insertedId > 0L) {
                if (insertedId != currentUser.idPengguna) {
                    session.saveUser(currentUser.copy(idPengguna = insertedId))
                }
                return insertedId
            }

            if (currentUser.idPengguna > 0L && userExistsInDb(db, currentUser.idPengguna)) {
                return currentUser.idPengguna
            }
        }

        // Fallback ke pengguna valid pertama yang tersedia di SQLite lokal
        db.rawQuery("SELECT id_pengguna FROM pengguna ORDER BY id_pengguna ASC LIMIT 1", null).use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }

        // Emergency seed jika tabel pengguna kosong sama sekali
        val fallbackId = db.insertWithOnConflict(
            "pengguna",
            null,
            ContentValues().apply {
                put("uid_firebase", "uid_fallback_admin")
                put("nama", "Admin")
                put("email", "admin_local@diannycollection.id")
                put("peran", "admin")
                put("aktif", 1)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
        return if (fallbackId > 0L) fallbackId else 1L
    }

    fun userExistsInDb(db: SQLiteDatabase, userId: Long): Boolean {
        if (userId <= 0L) return false
        db.rawQuery("SELECT 1 FROM pengguna WHERE id_pengguna = ? LIMIT 1", arrayOf(userId.toString())).use {
            return it.moveToFirst()
        }
    }

    fun customerExistsInDb(db: SQLiteDatabase, customerId: Long?): Boolean {
        if (customerId == null || customerId <= 0L) return false
        db.rawQuery("SELECT 1 FROM pelanggan WHERE id_pelanggan = ? LIMIT 1", arrayOf(customerId.toString())).use {
            return it.moveToFirst()
        }
    }

    fun orderExistsInDb(db: SQLiteDatabase, orderId: Long?): Boolean {
        if (orderId == null || orderId <= 0L) return false
        db.rawQuery("SELECT 1 FROM pesanan WHERE id_pesanan = ? LIMIT 1", arrayOf(orderId.toString())).use {
            return it.moveToFirst()
        }
    }

    fun variantExistsInDb(db: SQLiteDatabase, variantId: Long): Boolean {
        if (variantId <= 0L) return false
        db.rawQuery("SELECT 1 FROM varian_produk WHERE id_varian = ? LIMIT 1", arrayOf(variantId.toString())).use {
            return it.moveToFirst()
        }
    }

    /**
     * Memastikan baris induk `produk` dan `varian_produk` tersedia di SQLite lokal
     * sebelum `INSERT INTO item_pesanan`. Jika item berasal dari data server terbaru
     * yang belum masuk cache lokal, baris induk dibuat otomatis via INSERT OR IGNORE.
     */
    fun ensureVariantExistsInDb(db: SQLiteDatabase, item: ItemPesananModel): Long {
        if (item.idVarian > 0L && variantExistsInDb(db, item.idVarian)) return item.idVarian

        val cleanProductName = item.namaProduk.trim().ifEmpty { "Produk #${item.idVarian}" }
        val cleanColor = item.warna.trim().ifEmpty { "Standar" }
        val cleanSize = item.ukuran.trim().ifEmpty { "All Size" }

        // 0. Jika id_varian <= 0 atau belum ketemu, cari berdasarkan (nama_produk, warna, ukuran)
        db.rawQuery(
            """
            SELECT v.id_varian
            FROM varian_produk v
            INNER JOIN produk p ON p.id_produk = v.id_produk
            WHERE LOWER(p.nama_produk) = LOWER(?)
              AND LOWER(v.warna) = LOWER(?)
              AND LOWER(v.ukuran) = LOWER(?)
            LIMIT 1
            """.trimIndent(),
            arrayOf(cleanProductName, cleanColor, cleanSize)
        ).use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }

        // 1. Pastikan kategori tersedia
        var categoryId = -1L
        db.rawQuery("SELECT id_kategori FROM kategori ORDER BY id_kategori ASC LIMIT 1", null).use { c ->
            if (c.moveToFirst()) categoryId = c.getLong(0)
        }
        if (categoryId <= 0L) {
            categoryId = db.insertWithOnConflict(
                "kategori",
                null,
                ContentValues().apply { put("nama_kategori", "Umum") },
                SQLiteDatabase.CONFLICT_IGNORE
            )
            if (categoryId <= 0L) {
                db.rawQuery("SELECT id_kategori FROM kategori LIMIT 1", null).use { c ->
                    if (c.moveToFirst()) categoryId = c.getLong(0)
                }
            }
        }

        // 2. Cari atau buat baris `produk` induk
        var productId = -1L
        db.rawQuery(
            "SELECT id_produk FROM produk WHERE LOWER(nama_produk) = LOWER(?) LIMIT 1",
            arrayOf(cleanProductName)
        ).use { c ->
            if (c.moveToFirst()) productId = c.getLong(0)
        }
        if (productId <= 0L) {
            val syncSku = "SYNC-VAR-${if (item.idVarian > 0L) item.idVarian else System.currentTimeMillis()}"
            productId = db.insertWithOnConflict(
                "produk",
                null,
                ContentValues().apply {
                    put("kode_produk", syncSku)
                    put("nama_produk", cleanProductName)
                    put("id_kategori", categoryId)
                    put("harga", item.hargaSatuan.coerceAtLeast(0L))
                    put("batas_stok_menipis", 3)
                    put("aktif", 1)
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
            if (productId <= 0L) {
                db.rawQuery(
                    "SELECT id_produk FROM produk WHERE kode_produk = ? OR LOWER(nama_produk) = LOWER(?) LIMIT 1",
                    arrayOf(syncSku, cleanProductName)
                ).use { c ->
                    if (c.moveToFirst()) productId = c.getLong(0)
                }
            }
        }

        // 3. Sisipkan `varian_produk` dengan ID varian asli jika memungkinkan
        val insertedVariantId = db.insertWithOnConflict(
            "varian_produk",
            null,
            ContentValues().apply {
                if (item.idVarian > 0L) put("id_varian", item.idVarian)
                put("id_produk", productId)
                put("warna", cleanColor)
                put("ukuran", cleanSize)
                put("jumlah_stok", item.jumlah.coerceAtLeast(1))
                put("aktif", 1)
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
        if (insertedVariantId > 0L) return insertedVariantId
        if (item.idVarian > 0L && variantExistsInDb(db, item.idVarian)) return item.idVarian

        // Jika bentrok UNIQUE (id_produk, warna, ukuran), gunakan id_varian yang sudah ada
        db.rawQuery(
            "SELECT id_varian FROM varian_produk WHERE id_produk = ? AND LOWER(warna) = LOWER(?) AND LOWER(ukuran) = LOWER(?) LIMIT 1",
            arrayOf(productId.toString(), cleanColor, cleanSize)
        ).use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }
        return item.idVarian
    }

    fun buildForeignKeyDiagnostic(
        db: SQLiteDatabase,
        userId: Long,
        customerId: Long?,
        orderId: Long?,
        items: List<ItemPesananModel>
    ): String {
        val userOk = userExistsInDb(db, userId)
        val custOk = customerId == null || customerExistsInDb(db, customerId)
        val orderOk = orderId == null || orderExistsInDb(db, orderId)
        val variantDiag = items.joinToString(", ") {
            "id_varian=${it.idVarian}(exists=${variantExistsInDb(db, it.idVarian)})"
        }
        return "FK Diagnostic -> id_pengguna=$userId(exists=$userOk), " +
            "id_pelanggan=$customerId(exists=$custOk), " +
            "id_pesanan=$orderId(exists=$orderOk), items=[$variantDiag]"
    }

    companion object {
        private const val DB_NAME = "dianny_collection.db"
        private const val DB_VERSION = 2

        @Volatile
        private var instance: DiannyDbHelper? = null

        fun init(context: Context): DiannyDbHelper {
            return instance ?: synchronized(this) {
                instance ?: DiannyDbHelper(context.applicationContext).also { instance = it }
            }
        }

        fun getInstance(): DiannyDbHelper {
            return checkNotNull(instance) {
                "DiannyDbHelper belum diinisialisasi. Pastikan DiannyApplication terdaftar di AndroidManifest.xml."
            }
        }
    }
}
