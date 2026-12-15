package com.example.mobile.data.auth

import android.content.ContentValues
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.data.remote.DiannyApiClient
import com.example.mobile.data.remote.FirebaseRealtimeHelper
import com.example.mobile.data.repository.LocalAdminAccountRepository
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import org.json.JSONObject
import java.util.concurrent.Executors

class FirebaseAuthRepository private constructor() : AuthRepository {

    private val firebaseAuth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private data class RtdbUserProfile(
        val nama: String,
        val email: String,
        val hp: String,
        val role: UserRole,
        val isActive: Boolean
    )

    override fun login(email: String, password: String, callback: (Result<UserAccount>) -> Unit) {
        if (password.length < 6) {
            callback(Result.failure(Exception("Kata sandi minimal 6 karakter.")))
            return
        }

        val cleanEmail = email.trim().lowercase()
        firebaseAuth.signInWithEmailAndPassword(cleanEmail, password)
            .addOnSuccessListener { authResult ->
                val fbUser = authResult.user
                if (fbUser == null) {
                    callback(Result.failure(Exception("Gagal memuat sesi akun. Silakan coba lagi.")))
                    return@addOnSuccessListener
                }

                // Segarkan status user agar isEmailVerified selalu terbaru
                fbUser.reload().addOnCompleteListener {
                    val verifiedEmail = fbUser.email ?: cleanEmail
                    val isLegacyInternalSeed = verifiedEmail.endsWith("@diannycollection.id", ignoreCase = true)

                    if (!isLegacyInternalSeed && !fbUser.isEmailVerified) {
                        runCatching { firebaseAuth.signOut() }
                        callback(
                            Result.failure(
                                EmailNotVerifiedException(
                                    email = verifiedEmail,
                                    message = "Email belum diaktivasi. Silakan cek kotak masuk (atau folder spam) email $verifiedEmail lalu klik tautan aktivasi."
                                )
                            )
                        )
                        return@addOnCompleteListener
                    }

                    checkRtdbThenResolve(fbUser.uid, verifiedEmail, callback)
                }
            }
            .addOnFailureListener { err ->
                val msg = when (err) {
                    is FirebaseAuthInvalidCredentialsException,
                    is FirebaseAuthInvalidUserException ->
                        "Email atau kata sandi tidak sesuai. Silakan periksa kembali."
                    is FirebaseNetworkException ->
                        "Tidak ada koneksi internet. Periksa jaringan Anda lalu coba lagi."
                    else ->
                        "Gagal masuk ke akun. Periksa email dan kata sandi Anda."
                }
                callback(Result.failure(Exception(msg)))
            }
    }

    override fun resendVerificationEmail(
        email: String,
        password: String,
        callback: (Result<String>) -> Unit
    ) {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isEmpty() || password.length < 6) {
            callback(Result.failure(Exception("Masukkan email dan kata sandi Anda terlebih dahulu.")))
            return
        }

