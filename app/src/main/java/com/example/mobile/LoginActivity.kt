package com.example.mobile

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.auth.AuthRepository
import com.example.mobile.data.auth.EmailNotVerifiedException
import com.example.mobile.data.auth.FirebaseAuthRepository
import com.example.mobile.data.auth.UserRole
import com.example.mobile.databinding.ActivityLoginBinding
import com.example.mobile.util.ServerSettingsDialog

class LoginActivity : BaseActivity() {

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

        binding.btnResendVerification.setOnClickListener {
            performResendVerification()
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
        binding.btnResendVerification.visibility = View.GONE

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
                if (exception is EmailNotVerifiedException) {
                    binding.btnResendVerification.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun performResendVerification() {
        val email = binding.etEmail.text?.toString()?.trim() ?: ""
        val password = binding.etPassword.text?.toString()?.trim() ?: ""
        binding.btnResendVerification.isEnabled = false
        binding.btnResendVerification.text = "Mengirim verifikasi..."

        authRepository.resendVerificationEmail(email, password) { result ->
            binding.btnResendVerification.isEnabled = true
            binding.btnResendVerification.text = "Kirim Ulang Verifikasi Email"
            result.onSuccess { msg ->
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                Toast.makeText(this, err.message ?: "Gagal mengirim ulang email verifikasi.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun navigateToRoleDashboard(role: UserRole) {
        val target = when (role) {
            UserRole.ADMIN -> MainActivity::class.java
            UserRole.OWNER -> OwnerMainActivity::class.java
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
