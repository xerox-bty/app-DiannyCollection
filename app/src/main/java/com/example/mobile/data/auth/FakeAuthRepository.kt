package com.example.mobile.data.auth

import android.os.Handler
import android.os.Looper

/**
 * [DEBUG ONLY - IMPLEMENTASI PENYEDIA AUTH SEMENTARA]
 * Implementasi sementara ini digunakan untuk menguji alur otentikasi & peran pengguna
 * sebelum integrasi Firebase Auth & Backend REST API dipasang di lingkungan produksi.
 *
 * Catatan Keamanan: HANYA untuk lingkungan DEBUG / PENGUJIAN LOKAL.
 */
class FakeAuthRepository private constructor() : AuthRepository {

    private var currentUserAccount: UserAccount? = null

    private val accounts = listOf(
        UserAccount("usr_admin_01", "Anni Sukartini", "anni@diannycollection.id", UserRole.ADMIN),
        UserAccount("usr_owner_01", "Bu Dianny", "dianny@diannycollection.id", UserRole.OWNER)
    )

    override fun login(email: String, password: String, callback: (Result<UserAccount>) -> Unit) {
        Handler(Looper.getMainLooper()).postDelayed({
            if (password.length < 6) {
                callback(Result.failure(Exception("Kata sandi minimal 6 karakter.")))
                return@postDelayed
            }

            val foundAccount = accounts.find { it.email.equals(email, ignoreCase = true) }
            if (foundAccount != null) {
                currentUserAccount = foundAccount
                callback(Result.success(foundAccount))
            } else {
                callback(Result.failure(Exception("Akun tidak ditemukan. Pastikan email terdaftar di toko.")))
            }
        }, 600)
    }

    override fun getCurrentUser(): UserAccount? = currentUserAccount

    override fun logout() {
        currentUserAccount = null
    }

    companion object {
        @Volatile
        private var instance: FakeAuthRepository? = null

        fun getInstance(): FakeAuthRepository {
            return instance ?: synchronized(this) {
                instance ?: FakeAuthRepository().also { instance = it }
            }
        }
    }
}