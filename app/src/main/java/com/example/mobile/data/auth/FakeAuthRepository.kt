package com.example.mobile.data.auth

import android.os.Handler
import android.os.Looper
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.local.SessionManager

class FakeAuthRepository private constructor() : AuthRepository {

    override fun login(email: String, password: String, callback: (Result<UserAccount>) -> Unit) {
        Handler(Looper.getMainLooper()).postDelayed({
            if (password.length < 6) {
                callback(Result.failure(Exception("Kata sandi minimal 6 karakter.")))
                return@postDelayed
            }

            val account = findUserByEmail(email)
            if (account == null) {
                callback(Result.failure(Exception("Akun tidak ditemukan. Gunakan anni@diannycollection.id atau dianny@diannycollection.id.")))
            } else if (!account.aktif) {
                callback(Result.failure(Exception("Akun Anda sedang dinonaktifkan.")))
            } else {
                SessionManager.getInstance().saveUser(account)
                callback(Result.success(account))
            }
        }, 250)
    }

    private fun findUserByEmail(email: String): UserAccount? {
        val db = DiannyDbHelper.getInstance().readableDatabase
        db.rawQuery(
            """
            SELECT id_pengguna, uid_firebase, nama, email, peran, aktif
            FROM pengguna
            WHERE LOWER(email) = LOWER(?)
            LIMIT 1
            """.trimIndent(),
            arrayOf(email.trim())
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val roleStr = cursor.getString(4)
            val role = if (roleStr.equals("owner", ignoreCase = true)) UserRole.OWNER else UserRole.ADMIN
            return UserAccount(
                idPengguna = cursor.getLong(0),
                uid = cursor.getString(1),
                name = cursor.getString(2),
                email = cursor.getString(3),
                role = role,
                aktif = cursor.getInt(5) == 1
            )
        }
    }

    override fun getCurrentUser(): UserAccount? = SessionManager.getInstance().getCurrentUser()

    override fun logout() {
        SessionManager.getInstance().clear()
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
