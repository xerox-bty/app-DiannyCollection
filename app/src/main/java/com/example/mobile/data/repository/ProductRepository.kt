package com.example.mobile.data.repository

import android.content.ContentValues
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.Kategori
import com.example.mobile.data.model.ProdukWithVarian
import com.example.mobile.data.model.StockChangeType
import com.example.mobile.data.model.VarianProduk
import com.example.mobile.data.model.VariantStockInput
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.util.DataChangeTracker

interface ProductRepository {
    fun getCategories(): List<Kategori>
    fun getAllProducts(): List<ProductItem>
    fun getProductsByCategory(category: String): List<ProductItem>
    fun getAllProductsWithVariants(categoryFilter: String = "Semua", query: String = ""): List<ProdukWithVarian>
    fun getProductWithVariantsById(productId: Long): ProdukWithVarian?
    fun addProduct(item: ProductItem)
    fun saveProductWithVariants(
        productId: Long?,
        sku: String,
        name: String,
        categoryName: String,
        price: Long,
        photoPath: String?,
        lowStockLimit: Int,
        color: String,
        selectedSizes: List<String>,
        initialStockPerVariant: Int
    ): Result<Long>
    fun saveProductWithVariantMatrix(
        productId: Long?,
        sku: String,
        name: String,
        categoryName: String,
        price: Long,
        photoPath: String?,
        lowStockLimit: Int,
        variants: List<VariantStockInput>
    ): Result<Long>
}

class LocalProductRepository private constructor() : ProductRepository {

    private val dbHelper get() = DiannyDbHelper.getInstance()

