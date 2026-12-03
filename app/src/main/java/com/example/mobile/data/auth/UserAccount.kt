package com.example.mobile.data.auth

data class UserAccount(
    val uid: String,
    val name: String,
    val email: String,
    val role: UserRole,
    val idPengguna: Long = 1L,
    val aktif: Boolean = true
)
