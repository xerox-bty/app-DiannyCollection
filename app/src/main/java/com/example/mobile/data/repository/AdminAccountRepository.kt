package com.example.mobile.data.repository

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Handler
import android.os.Looper
import android.util.Patterns
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.model.AdminAccountModel
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.data.remote.FirebaseRealtimeHelper
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException

interface AdminAccountRepository {
    fun getAllAdmins(): List<AdminAccountModel>
    fun getAllAdminUsersForFilter(): List<AdminAccountModel>
    fun createAdminWithFirebase(
        context: Context,
        nama: String,
        email: String,
        hp: String,
        password: String,
        callback: (Result<AdminAccountModel>) -> Unit
    )
    fun updateAdmin(idPengguna: Long, nama: String, email: String, hp: String): Result<AdminAccountModel>
    fun sendPasswordResetEmail(email: String, callback: (Result<String>) -> Unit)
    fun setAdminActive(idPengguna: Long, active: Boolean): Result<Unit>
    fun deleteAdmin(idPengguna: Long): Result<String>
    fun isUserActiveLocally(email: String): Boolean
    fun isUserActiveLocallyByUid(firebaseUid: String): Boolean?
    fun cacheAdminProfileLocally(
        firebaseUid: String,
        nama: String,
        email: String,
        hp: String,
        peran: String,
        aktif: Boolean
    ): Long
}

class LocalAdminAccountRepository private constructor() : AdminAccountRepository {

    private val dbHelper get() = DiannyDbHelper.getInstance()
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun ensureMetaTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS admin_account_meta (
                id_pengguna INTEGER PRIMARY KEY,
                password_hash TEXT,
                hp TEXT,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        // Migrasi aman untuk perangkat yang sudah sempat membuat tabel tanpa kolom hp
        var hasHpColumn = false
        db.rawQuery("PRAGMA table_info(admin_account_meta)", null).use { c ->
            while (c.moveToNext()) {
                if (c.getString(1).equals("hp", ignoreCase = true)) {
                    hasHpColumn = true
                    break
                }
            }
        }
        if (!hasHpColumn) {
            db.execSQL("ALTER TABLE admin_account_meta ADD COLUMN hp TEXT")
        }
    }

    private fun getSecondaryFirebaseAuth(context: Context): FirebaseAuth {
        val appContext = context.applicationContext
        val existing = FirebaseApp.getApps(appContext).firstOrNull { it.name == SECONDARY_APP_NAME }
        val secondaryApp = existing ?: run {
            val options = FirebaseOptions.fromResource(appContext)
                ?: FirebaseApp.getInstance().options
            FirebaseApp.initializeApp(appContext, options, SECONDARY_APP_NAME)
        }
        return FirebaseAuth.getInstance(secondaryApp)
    }

