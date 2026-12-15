package com.example.mobile.data.auth

class EmailNotVerifiedException(
    val email: String,
    message: String
) : Exception(message)

interface AuthRepository {
    fun login(email: String, password: String, callback: (Result<UserAccount>) -> Unit)
    fun resendVerificationEmail(email: String, password: String, callback: (Result<String>) -> Unit) {
        callback(Result.failure(Exception("Fitur kirim ulang verifikasi tidak tersedia.")))
    }
    fun getCurrentUser(): UserAccount?
    fun logout()
}
