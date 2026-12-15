package com.example.mobile.data.remote

import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase

object FirebaseRealtimeHelper {

    private const val TAG = "DiannyRTDB"
    private const val FALLBACK_RTDB_URL = "https://dianny-collection-default-rtdb.firebaseio.com"

    fun getDatabase(): FirebaseDatabase {
        val configuredUrl = runCatching {
            FirebaseApp.getInstance().options.databaseUrl
        }.getOrNull()

        return if (!configuredUrl.isNullOrBlank()) {
            FirebaseDatabase.getInstance(configuredUrl)
        } else {
            FirebaseDatabase.getInstance(FALLBACK_RTDB_URL)
        }
    }

    fun usersRef(): DatabaseReference = getDatabase().reference.child("users")

    fun userRef(firebaseUid: String): DatabaseReference = usersRef().child(firebaseUid)

    fun upsertUserNode(
        firebaseUid: String,
        email: String,
        nama: String,
        hp: String,
        role: String = "admin",
        isActive: Boolean = true,
        onComplete: ((Boolean, String?) -> Unit)? = null
    ) {
        if (firebaseUid.isBlank()) {
            onComplete?.invoke(false, "Firebase UID kosong.")
            return
        }
        val data = mapOf(
            "email" to email.trim().lowercase(),
            "nama" to nama.trim(),
            "hp" to hp.trim(),
            "role" to role.lowercase(),
            "is_active" to if (isActive) 1 else 0
        )
        userRef(firebaseUid).setValue(data)
            .addOnSuccessListener {
                onComplete?.invoke(true, null)
            }
            .addOnFailureListener { err ->
                Log.w(TAG, "Gagal menulis node RTDB /users/$firebaseUid: ${err.message}")
                onComplete?.invoke(false, err.localizedMessage)
            }
    }

    fun updateUserActiveStatus(
        firebaseUid: String,
        isActive: Boolean,
        onComplete: ((Boolean, String?) -> Unit)? = null
    ) {
        if (firebaseUid.isBlank()) {
            onComplete?.invoke(false, "Firebase UID kosong.")
            return
        }
        userRef(firebaseUid).child("is_active").setValue(if (isActive) 1 else 0)
            .addOnSuccessListener { onComplete?.invoke(true, null) }
            .addOnFailureListener { err ->
                Log.w(TAG, "Gagal update is_active RTDB /users/$firebaseUid: ${err.message}")
                onComplete?.invoke(false, err.localizedMessage)
            }
    }

    fun updateUserProfile(
        firebaseUid: String,
        nama: String,
        email: String,
        hp: String
    ) {
        if (firebaseUid.isBlank()) return
        val updates = mapOf<String, Any>(
            "nama" to nama.trim(),
            "email" to email.trim().lowercase(),
            "hp" to hp.trim()
        )
        userRef(firebaseUid).updateChildren(updates)
            .addOnFailureListener { err ->
                Log.w(TAG, "Gagal update profil RTDB /users/$firebaseUid: ${err.message}")
            }
    }

    fun removeUserNode(firebaseUid: String) {
        if (firebaseUid.isBlank()) return
        userRef(firebaseUid).removeValue()
            .addOnFailureListener { err ->
                Log.w(TAG, "Gagal hapus node RTDB /users/$firebaseUid: ${err.message}")
            }
    }
}
