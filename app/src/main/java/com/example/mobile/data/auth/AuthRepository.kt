package com.example.mobile.data.auth

interface AuthRepository {
    fun login(email: String, password: String, callback: (Result<UserAccount>) -> Unit)
    fun getCurrentUser(): UserAccount?
    fun logout()
}