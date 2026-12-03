package com.example.mobile.data.model

enum class OrderStatus(val dbValue: String, val label: String) {
    DRAFT("draft", "Draft"),
    SIAP_DICEK("siap_dicek", "Siap Dicek"),
    MENUNGGU_BALASAN("menunggu_balasan", "Menunggu Balasan"),
    TERKONFIRMASI("terkonfirmasi", "Terkonfirmasi"),
    DIBATALKAN("dibatalkan", "Dibatalkan");

    companion object {
        fun fromDbValue(value: String?): OrderStatus {
            return entries.firstOrNull {
                it.dbValue.equals(value, ignoreCase = true) ||
                    it.label.equals(value, ignoreCase = true)
            } ?: SIAP_DICEK
        }
    }
}

enum class StockChangeType(val dbValue: String) {
    MASUK("masuk"),
    KELUAR("keluar"),
    KOREKSI("koreksi"),
    BATAL_PESANAN("batal_pesanan")
}

data class Kategori(
    val idKategori: Long,
    val namaKategori: String
)

data class VarianProduk(
    val idVarian: Long,
    val idProduk: Long,
    val warna: String,
    val ukuran: String,
    val jumlahStok: Int,
    val aktif: Boolean = true
)

data class VariantStockInput(
    val warna: String,
    val ukuran: String,
    val jumlahStok: Int
)

data class ProdukWithVarian(
    val idProduk: Long,
    val kodeProduk: String,
    val namaProduk: String,
    val idKategori: Long,
    val namaKategori: String,
    val harga: Long,
    val pathFoto: String? = null,
    val batasStokMenipis: Int = 3,
    val aktif: Boolean = true,
    val varians: List<VarianProduk> = emptyList()
) {
    val totalStok: Int get() = varians.filter { it.aktif }.sumOf { it.jumlahStok }
    val isOutOfStock: Boolean get() = totalStok <= 0
    val isLowStock: Boolean get() = totalStok in 1..batasStokMenipis
}

data class VarianStokDetail(
    val idVarian: Long,
    val idProduk: Long,
    val kodeProduk: String,
    val namaProduk: String,
    val namaKategori: String,
    val warna: String,
    val ukuran: String,
    val harga: Long,
    val jumlahStok: Int,
    val batasStokMenipis: Int
) {
    val isOut: Boolean get() = jumlahStok <= 0
    val isLow: Boolean get() = jumlahStok in 1..batasStokMenipis
    val isSafe: Boolean get() = jumlahStok > batasStokMenipis
    val displayTitle: String get() = "$namaProduk ($warna · $ukuran)"
}

data class Pelanggan(
    val idPelanggan: Long,
    val namaPelanggan: String,
    val nomorWa: String
)

data class ItemPesananModel(
    val idItem: Long = 0L,
    val idPesanan: Long = 0L,
    val idVarian: Long,
    val namaProduk: String,
    val warna: String,
    val ukuran: String,
    val hargaSatuan: Long,
    val jumlah: Int
) {
    val subtotal: Long get() = hargaSatuan * jumlah
    val displayLabel: String get() = "$namaProduk ($warna, $ukuran)"
}

data class PesananWithItems(
    val idPesanan: Long,
    val kodePesanan: String,
    val idPelanggan: Long?,
    val namaPelanggan: String,
    val nomorWa: String,
    val idPengguna: Long,
    val status: OrderStatus,
    val ekspedisi: String?,
    val alamat: String?,
    val metodeBayar: String?,
    val totalHarga: Long,
    val catatan: String?,
    val waktuDibuat: Long,
    val waktuDiperbarui: Long,
    val items: List<ItemPesananModel> = emptyList()
) {
    val itemsSummary: String
        get() {
            if (items.isEmpty()) return "Belum ada produk"
            val first = items.first()
            return if (items.size == 1) {
                "${first.namaProduk} (${first.ukuran}) ×${first.jumlah}"
            } else {
                "${first.namaProduk} ×${first.jumlah}, +${items.size - 1} lainnya"
            }
        }
}

data class RiwayatStokModel(
    val idRiwayat: Long,
    val idVarian: Long,
    val idPengguna: Long,
    val idPesanan: Long?,
    val jenisPerubahan: StockChangeType,
    val jumlah: Int,
    val keterangan: String?,
    val waktu: Long
)

data class TopProductStat(
    val namaProduk: String,
    val totalTerjual: Int,
    val totalOmzet: Long
)

data class DailySalesPoint(
    val dayLabel: String,
    val revenue: Long
)

data class DetailedSalesReport(
    val totalRevenueWeek: Long,
    val totalRevenueMonth: Long,
    val completedOrdersWeek: Int,
    val completedOrdersMonth: Int,
    val cancelledOrdersWeek: Int,
    val cancelledOrdersMonth: Int,
    val dailyTrendWeek: List<DailySalesPoint>,
    val topProductsWeek: List<TopProductStat>,
    val topProductsMonth: List<TopProductStat>
)
