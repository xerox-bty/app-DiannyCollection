package com.example.mobile.util

import java.util.concurrent.atomic.AtomicLong

/**
 * Penanda versi perubahan data ringan agar Fragment tab yang sedang tersembunyi
 * (pola add/show/hide) hanya memanggil refreshData() saat benar-benar ada perubahan data.
 */
object DataChangeTracker {

    private val globalVersion = AtomicLong(1L)

    fun currentVersion(): Long = globalVersion.get()

    fun markOrdersChanged() {
        globalVersion.incrementAndGet()
    }

    fun markProductsChanged() {
        globalVersion.incrementAndGet()
    }

    fun markStockChanged() {
        globalVersion.incrementAndGet()
    }

    fun markAllChanged() {
        globalVersion.incrementAndGet()
    }
}
