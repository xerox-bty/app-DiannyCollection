package com.example.mobile.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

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
                nomor_wa TEXT NOT NULL UNIQUE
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

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS riwayat_stok")
        db.execSQL("DROP TABLE IF EXISTS item_pesanan")
        db.execSQL("DROP TABLE IF EXISTS pesanan")
        db.execSQL("DROP TABLE IF EXISTS pelanggan")
        db.execSQL("DROP TABLE IF EXISTS varian_produk")
        db.execSQL("DROP TABLE IF EXISTS produk")
        db.execSQL("DROP TABLE IF EXISTS pengguna")
        db.execSQL("DROP TABLE IF EXISTS kategori")
        onCreate(db)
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

    companion object {
        private const val DB_NAME = "dianny_collection.db"
        private const val DB_VERSION = 1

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
