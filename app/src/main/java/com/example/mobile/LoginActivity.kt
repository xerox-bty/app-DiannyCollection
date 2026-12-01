package com.example.mobile

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.auth.AuthRepository
import com.example.mobile.data.auth.FakeAuthRepository
import com.example.mobile.data.auth.UserRole
import com.example.mobile.databinding.ActivityLoginBinding

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val authRepository: AuthRepository = FakeAuthRepository.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnLogin.setOnClickListener {
            performLogin()
        }
    }

    private fun performLogin() {
        val email = binding.etEmail.text?.toString()?.trim() ?: ""
        val password = binding.etPassword.text?.toString()?.trim() ?: ""

        binding.tvLoginError.visibility = View.GONE

        if (email.isEmpty() || password.isEmpty()) {
            binding.tvLoginError.text = "Email dan kata sandi wajib diisi."
            binding.tvLoginError.visibility = View.VISIBLE
            return
        }

        binding.progressLogin.visibility = View.VISIBLE
        binding.btnLogin.isEnabled = false

        authRepository.login(email, password) { result ->
            binding.progressLogin.visibility = View.GONE
            binding.btnLogin.isEnabled = true

            result.onSuccess { user ->
                when (user.role) {
                    UserRole.ADMIN -> {
                        startActivity(Intent(this, DashboardAdminActivity::class.java))
                        finish()
                    }
                    UserRole.OWNER -> {
                        startActivity(Intent(this, DashboardOwnerActivity::class.java))
                        finish()
                    }
                }
            }.onFailure { exception ->
                binding.tvLoginError.text = exception.message ?: "Terjadi kesalahan saat masuk."
                binding.tvLoginError.visibility = View.VISIBLE
            }
        }
    }
}