        firebaseAuth.signInWithEmailAndPassword(cleanEmail, password)
            .addOnSuccessListener { authResult ->
                val fbUser = authResult.user
                if (fbUser == null) {
                    callback(Result.failure(Exception("Gagal memuat data akun. Silakan coba lagi.")))
                    return@addOnSuccessListener
                }
                if (fbUser.isEmailVerified) {
                    runCatching { firebaseAuth.signOut() }
                    callback(Result.success("Email Anda sudah aktif! Silakan tekan tombol Masuk kembali."))
                    return@addOnSuccessListener
                }
                fbUser.sendEmailVerification()
                    .addOnSuccessListener {
                        runCatching { firebaseAuth.signOut() }
                        callback(
                            Result.success(
                                "Tautan aktivasi baru telah dikirim ke $cleanEmail. Silakan cek Kotak Masuk atau Spam."
                            )
                        )
                    }
                    .addOnFailureListener { err ->
                        runCatching { firebaseAuth.signOut() }
                        val msg = if (err is FirebaseNetworkException) {
                            "Tidak ada koneksi internet. Periksa jaringan Anda lalu coba lagi."
                        } else {
                            "Gagal mengirim ulang tautan aktivasi. Tunggu beberapa saat lalu coba lagi."
                        }
                        callback(Result.failure(Exception(msg)))
                    }
            }
            .addOnFailureListener { err ->
                val msg = if (err is FirebaseNetworkException) {
                    "Tidak ada koneksi internet. Periksa jaringan Anda lalu coba lagi."
                } else {
                    "Email atau kata sandi tidak sesuai."
                }
                callback(Result.failure(Exception(msg)))
            }
    }

    private fun checkRtdbThenResolve(
        uid: String,
        email: String,
        callback: (Result<UserAccount>) -> Unit
    ) {
        var resolvedOnce = false
        val timeoutRunnable = Runnable {
            if (!resolvedOnce) {
                resolvedOnce = true
                Log.w(TAG, "RTDB timeout saat login, lanjut cek MySQL/lokal.")
                resolveRoleFromBackendOrLocal(uid, email, null, callback)
            }
        }
        mainHandler.postDelayed(timeoutRunnable, 3500L)

        runCatching {
            FirebaseRealtimeHelper.userRef(uid).get()
                .addOnSuccessListener { snapshot ->
                    if (resolvedOnce) return@addOnSuccessListener
                    resolvedOnce = true
                    mainHandler.removeCallbacks(timeoutRunnable)

                    val rtdbProfile = if (snapshot.exists()) {
                        val activeAny = snapshot.child("is_active").value
                        val isActive = when (activeAny) {
                            is Long -> activeAny == 1L
                            is Int -> activeAny == 1
                            is Boolean -> activeAny
                            is String -> activeAny == "1" || activeAny.equals("true", ignoreCase = true)
                            else -> true
                        }
                        val roleStr = snapshot.child("role").getValue(String::class.java) ?: "admin"
                        val role = if (roleStr.equals("owner", ignoreCase = true)) UserRole.OWNER else UserRole.ADMIN
                        RtdbUserProfile(
                            nama = snapshot.child("nama").getValue(String::class.java) ?: email.substringBefore("@"),
                            email = snapshot.child("email").getValue(String::class.java) ?: email,
                            hp = snapshot.child("hp").getValue(String::class.java) ?: "",
                            role = role,
                            isActive = isActive
                        )
                    } else {
                        null
                    }

                    if (rtdbProfile != null && !rtdbProfile.isActive) {
                        runCatching { firebaseAuth.signOut() }
                        LocalAdminAccountRepository.getInstance().cacheAdminProfileLocally(
                            firebaseUid = uid,
                            nama = rtdbProfile.nama,
                            email = rtdbProfile.email,
                            hp = rtdbProfile.hp,
                            peran = if (rtdbProfile.role == UserRole.OWNER) "owner" else "admin",
                            aktif = false
                        )
                        callback(Result.failure(Exception(DEACTIVATED_MSG)))
                        return@addOnSuccessListener
                    }

                    resolveRoleFromBackendOrLocal(uid, email, rtdbProfile, callback)
                }
                .addOnFailureListener { err ->
                    if (resolvedOnce) return@addOnFailureListener
                    resolvedOnce = true
                    mainHandler.removeCallbacks(timeoutRunnable)
                    Log.w(TAG, "Gagal baca RTDB /users/$uid: ${err.message}")
                    resolveRoleFromBackendOrLocal(uid, email, null, callback)
                }
        }.onFailure { err ->
            if (!resolvedOnce) {
                resolvedOnce = true
                mainHandler.removeCallbacks(timeoutRunnable)
                Log.w(TAG, "RTDB tidak tersedia: ${err.message}")
                resolveRoleFromBackendOrLocal(uid, email, null, callback)
            }
        }
    }

    private fun resolveRoleFromBackendOrLocal(
        uid: String,
        email: String,
        rtdbProfile: RtdbUserProfile?,
        callback: (Result<UserAccount>) -> Unit
    ) {
        executor.execute {
            val payload = JSONObject().apply {
                put("uid_firebase", uid)
                put("email", email)
            }
            val remoteRes = DiannyApiClient.post("auth.php", payload)
            val adminRepo = LocalAdminAccountRepository.getInstance()

            val resolved: Result<UserAccount> = if (remoteRes.isSuccess) {
                val data = remoteRes.getOrThrow().getJSONObject("data")
                val roleStr = data.getString("peran")
                val role = if (roleStr.equals("owner", ignoreCase = true)) UserRole.OWNER else UserRole.ADMIN
                val remoteActive = data.optBoolean("aktif", true)
                val localActiveByUid = adminRepo.isUserActiveLocallyByUid(uid)
                val rtdbActive = rtdbProfile?.isActive ?: true

                if (!remoteActive || !rtdbActive || localActiveByUid == false) {
                    runCatching { firebaseAuth.signOut() }
                    Result.failure(Exception(DEACTIVATED_MSG))
                } else {
                    val user = UserAccount(
                        uid = uid,
                        name = data.getString("nama"),
                        email = data.getString("email"),
                        role = role,
                        idPengguna = data.getLong("id_pengguna"),
                        aktif = true
                    )
                    cacheUserLocally(user, rtdbProfile?.hp.orEmpty())
                    SessionManager.getInstance().saveUser(user)
                    ApiSyncManager.pullAllFromServer()
                    Result.success(user)
                }
            } else {
                val serverErr = remoteRes.exceptionOrNull()?.message.orEmpty()
                if (serverErr.contains("dinonaktifkan", ignoreCase = true)) {
                    runCatching { firebaseAuth.signOut() }
                    Result.failure(Exception(DEACTIVATED_MSG))
                } else {
                    val localUser = findLocalUserByUidOrEmail(uid, email)
                    when {
                        localUser != null && !localUser.aktif -> {
                            runCatching { firebaseAuth.signOut() }
                            Result.failure(Exception(DEACTIVATED_MSG))
                        }
                        rtdbProfile != null && rtdbProfile.isActive -> {
                            val localId = adminRepo.cacheAdminProfileLocally(
                                firebaseUid = uid,
                                nama = rtdbProfile.nama,
                                email = rtdbProfile.email,
                                hp = rtdbProfile.hp,
                                peran = if (rtdbProfile.role == UserRole.OWNER) "owner" else "admin",
                                aktif = true
                            )
                            val user = UserAccount(
                                uid = uid,
                                name = rtdbProfile.nama,
                                email = rtdbProfile.email,
                                role = rtdbProfile.role,
                                idPengguna = localId,
                                aktif = true
                            )
                            SessionManager.getInstance().saveUser(user)
                            ApiSyncManager.pushAdminAccountAsync(
                                action = "create",
                                uidFirebase = uid,
                                nama = rtdbProfile.nama,
                                email = rtdbProfile.email,
                                hp = rtdbProfile.hp,
                                aktif = true
                            )
                            ApiSyncManager.pullAllFromServer()
                            Result.success(user)
                        }
                        localUser != null && localUser.aktif -> {
                            val updated = localUser.copy(uid = uid)
                            cacheUserLocally(updated, "")
                            SessionManager.getInstance().saveUser(updated)
                            Result.success(updated)
                        }
                        else -> {
                            runCatching { firebaseAuth.signOut() }
                            Result.failure(
                                Exception(
                                    "Akun ini belum memiliki akses Admin atau Owner di sistem toko. Hubungi Pemilik Toko."
                                )
                            )
                        }
                    }
                }
            }

            mainHandler.post { callback(resolved) }
        }
    }

    private fun cacheUserLocally(user: UserAccount, hp: String) {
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
            "uid_firebase = ? OR LOWER(email) = LOWER(?)",
            arrayOf(user.uid, user.email)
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
        if (hp.isNotBlank()) {
            LocalAdminAccountRepository.getInstance().cacheAdminProfileLocally(
                firebaseUid = user.uid,
                nama = user.name,
                email = user.email,
                hp = hp,
                peran = roleStr,
                aktif = user.aktif
            )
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
        val session = SessionManager.getInstance().getCurrentUser() ?: return null
        val fbUser = firebaseAuth.currentUser ?: return null
        if (!LocalAdminAccountRepository.getInstance().isUserActiveLocally(session.email)) {
            logout()
            return null
        }
        val isLegacyInternalSeed = session.email.endsWith("@diannycollection.id", ignoreCase = true)
        if (!isLegacyInternalSeed && !fbUser.isEmailVerified) {
            logout()
            return null
        }
        return session
    }

    override fun logout() {
        runCatching { firebaseAuth.signOut() }
        SessionManager.getInstance().clear()
    }

    companion object {
        private const val TAG = "DiannyAuth"
        const val DEACTIVATED_MSG = "Akun Anda sedang dinonaktifkan oleh Owner."

        @Volatile
        private var instance: FirebaseAuthRepository? = null

        fun getInstance(): FirebaseAuthRepository {
            return instance ?: synchronized(this) {
                instance ?: FirebaseAuthRepository().also { instance = it }
            }
        }
    }
}