    override fun getCategories(): List<Kategori> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<Kategori>()
        db.rawQuery("SELECT id_kategori, nama_kategori FROM kategori ORDER BY id_kategori ASC", null).use { c ->
            while (c.moveToNext()) {
                list.add(Kategori(c.getLong(0), c.getString(1)))
            }
        }
        return list
    }

    override fun getAllProducts(): List<ProductItem> {
        return getAllProductsWithVariants().map { it.toLegacyProductItem() }
    }

    override fun getProductsByCategory(category: String): List<ProductItem> {
        return getAllProductsWithVariants(categoryFilter = category).map { it.toLegacyProductItem() }
    }

    override fun getAllProductsWithVariants(categoryFilter: String, query: String): List<ProdukWithVarian> {
        val db = dbHelper.readableDatabase
        val args = mutableListOf<String>()
        val where = StringBuilder("WHERE p.aktif = 1")
        if (!categoryFilter.equals("Semua", ignoreCase = true) && categoryFilter.isNotBlank()) {
            where.append(" AND LOWER(k.nama_kategori) = LOWER(?)")
            args.add(categoryFilter.trim())
        }
        if (query.isNotBlank()) {
            where.append(" AND (LOWER(p.nama_produk) LIKE LOWER(?) OR LOWER(p.kode_produk) LIKE LOWER(?))")
            val pattern = "%${query.trim()}%"
            args.add(pattern)
            args.add(pattern)
        }

        val products = mutableListOf<ProdukWithVarian>()
        db.rawQuery(
            """
            SELECT p.id_produk, p.kode_produk, p.nama_produk, p.id_kategori, k.nama_kategori,
                   p.harga, p.path_foto, p.batas_stok_menipis, p.aktif
            FROM produk p
            INNER JOIN kategori k ON k.id_kategori = p.id_kategori
            $where
            ORDER BY p.id_produk DESC
            """.trimIndent(),
            args.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                val productId = c.getLong(0)
                products.add(
                    ProdukWithVarian(
                        idProduk = productId,
                        kodeProduk = c.getString(1),
                        namaProduk = c.getString(2),
                        idKategori = c.getLong(3),
                        namaKategori = c.getString(4),
                        harga = c.getLong(5),
                        pathFoto = if (c.isNull(6)) null else c.getString(6),
                        batasStokMenipis = c.getInt(7),
                        aktif = c.getInt(8) == 1,
                        varians = loadVariantsForProduct(productId)
                    )
                )
            }
        }
        return products
    }

    override fun getProductWithVariantsById(productId: Long): ProdukWithVarian? {
        val db = dbHelper.readableDatabase
        db.rawQuery(
            """
            SELECT p.id_produk, p.kode_produk, p.nama_produk, p.id_kategori, k.nama_kategori,
                   p.harga, p.path_foto, p.batas_stok_menipis, p.aktif
            FROM produk p
            INNER JOIN kategori k ON k.id_kategori = p.id_kategori
            WHERE p.id_produk = ?
            LIMIT 1
            """.trimIndent(),
            arrayOf(productId.toString())
        ).use { c ->
            if (!c.moveToFirst()) return null
            return ProdukWithVarian(
                idProduk = c.getLong(0),
                kodeProduk = c.getString(1),
                namaProduk = c.getString(2),
                idKategori = c.getLong(3),
                namaKategori = c.getString(4),
                harga = c.getLong(5),
                pathFoto = if (c.isNull(6)) null else c.getString(6),
                batasStokMenipis = c.getInt(7),
                aktif = c.getInt(8) == 1,
                varians = loadVariantsForProduct(productId)
            )
        }
    }

    private fun loadVariantsForProduct(productId: Long): List<VarianProduk> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<VarianProduk>()
        db.rawQuery(
            """
            SELECT id_varian, id_produk, warna, ukuran, jumlah_stok, aktif
            FROM varian_produk
            WHERE id_produk = ? AND aktif = 1
            ORDER BY id_varian ASC
            """.trimIndent(),
            arrayOf(productId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    VarianProduk(
                        idVarian = c.getLong(0),
                        idProduk = c.getLong(1),
                        warna = c.getString(2),
                        ukuran = c.getString(3),
                        jumlahStok = c.getInt(4),
                        aktif = c.getInt(5) == 1
                    )
                )
            }
        }
        return list
    }

    override fun addProduct(item: ProductItem) {
        saveProductWithVariants(
            productId = null,
            sku = item.sku,
            name = item.name,
            categoryName = item.category,
            price = item.price,
            photoPath = null,
            lowStockLimit = item.lowStockLimit,
            color = "Marun",
            selectedSizes = listOf("M"),
            initialStockPerVariant = item.stock
        )
    }

    override fun saveProductWithVariants(
        productId: Long?,
        sku: String,
        name: String,
        categoryName: String,
        price: Long,
        photoPath: String?,
        lowStockLimit: Int,
        color: String,
        selectedSizes: List<String>,
        initialStockPerVariant: Int
    ): Result<Long> {
        val cleanColor = color.trim().ifEmpty { "Marun" }
        val sizes = selectedSizes.map { it.trim() }.filter { it.isNotEmpty() }.distinct().ifEmpty { listOf("All Size") }
        val safeStock = initialStockPerVariant.coerceAtLeast(0)
        val matrix = sizes.map { size ->
            VariantStockInput(warna = cleanColor, ukuran = size, jumlahStok = safeStock)
        }
        return saveProductWithVariantMatrix(
            productId = productId,
            sku = sku,
            name = name,
            categoryName = categoryName,
            price = price,
            photoPath = photoPath,
            lowStockLimit = lowStockLimit,
            variants = matrix
        )
    }

    override fun saveProductWithVariantMatrix(
        productId: Long?,
        sku: String,
        name: String,
        categoryName: String,
        price: Long,
        photoPath: String?,
        lowStockLimit: Int,
        variants: List<VariantStockInput>
    ): Result<Long> {
        val cleanName = name.trim()
        val cleanedVariants = variants
            .mapNotNull { v ->
                val w = v.warna.trim()
                val u = v.ukuran.trim()
                if (w.isEmpty() || u.isEmpty()) null
                else VariantStockInput(warna = w, ukuran = u, jumlahStok = v.jumlahStok.coerceAtLeast(0))
            }
            .distinctBy { "${it.warna.lowercase()}|${it.ukuran.lowercase()}" }

        if (cleanedVariants.isEmpty()) {
            return Result.failure(Exception("Minimal 1 kombinasi varian warna dan ukuran harus tersedia."))
        }

        val safeLimit = lowStockLimit.coerceAtLeast(0)
        val finalSku = sku.trim().ifEmpty { generateSku(categoryName) }.uppercase()

        val db = dbHelper.writableDatabase
        return try {
            db.beginTransaction()

            val categoryId = getOrCreateCategoryId(categoryName)
            val userId = dbHelper.ensureActiveUserInDb(db)
            val now = System.currentTimeMillis()

            val savedProductId: Long = if (productId == null || productId <= 0L) {
                val id = db.insertOrThrow("produk", null, ContentValues().apply {
                    put("kode_produk", finalSku)
                    put("nama_produk", cleanName)
                    put("id_kategori", categoryId)
                    put("harga", price)
                    if (photoPath != null) put("path_foto", photoPath) else putNull("path_foto")
                    put("batas_stok_menipis", safeLimit)
                    put("aktif", 1)
                })
                cleanedVariants.forEach { variant ->
                    val variantId = db.insertOrThrow("varian_produk", null, ContentValues().apply {
                        put("id_produk", id)
                        put("warna", variant.warna)
                        put("ukuran", variant.ukuran)
                        put("jumlah_stok", variant.jumlahStok)
                        put("aktif", 1)
                    })
                    if (variant.jumlahStok > 0) {
                        db.insert("riwayat_stok", null, ContentValues().apply {
                            put("id_varian", variantId)
                            put("id_pengguna", userId)
                            putNull("id_pesanan")
                            put("jenis_perubahan", StockChangeType.MASUK.dbValue)
                            put("jumlah", variant.jumlahStok)
                            put("keterangan", "Stok awal produk baru $finalSku (${variant.warna}/${variant.ukuran})")
                            put("waktu", now)
                        })
                    }
                }
                id
            } else {
                db.update(
                    "produk",
                    ContentValues().apply {
                        put("kode_produk", finalSku)
                        put("nama_produk", cleanName)
                        put("id_kategori", categoryId)
                        put("harga", price)
                        if (photoPath != null) put("path_foto", photoPath)
                        put("batas_stok_menipis", safeLimit)
                    },
                    "id_produk = ?",
                    arrayOf(productId.toString())
                )

                val keptVariantIds = mutableSetOf<Long>()
                cleanedVariants.forEach { variant ->
                    val existingVariant = findVariantIdAndStock(productId, variant.warna, variant.ukuran)
                    if (existingVariant == null) {
                        val newVariantId = db.insertOrThrow("varian_produk", null, ContentValues().apply {
                            put("id_produk", productId)
                            put("warna", variant.warna)
                            put("ukuran", variant.ukuran)
                            put("jumlah_stok", variant.jumlahStok)
                            put("aktif", 1)
                        })
                        keptVariantIds.add(newVariantId)
                        if (variant.jumlahStok > 0) {
                            db.insert("riwayat_stok", null, ContentValues().apply {
                                put("id_varian", newVariantId)
                                put("id_pengguna", userId)
                                putNull("id_pesanan")
                                put("jenis_perubahan", StockChangeType.MASUK.dbValue)
                                put("jumlah", variant.jumlahStok)
                                put("keterangan", "Varian baru $finalSku (${variant.warna}/${variant.ukuran})")
                                put("waktu", now)
                            })
                        }
                    } else {
                        val (existingId, oldStock) = existingVariant
                        keptVariantIds.add(existingId)
                        db.update(
                            "varian_produk",
                            ContentValues().apply {
                                put("jumlah_stok", variant.jumlahStok)
                                put("aktif", 1)
                            },
                            "id_varian = ?",
                            arrayOf(existingId.toString())
                        )
                        val delta = variant.jumlahStok - oldStock
                        if (delta != 0) {
                            db.insert("riwayat_stok", null, ContentValues().apply {
                                put("id_varian", existingId)
                                put("id_pengguna", userId)
                                putNull("id_pesanan")
                                put("jenis_perubahan", StockChangeType.KOREKSI.dbValue)
                                put("jumlah", kotlin.math.abs(delta))
                                put("keterangan", "Penyesuaian stok ${variant.warna}/${variant.ukuran}: $oldStock -> ${variant.jumlahStok}")
                                put("waktu", now)
                            })
                        }
                    }
                }

                db.rawQuery(
                    "SELECT id_varian FROM varian_produk WHERE id_produk = ? AND aktif = 1",
                    arrayOf(productId.toString())
                ).use { c ->
                    while (c.moveToNext()) {
                        val vId = c.getLong(0)
                        if (!keptVariantIds.contains(vId)) {
                            db.update(
                                "varian_produk",
                                ContentValues().apply { put("aktif", 0) },
                                "id_varian = ?",
                                arrayOf(vId.toString())
                            )
                        }
                    }
                }

                productId
            }

            db.setTransactionSuccessful()
            DataChangeTracker.markProductsChanged()
            val firstVariant = cleanedVariants.first()
            ApiSyncManager.pushProductAsync(
                productId = productId,
                sku = finalSku,
                name = cleanName,
                categoryName = categoryName,
                price = price,
                photoPath = photoPath,
                lowStockLimit = safeLimit,
                color = firstVariant.warna,
                sizes = cleanedVariants.map { it.ukuran }.distinct(),
                initialStock = firstVariant.jumlahStok,
                variants = cleanedVariants
            )
            Result.success(savedProductId)
        } catch (e: Exception) {
            val msg = if (e.message?.contains("UNIQUE", ignoreCase = true) == true) {
                "Kode SKU \"$finalSku\" sudah digunakan produk lain."
            } else {
                e.message ?: "Gagal menyimpan produk."
            }
            Result.failure(Exception(msg))
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    private fun findVariantIdAndStock(productId: Long, color: String, size: String): Pair<Long, Int>? {
        val db = dbHelper.readableDatabase
        db.rawQuery(
            "SELECT id_varian, jumlah_stok FROM varian_produk WHERE id_produk = ? AND LOWER(warna) = LOWER(?) AND LOWER(ukuran) = LOWER(?) LIMIT 1",
            arrayOf(productId.toString(), color, size)
        ).use { c ->
            return if (c.moveToFirst()) Pair(c.getLong(0), c.getInt(1)) else null
        }
    }

    private fun getOrCreateCategoryId(categoryName: String): Long {
        val clean = categoryName.trim().ifEmpty { "Kebaya" }
        val db = dbHelper.writableDatabase
        db.rawQuery(
            "SELECT id_kategori FROM kategori WHERE LOWER(nama_kategori) = LOWER(?) LIMIT 1",
            arrayOf(clean)
        ).use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }
        return db.insertOrThrow("kategori", null, ContentValues().apply {
            put("nama_kategori", clean)
        })
    }

    private fun generateSku(categoryName: String): String {
        val prefix = when {
            categoryName.contains("Kebaya", ignoreCase = true) -> "KBY"
            categoryName.contains("Bali", ignoreCase = true) -> "BLI"
            categoryName.contains("Kaos", ignoreCase = true) -> "KOS"
            categoryName.contains("Sandal", ignoreCase = true) -> "SDL"
            categoryName.contains("Ibadah", ignoreCase = true) -> "IBD"
            else -> "PRD"
        }
        val num = (System.currentTimeMillis() % 900 + 100).toInt()
        return "$prefix-$num"
    }

    private fun ProdukWithVarian.toLegacyProductItem(): ProductItem {
        return ProductItem(
            id = idProduk.toString(),
            sku = kodeProduk,
            name = namaProduk,
            category = namaKategori,
            price = harga,
            stock = totalStok,
            lowStockLimit = batasStokMenipis
        )
    }

    companion object {
        @Volatile
        private var instance: LocalProductRepository? = null

        fun getInstance(): LocalProductRepository {
            return instance ?: synchronized(this) {
                instance ?: LocalProductRepository().also { instance = it }
            }
        }
    }
}
