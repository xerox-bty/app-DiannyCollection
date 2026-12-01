package com.example.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.databinding.ActivityProfileBinding

class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding
    private var isOwner = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = intent.getBooleanExtra("IS_OWNER", false)

        setupRoleUI()
        setupClickListeners()
    }

    private fun setupRoleUI() {
        if (isOwner) {
            binding.tvProfileAvatar.text = "D"
            binding.tvProfileName.text = "Bu Dianny"
            binding.tvProfileRoleBadge.text = "Pemilik Toko"
            binding.tvProfileEmail.text = "dianny@diannycollection.id"
            binding.cardContactOwner.visibility = View.GONE
            binding.cardActivity.visibility = View.GONE
        } else {
            binding.tvProfileAvatar.text = "A"
            binding.tvProfileName.text = "Anni Sukartini"
            binding.tvProfileRoleBadge.text = "Pegawai / Admin Live"
            binding.tvProfileEmail.text = "anni@diannycollection.id"
            binding.cardContactOwner.visibility = View.VISIBLE
            binding.cardActivity.visibility = View.VISIBLE
            binding.tvActivityLiveCount.text = "14 pesanan"
            binding.tvActivityConfirmedCount.text = "12 pesanan"
        }
    }

    private fun setupClickListeners() {
        binding.btnBackProfile.setOnClickListener { finish() }

        binding.cardContactOwner.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW)
            intent.data = Uri.parse("https://api.whatsapp.com/send?phone=+6281299998888&text=Halo%20Bu%20Dianny...")
            try {
                startActivity(intent)
            } catch (e: Exception) {
                // Fallback
            }
        }

        binding.btnLogout.setOnClickListener {
            showLogoutDialog()
        }
    }

    private fun showLogoutDialog() {
        AlertDialog.Builder(this)
            .setTitle("Keluar dari Akun")
            .setMessage("Apakah Anda yakin ingin keluar dari akun?")
            .setPositiveButton("Keluar") { _, _ ->
                val intent = Intent(this, LoginActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}