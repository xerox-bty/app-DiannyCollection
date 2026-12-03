package com.example.mobile

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.data.auth.AuthRepository
import com.example.mobile.data.auth.FirebaseAuthRepository
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.databinding.ActivityProfileBinding
import com.example.mobile.util.PhoneWhatsAppUtils
import com.example.mobile.util.ServerSettingsDialog

class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding
    private val authRepo: AuthRepository = FirebaseAuthRepository.getInstance()
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private var isOwner = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        isOwner = BottomNavHelper.resolveIsOwner(this)

        setupRoleUI()
        setupClickListeners()
    }

    override fun onResume() {
        super.onResume()
        setupRoleUI()
    }

    private fun setupRoleUI() {
        val currentUser = SessionManager.getInstance().getCurrentUser()
        val displayName = currentUser?.name ?: if (isOwner) "Bu Dianny" else "Anni Sukartini"
        val displayEmail = currentUser?.email
            ?: if (isOwner) "dianny@diannycollection.id" else "anni@diannycollection.id"

        binding.tvProfileAvatar.text = displayName.firstOrNull()?.uppercase() ?: "U"
        binding.tvProfileName.text = displayName
        binding.tvProfileEmail.text = displayEmail
        binding.tvProfileStatus.text = "●  Akun Aktif"

        if (isOwner) {
            binding.tvProfileRoleBadge.text = "Pemilik Toko"
            binding.cardContactOwner.visibility = View.GONE
            binding.cardActivity.visibility = View.GONE
        } else {
            binding.tvProfileRoleBadge.text = "Pegawai / Admin Live"
            binding.cardContactOwner.visibility = View.VISIBLE
            binding.cardActivity.visibility = View.VISIBLE
            val (recordedCount, confirmedCount) =
                orderRepo.getOrdersRecordedByUserCount(SessionManager.getInstance().currentUserId())
            binding.tvActivityLiveCount.text = "$recordedCount pesanan"
            binding.tvActivityConfirmedCount.text = "$confirmedCount pesanan"
        }
    }

    private fun setupClickListeners() {
        binding.btnBackProfile.setOnClickListener { finish() }

        binding.tvProfileStatus.setOnClickListener {
            ServerSettingsDialog.show(this) {
                if (!isFinishing) setupRoleUI()
            }
        }

        binding.cardContactOwner.setOnClickListener {
            PhoneWhatsAppUtils.openWhatsApp(
                this,
                "081299998888",
                "Halo Bu Dianny, ini update operasional Dianny Collection."
            )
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
                authRepo.logout()
                val intent = Intent(this, LoginActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}
