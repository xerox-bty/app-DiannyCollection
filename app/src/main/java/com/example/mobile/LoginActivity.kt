package com.example.mobile

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.auth.AuthRepository
import com.example.mobile.data.auth.FirebaseAuthRepository
import com.example.mobile.data.auth.UserRole
import com.example.mobile.databinding.ActivityLoginBinding
import com.example.mobile.util.ServerSettingsDialog

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val authRepository: AuthRepository = FirebaseAuthRepository.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val existingUser = authRepository.getCurrentUser()
        if (existingUser != null) {
            navigateToRoleDashboard(existingUser.role)
            return
        }

        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnLogin.setOnClickListener {
            performLogin()
        }

        binding.tvForgotPassword.setOnClickListener {
            showAccountHelpDialog()
        }

        binding.tvFooterNote.setOnClickListener {
            ServerSettingsDialog.show(this)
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
                navigateToRoleDashboard(user.role)
            }.onFailure { exception ->
                binding.tvLoginError.text = exception.message ?: "Terjadi kesalahan saat masuk."
                binding.tvLoginError.visibility = View.VISIBLE
            }
        }
    }

    private fun navigateToRoleDashboard(role: UserRole) {
        val target = when (role) {
            UserRole.ADMIN -> DashboardAdminActivity::class.java
            UserRole.OWNER -> DashboardOwnerActivity::class.java
        }
        startActivity(Intent(this, target))
        finish()
    }

    private fun showAccountHelpDialog() {
        AlertDialog.Builder(this)
            .setTitle("Bantuan Akun Internal")
            .setMessage(
                "Gunakan akun terdaftar Dianny Collection:\n\n" +
                    "• Admin / Pegawai:\n  anni@diannycollection.id\n\n" +
                    "• Pemilik Toko:\n  dianny@diannycollection.id\n\n" +
                    "Kata sandi minimal 6 karakter (contoh: 123456). Hubungi Pemilik jika lupa kata sandi."
            )
            .setPositiveButton("Isi Admin") { _, _ ->
                binding.etEmail.setText("anni@diannycollection.id")
                binding.etPassword.setText("123456")
            }
            .setNeutralButton("Isi Pemilik") { _, _ ->
                binding.etEmail.setText("dianny@diannycollection.id")
                binding.etPassword.setText("123456")
            }
            .setNegativeButton("Tutup", null)
            .show()
    }
}
