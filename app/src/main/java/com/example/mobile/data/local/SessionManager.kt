package com.example.mobile.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.mobile.data.auth.UserAccount
import com.example.mobile.data.auth.UserRole

class SessionManager private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun saveUser(user: UserAccount) {
        prefs.edit()
            .putLong(KEY_ID, user.idPengguna)
            .putString(KEY_UID, user.uid)
            .putString(KEY_NAME, user.name)
            .putString(KEY_EMAIL, user.email)
            .putString(KEY_ROLE, user.role.name)
            .apply()
    }

    fun getCurrentUser(): UserAccount? {
        val uid = prefs.getString(KEY_UID, null) ?: return null
        val name = prefs.getString(KEY_NAME, null) ?: return null
        val email = prefs.getString(KEY_EMAIL, null) ?: return null
        val roleName = prefs.getString(KEY_ROLE, UserRole.ADMIN.name) ?: UserRole.ADMIN.name
        val role = runCatching { UserRole.valueOf(roleName) }.getOrDefault(UserRole.ADMIN)
        val id = prefs.getLong(KEY_ID, 1L)
        return UserAccount(
            uid = uid,
            name = name,
            email = email,
            role = role,
            idPengguna = id
        )
    }

    fun isOwner(): Boolean = getCurrentUser()?.role == UserRole.OWNER

    fun currentUserId(): Long = getCurrentUser()?.idPengguna ?: 1L

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREF_NAME = "dianny_session_prefs"
        private const val KEY_ID = "id_pengguna"
        private const val KEY_UID = "uid_firebase"
        private const val KEY_NAME = "nama"
        private const val KEY_EMAIL = "email"
        private const val KEY_ROLE = "peran"

        @Volatile
        private var instance: SessionManager? = null

        fun init(context: Context): SessionManager {
            return instance ?: synchronized(this) {
                instance ?: SessionManager(context.applicationContext).also { instance = it }
            }
        }

        fun getInstance(): SessionManager {
            return checkNotNull(instance) {
                "SessionManager belum diinisialisasi."
            }
        }
    }
}