    override fun getAllAdmins(): List<AdminAccountModel> {
        val db = dbHelper.writableDatabase
        ensureMetaTable(db)
        val fallbackCreated = System.currentTimeMillis() - 7L * 86_400_000L
        val list = mutableListOf<AdminAccountModel>()
        db.rawQuery(
            """
            SELECT p.id_pengguna, p.uid_firebase, p.nama, p.email, p.peran, p.aktif,
                   COALESCE(m.hp, '') AS hp,
                   COALESCE(m.created_at, ?) AS created_at
            FROM pengguna p
            LEFT JOIN admin_account_meta m ON m.id_pengguna = p.id_pengguna
            WHERE LOWER(p.peran) = 'admin'
            ORDER BY p.aktif DESC, p.id_pengguna ASC
            """.trimIndent(),
            arrayOf(fallbackCreated.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    AdminAccountModel(
                        idPengguna = c.getLong(0),
                        uidFirebase = c.getString(1),
                        nama = c.getString(2),
                        email = c.getString(3),
                        peran = c.getString(4),
                        aktif = c.getInt(5) == 1,
                        hp = c.getString(6).orEmpty(),
                        createdAt = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    override fun getAllAdminUsersForFilter(): List<AdminAccountModel> {
        val db = dbHelper.writableDatabase
        ensureMetaTable(db)
        val now = System.currentTimeMillis()
        val list = mutableListOf<AdminAccountModel>()
        db.rawQuery(
            """
            SELECT DISTINCT p.id_pengguna, p.uid_firebase, p.nama, p.email, p.peran, p.aktif,
                   COALESCE(m.hp, '') AS hp,
                   COALESCE(m.created_at, ?) AS created_at
            FROM pengguna p
            LEFT JOIN admin_account_meta m ON m.id_pengguna = p.id_pengguna
            LEFT JOIN pesanan o ON o.id_pengguna = p.id_pengguna AND o.status_pesanan != 'draft'
            WHERE LOWER(p.peran) = 'admin' OR o.id_pesanan IS NOT NULL
            ORDER BY p.nama ASC
            """.trimIndent(),
            arrayOf(now.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    AdminAccountModel(
                        idPengguna = c.getLong(0),
                        uidFirebase = c.getString(1),
                        nama = c.getString(2),
                        email = c.getString(3),
                        peran = c.getString(4),
                        aktif = c.getInt(5) == 1,
                        hp = c.getString(6).orEmpty(),
                        createdAt = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    override fun createAdminWithFirebase(
        context: Context,
        nama: String,
        email: String,
        hp: String,
        password: String,
        callback: (Result<AdminAccountModel>) -> Unit
    ) {
        val cleanName = nama.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanHp = hp.trim()

        if (cleanName.isEmpty()) {
            callback(Result.failure(Exception("Nama lengkap admin wajib diisi.")))
            return
        }
        if (cleanEmail.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            callback(Result.failure(Exception("Format email tidak valid (contoh: nama@gmail.com).")))
            return
        }
        if (cleanHp.length < 9) {
            callback(Result.failure(Exception("Nomor HP admin wajib diisi (minimal 9 digit).")))
            return
        }
        if (password.length < 6) {
            callback(Result.failure(Exception("Kata sandi minimal 6 karakter.")))
            return
        }

        val secondaryAuth = try {
            getSecondaryFirebaseAuth(context)
        } catch (_: Exception) {
            callback(Result.failure(Exception("Layanan pendaftaran akun sedang tidak tersedia. Coba lagi nanti.")))
            return
        }

        secondaryAuth.createUserWithEmailAndPassword(cleanEmail, password)
            .addOnSuccessListener { authResult ->
                val createdFbUser = authResult.user
                if (createdFbUser == null) {
                    runCatching { secondaryAuth.signOut() }
                    mainHandler.post {
                        callback(Result.failure(Exception("Gagal membuat akun baru. Silakan coba lagi.")))
                    }
                    return@addOnSuccessListener
                }

                val realFirebaseUid = createdFbUser.uid

                // 1. Kirim tautan verifikasi ke email asli admin
                createdFbUser.sendEmailVerification()
                    .addOnCompleteListener {
                        // 2. Segera signOut instance sekunder agar sesi Owner pada default FirebaseAuth tetap aktif
                        runCatching { secondaryAuth.signOut() }

                        // 3. Simpan profil user ke Firebase Realtime Database (/users/<FIREBASE_UID>)
                        FirebaseRealtimeHelper.upsertUserNode(
                            firebaseUid = realFirebaseUid,
                            email = cleanEmail,
                            nama = cleanName,
                            hp = cleanHp,
                            role = "admin",
                            isActive = true
                        )

                        // 4. Simpan ke SQLite lokal memakai Firebase UID asli (tanpa local_admin_...)
                        val now = System.currentTimeMillis()
                        val localId = cacheAdminProfileLocally(
                            firebaseUid = realFirebaseUid,
                            nama = cleanName,
                            email = cleanEmail,
                            hp = cleanHp,
                            peran = "admin",
                            aktif = true
                        )

                        // 5. Sinkronisasi Firebase UID asli ke MySQL (users.php)
                        ApiSyncManager.pushAdminAccountAsync(
                            action = "create",
                            uidFirebase = realFirebaseUid,
                            nama = cleanName,
                            email = cleanEmail,
                            hp = cleanHp,
                            aktif = true
                        )

                        val createdModel = AdminAccountModel(
                            idPengguna = localId,
                            uidFirebase = realFirebaseUid,
                            nama = cleanName,
                            email = cleanEmail,
                            hp = cleanHp,
                            peran = "admin",
                            aktif = true,
                            createdAt = now
                        )
                        mainHandler.post { callback(Result.success(createdModel)) }
                    }
            }
            .addOnFailureListener { err ->
                runCatching { secondaryAuth.signOut() }
                val message = when (err) {
                    is FirebaseAuthUserCollisionException ->
                        "Email \"$cleanEmail\" sudah terdaftar. Gunakan alamat email lain."
                    is FirebaseAuthInvalidCredentialsException ->
                        "Format email tidak valid."
                    is FirebaseAuthWeakPasswordException ->
                        "Kata sandi terlalu lemah. Gunakan minimal 6 karakter."
                    is FirebaseNetworkException ->
                        "Tidak ada koneksi internet. Periksa jaringan Anda lalu coba lagi."
                    else ->
                        "Gagal membuat akun admin. Periksa koneksi internet dan data yang dimasukkan."
                }
                mainHandler.post { callback(Result.failure(Exception(message))) }
            }
    }

    override fun cacheAdminProfileLocally(
        firebaseUid: String,
        nama: String,
        email: String,
        hp: String,
        peran: String,
        aktif: Boolean
    ): Long {
        val db = dbHelper.writableDatabase
        ensureMetaTable(db)
        val now = System.currentTimeMillis()
        val cleanEmail = email.trim().lowercase()
        val cleanName = nama.trim()
        val cleanHp = hp.trim()
        val cleanRole = if (peran.equals("owner", ignoreCase = true)) "owner" else "admin"

        db.beginTransaction()
        try {
            var existingId: Long? = null
            db.rawQuery(
                "SELECT id_pengguna FROM pengguna WHERE uid_firebase = ? OR LOWER(email) = LOWER(?) LIMIT 1",
                arrayOf(firebaseUid, cleanEmail)
            ).use { c ->
                if (c.moveToFirst()) existingId = c.getLong(0)
            }

            val resolvedId = if (existingId != null) {
                db.update(
                    "pengguna",
                    ContentValues().apply {
                        put("uid_firebase", firebaseUid)
                        put("nama", cleanName)
                        put("email", cleanEmail)
                        put("peran", cleanRole)
                        put("aktif", if (aktif) 1 else 0)
                    },
                    "id_pengguna = ?",
                    arrayOf(existingId.toString())
                )
                existingId!!
            } else {
                db.insertOrThrow("pengguna", null, ContentValues().apply {
                    put("uid_firebase", firebaseUid)
                    put("nama", cleanName)
                    put("email", cleanEmail)
                    put("peran", cleanRole)
                    put("aktif", if (aktif) 1 else 0)
                })
            }

            var existingCreated = now
            var existingHp = cleanHp
            db.rawQuery(
                "SELECT created_at, COALESCE(hp, '') FROM admin_account_meta WHERE id_pengguna = ? LIMIT 1",
                arrayOf(resolvedId.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    existingCreated = c.getLong(0)
                    if (existingHp.isBlank()) existingHp = c.getString(1).orEmpty()
                }
            }

            db.insertWithOnConflict(
                "admin_account_meta",
                null,
                ContentValues().apply {
                    put("id_pengguna", resolvedId)
                    putNull("password_hash")
                    put("hp", existingHp)
                    put("created_at", existingCreated)
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
            db.setTransactionSuccessful()
            return resolvedId
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun updateAdmin(idPengguna: Long, nama: String, email: String, hp: String): Result<AdminAccountModel> {
        val cleanName = nama.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanHp = hp.trim()
        if (cleanName.isEmpty()) {
            return Result.failure(Exception("Nama lengkap admin wajib diisi."))
        }
        if (cleanEmail.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return Result.failure(Exception("Format email tidak valid."))
        }

        val db = dbHelper.writableDatabase
        ensureMetaTable(db)
        return try {
            db.beginTransaction()
            db.rawQuery(
                "SELECT 1 FROM pengguna WHERE LOWER(email) = LOWER(?) AND id_pengguna != ? LIMIT 1",
                arrayOf(cleanEmail, idPengguna.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    return Result.failure(Exception("Email \"$cleanEmail\" sudah digunakan akun lain."))
                }
            }

            var uid = ""
            var aktif = true
            db.rawQuery(
                "SELECT uid_firebase, aktif FROM pengguna WHERE id_pengguna = ? LIMIT 1",
                arrayOf(idPengguna.toString())
            ).use { c ->
                if (!c.moveToFirst()) {
                    return Result.failure(Exception("Akun admin tidak ditemukan."))
                }
                uid = c.getString(0)
                aktif = c.getInt(1) == 1
            }

            db.update(
                "pengguna",
                ContentValues().apply {
                    put("nama", cleanName)
                    put("email", cleanEmail)
                },
                "id_pengguna = ?",
                arrayOf(idPengguna.toString())
            )

            var createdAt = System.currentTimeMillis()
            db.rawQuery(
                "SELECT created_at FROM admin_account_meta WHERE id_pengguna = ? LIMIT 1",
                arrayOf(idPengguna.toString())
            ).use { c ->
                if (c.moveToFirst()) createdAt = c.getLong(0)
            }
            db.insertWithOnConflict(
                "admin_account_meta",
                null,
                ContentValues().apply {
                    put("id_pengguna", idPengguna)
                    putNull("password_hash")
                    put("hp", cleanHp)
                    put("created_at", createdAt)
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
            db.setTransactionSuccessful()

            FirebaseRealtimeHelper.updateUserProfile(uid, cleanName, cleanEmail, cleanHp)
            ApiSyncManager.pushAdminAccountAsync(
                action = "update",
                uidFirebase = uid,
                nama = cleanName,
                email = cleanEmail,
                hp = cleanHp,
                aktif = aktif
            )
            val updated = getAllAdmins().firstOrNull { it.idPengguna == idPengguna }
                ?: AdminAccountModel(idPengguna, uid, cleanName, cleanEmail, cleanHp, "admin", aktif, createdAt)
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (db.inTransaction()) db.endTransaction()
        }
    }

    override fun sendPasswordResetEmail(email: String, callback: (Result<String>) -> Unit) {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            callback(Result.failure(Exception("Alamat email tidak valid.")))
            return
        }
        FirebaseAuth.getInstance().sendPasswordResetEmail(cleanEmail)
            .addOnSuccessListener {
                mainHandler.post {
                    callback(Result.success("Tautan reset kata sandi telah dikirim ke $cleanEmail."))
                }
            }
            .addOnFailureListener { err ->
                val msg = if (err is FirebaseNetworkException) {
                    "Tidak ada koneksi internet. Periksa jaringan Anda lalu coba lagi."
                } else {
                    "Gagal mengirim tautan reset kata sandi. Pastikan alamat email aktif dan terdaftar."
                }
                mainHandler.post {
                    callback(Result.failure(Exception(msg)))
                }
            }
    }

    override fun setAdminActive(idPengguna: Long, active: Boolean): Result<Unit> {
        val db = dbHelper.writableDatabase
        ensureMetaTable(db)
        return try {
            var uid = ""
            var nama = ""
            var email = ""
            var hp = ""
            db.rawQuery(
                """
                SELECT p.uid_firebase, p.nama, p.email, COALESCE(m.hp, '')
                FROM pengguna p
                LEFT JOIN admin_account_meta m ON m.id_pengguna = p.id_pengguna
                WHERE p.id_pengguna = ? LIMIT 1
                """.trimIndent(),
                arrayOf(idPengguna.toString())
            ).use { c ->
                if (!c.moveToFirst()) return Result.failure(Exception("Akun admin tidak ditemukan."))
                uid = c.getString(0)
                nama = c.getString(1)
                email = c.getString(2)
                hp = c.getString(3).orEmpty()
            }
            db.update(
                "pengguna",
                ContentValues().apply { put("aktif", if (active) 1 else 0) },
                "id_pengguna = ?",
                arrayOf(idPengguna.toString())
            )
            // Sinkronkan status aktif/nonaktif ke RTDB dan MySQL
            FirebaseRealtimeHelper.updateUserActiveStatus(uid, active)
            ApiSyncManager.pushAdminAccountAsync(
                action = "toggle_active",
                uidFirebase = uid,
                nama = nama,
                email = email,
                hp = hp,
                aktif = active
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun deleteAdmin(idPengguna: Long): Result<String> {
        val db = dbHelper.writableDatabase
        ensureMetaTable(db)
        return try {
            var uid = ""
            var nama = ""
            var email = ""
            var hp = ""
            db.rawQuery(
                """
                SELECT p.uid_firebase, p.nama, p.email, COALESCE(m.hp, '')
                FROM pengguna p
                LEFT JOIN admin_account_meta m ON m.id_pengguna = p.id_pengguna
                WHERE p.id_pengguna = ? LIMIT 1
                """.trimIndent(),
                arrayOf(idPengguna.toString())
            ).use { c ->
                if (!c.moveToFirst()) return Result.failure(Exception("Akun admin tidak ditemukan."))
                uid = c.getString(0)
                nama = c.getString(1)
                email = c.getString(2)
                hp = c.getString(3).orEmpty()
            }

            var hasOrders = false
            db.rawQuery(
                "SELECT 1 FROM pesanan WHERE id_pengguna = ? LIMIT 1",
                arrayOf(idPengguna.toString())
            ).use { c ->
                hasOrders = c.moveToFirst()
            }

            if (hasOrders) {
                // Admin sudah memiliki riwayat pesanan -> nonaktifkan agar data laporan tidak rusak
                db.update(
                    "pengguna",
                    ContentValues().apply { put("aktif", 0) },
                    "id_pengguna = ?",
                    arrayOf(idPengguna.toString())
                )
                FirebaseRealtimeHelper.updateUserActiveStatus(uid, false)
                ApiSyncManager.pushAdminAccountAsync(
                    action = "toggle_active",
                    uidFirebase = uid,
                    nama = nama,
                    email = email,
                    hp = hp,
                    aktif = false
                )
                Result.success("Akun $nama memiliki riwayat pesanan sehingga dinonaktifkan (tidak dapat dihapus permanen).")
            } else {
                db.delete("admin_account_meta", "id_pengguna = ?", arrayOf(idPengguna.toString()))
                db.delete("pengguna", "id_pengguna = ?", arrayOf(idPengguna.toString()))
                FirebaseRealtimeHelper.removeUserNode(uid)
                ApiSyncManager.pushAdminAccountAsync(
                    action = "delete",
                    uidFirebase = uid,
                    nama = nama,
                    email = email,
                    hp = hp,
                    aktif = false
                )
                Result.success("Akun $nama berhasil dihapus.")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun isUserActiveLocally(email: String): Boolean {
        val db = dbHelper.readableDatabase
        db.rawQuery(
            "SELECT aktif FROM pengguna WHERE LOWER(email) = LOWER(?) LIMIT 1",
            arrayOf(email.trim())
        ).use { c ->
            if (!c.moveToFirst()) return true
            return c.getInt(0) == 1
        }
    }

    override fun isUserActiveLocallyByUid(firebaseUid: String): Boolean? {
        val db = dbHelper.readableDatabase
        db.rawQuery(
            "SELECT aktif FROM pengguna WHERE uid_firebase = ? LIMIT 1",
            arrayOf(firebaseUid)
        ).use { c ->
            if (!c.moveToFirst()) return null
            return c.getInt(0) == 1
        }
    }

    companion object {
        private const val SECONDARY_APP_NAME = "SecondaryAdminAuth"

        @Volatile
        private var instance: LocalAdminAccountRepository? = null

        fun getInstance(): LocalAdminAccountRepository {
            return instance ?: synchronized(this) {
                instance ?: LocalAdminAccountRepository().also { instance = it }
            }
        }
    }
}
