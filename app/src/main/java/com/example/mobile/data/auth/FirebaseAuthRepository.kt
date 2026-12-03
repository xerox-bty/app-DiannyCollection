package com.example.mobile.data.auth

import android.content.ContentValues
import android.os.Handler
import android.os.Looper
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.data.remote.DiannyApiClient
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.util.concurrent.Executors

class FirebaseAuthRepository private constructor() : AuthRepository {

    private val firebaseAuth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun login(email: String, password: String, callback: (Result<UserAccount>) -> Unit) {
        if (password.length < 6) {
            callback(Result.failure(Exception("Kata sandi minimal 6 karakter.")))
            return
        }

        firebaseAuth.signInWithEmailAndPassword(email.trim(), password)
            .addOnSuccessListener { authResult ->
                val fbUser = authResult.user
                if (fbUser == null) {
                    callback(Result.failure(Exception("Gagal membaca sesi pengguna Firebase.")))
                    return@addOnSuccessListener
                }
                resolveRoleFromBackendOrLocal(fbUser.uid, fbUser.email ?: email.trim(), callback)
            }
            .addOnFailureListener { err ->
                val msg = err.localizedMessage ?: "Login Firebase gagal. Periksa email & kata sandi Anda."
                callback(Result.failure(Exception(msg)))
            }
    }

    private fun resolveRoleFromBackendOrLocal(
        uid: String,
        email: String,
        callback: (Result<UserAccount>) -> Unit
    ) {
        executor.execute {
            val payload = JSONObject().apply {
                put("uid_firebase", uid)
                put("email", email)
            }
            val remoteRes = DiannyApiClient.post("auth.php", payload)

            val resolved: Result<UserAccount> = if (remoteRes.isSuccess) {
                val data = remoteRes.getOrThrow().getJSONObject("data")
                val roleStr = data.getString("peran")
                val role = if (roleStr.equals("owner", ignoreCase = true)) UserRole.OWNER else UserRole.ADMIN
                val user = UserAccount(
                    uid = data.getString("uid_firebase"),
                    name = data.getString("nama"),
                    email = data.getString("email"),
                    role = role,
                    idPengguna = data.getLong("id_pengguna"),
                    aktif = data.optBoolean("aktif", true)
                )
                cacheUserLocally(user)
                SessionManager.getInstance().saveUser(user)
                ApiSyncManager.pullAllFromServer()
                Result.success(user)
            } else {
                val localUser = findLocalUserByUidOrEmail(uid, email)
                if (localUser != null && localUser.aktif) {
                    val updated = localUser.copy(uid = uid)
                    cacheUserLocally(updated)
                    SessionManager.getInstance().saveUser(updated)
                    Result.success(updated)
                } else {
                    val serverErr = remoteRes.exceptionOrNull()?.message
                    Result.failure(
                        Exception(
                            serverErr ?: "Akun Firebase berhasil login, tetapi profil role tidak ditemukan di database."
                        )
                    )
                }
            }

            mainHandler.post { callback(resolved) }
        }
    }

    private fun cacheUserLocally(user: UserAccount) {
        val db = DiannyDbHelper.getInstance().writableDatabase
        val roleStr = if (user.role == UserRole.OWNER) "owner" else "admin"
        val updated = db.update(
            "pengguna",
            ContentValues().apply {
                put("uid_firebase", user.uid)
                put("nama", user.name)
                put("peran", roleStr)
                put("aktif", if (user.aktif) 1 else 0)
            },
            "LOWER(email) = LOWER(?)",
            arrayOf(user.email)
        )
        if (updated == 0) {
            db.insert("pengguna", null, ContentValues().apply {
                put("id_pengguna", user.idPengguna)
                put("uid_firebase", user.uid)
                put("nama", user.name)
                put("email", user.email)
                put("peran", roleStr)
                put("aktif", if (user.aktif) 1 else 0)
            })
        }
    }

    private fun findLocalUserByUidOrEmail(uid: String, email: String): UserAccount? {
        val db = DiannyDbHelper.getInstance().readableDatabase
        db.rawQuery(
            """
            SELECT id_pengguna, uid_firebase, nama, email, peran, aktif
            FROM pengguna
            WHERE uid_firebase = ? OR LOWER(email) = LOWER(?)
            LIMIT 1
            """.trimIndent(),
            arrayOf(uid, email)
        ).use { c ->
            if (!c.moveToFirst()) return null
            val role = if (c.getString(4).equals("owner", ignoreCase = true)) UserRole.OWNER else UserRole.ADMIN
            return UserAccount(
                idPengguna = c.getLong(0),
                uid = c.getString(1),
                name = c.getString(2),
                email = c.getString(3),
                role = role,
                aktif = c.getInt(5) == 1
            )
        }
    }

    override fun getCurrentUser(): UserAccount? {
        val session = SessionManager.getInstance().getCurrentUser()
        val fbUser = firebaseAuth.currentUser
        return if (session != null && fbUser != null) session else null
    }

    override fun logout() {
        runCatching { firebaseAuth.signOut() }
        SessionManager.getInstance().clear()
    }

    companion object {
        @Volatile
        private var instance: FirebaseAuthRepository? = null

        fun getInstance(): FirebaseAuthRepository {
            return instance ?: synchronized(this) {
                instance ?: FirebaseAuthRepository().also { instance = it }
            }
        }
    }
}
