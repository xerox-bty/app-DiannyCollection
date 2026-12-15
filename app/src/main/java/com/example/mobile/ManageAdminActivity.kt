package com.example.mobile

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.mobile.data.model.AdminAccountModel
import com.example.mobile.data.repository.AdminAccountRepository
import com.example.mobile.data.repository.LocalAdminAccountRepository
import com.example.mobile.databinding.ActivityManageAdminBinding
import com.example.mobile.databinding.DialogAdminFormBinding
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.TransitionHelper
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial

class ManageAdminActivity : BaseActivity() {

    private lateinit var binding: ActivityManageAdminBinding
    private val adminRepo: AdminAccountRepository = LocalAdminAccountRepository.getInstance()
    private lateinit var adapter: AdminAccountAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityManageAdminBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (!BottomNavHelper.resolveIsOwner(this)) {
            Toast.makeText(this, "Halaman ini khusus untuk Owner.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setupRecycler()
        setupClickListeners()
        refreshAdminList()
    }

    override fun onResume() {
        super.onResume()
        refreshAdminList()
    }

    private fun setupRecycler() {
        adapter = AdminAccountAdapter(
            onToggleActive = { admin, newActive ->
                adminRepo.setAdminActive(admin.idPengguna, newActive)
                    .onSuccess {
                        val statusLabel = if (newActive) "diaktifkan" else "dinonaktifkan"
                        Toast.makeText(
                            this,
                            "Akun ${admin.nama} berhasil $statusLabel.",
                            Toast.LENGTH_SHORT
                        ).show()
                        refreshAdminList()
                    }
                    .onFailure { err ->
                        Toast.makeText(this, err.message ?: "Gagal mengubah status akun.", Toast.LENGTH_SHORT).show()
                        refreshAdminList()
                    }
            },
            onEditClick = { admin -> showAdminFormBottomSheet(admin) },
            onResetPasswordClick = { admin -> showResetPasswordDialog(admin) },
            onDeleteClick = { admin -> confirmDeleteAdmin(admin) }
        )
        binding.rvAdminAccounts.layoutManager = LinearLayoutManager(this)
        binding.rvAdminAccounts.adapter = adapter
    }

    private fun setupClickListeners() {
        binding.btnBackManageAdmin.setOnClickListener {
            TransitionHelper.finishDetailActivity(this)
        }
        binding.btnAddAdminAccount.setOnClickListener { showAdminFormBottomSheet(null) }
    }

    private fun refreshAdminList() {
        val admins = adminRepo.getAllAdmins()
        val activeCount = admins.count { it.aktif }
        binding.tvManageAdminSubtitle.text = "${admins.size} Admin terdaftar · $activeCount Aktif"
        adapter.submitList(admins)
        binding.tvManageAdminEmpty.visibility = if (admins.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showAdminFormBottomSheet(editing: AdminAccountModel?) {
        val dialog = BottomSheetDialog(this)
        val sheetBinding = DialogAdminFormBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)
        BaseActivity.enableTapOutsideDismissKeyboard(dialog, sheetBinding.root)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundResource(android.R.color.transparent)
        }

        if (editing != null) {
            sheetBinding.tvAdminFormTitle.text = "Edit Profil Admin"
            sheetBinding.etAdminFullName.setText(editing.nama)
            sheetBinding.etAdminEmail.setText(editing.email)
            sheetBinding.etAdminPhone.setText(editing.hp)
            sheetBinding.sectionAdminPassword.visibility = View.GONE
            sheetBinding.tvAdminFormFirebaseNote.text =
                "Perubahan nama, email, dan nomor HP akan langsung diperbarui pada akun admin."
            sheetBinding.btnSaveAdminForm.text = "Simpan Perubahan"
        } else {
            sheetBinding.tvAdminFormTitle.text = "Tambah Akun Admin Baru"
            sheetBinding.sectionAdminPassword.visibility = View.VISIBLE
            sheetBinding.tvAdminFormFirebaseNote.text =
                "Tautan aktivasi akan dikirim otomatis ke email admin tersebut. Admin wajib mengklik tautan di email sebelum dapat masuk ke aplikasi."
            sheetBinding.btnSaveAdminForm.text = "Simpan & Buat Akun"
        }

        sheetBinding.btnCloseAdminForm.setOnClickListener { dialog.dismiss() }

        sheetBinding.btnSaveAdminForm.setOnClickListener {
            val fullName = sheetBinding.etAdminFullName.text?.toString().orEmpty()
            val email = sheetBinding.etAdminEmail.text?.toString().orEmpty()
            val phone = sheetBinding.etAdminPhone.text?.toString().orEmpty()

            if (editing != null) {
                adminRepo.updateAdmin(editing.idPengguna, fullName, email, phone)
                    .onSuccess {
                        Toast.makeText(this, "Profil admin berhasil diperbarui.", Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                        refreshAdminList()
                    }
                    .onFailure { err ->
                        Toast.makeText(this, err.message ?: "Gagal memperbarui profil.", Toast.LENGTH_LONG).show()
                    }
            } else {
                val password = sheetBinding.etAdminPassword.text?.toString().orEmpty()
                sheetBinding.btnSaveAdminForm.isEnabled = false
                sheetBinding.btnSaveAdminForm.text = "Menyimpan akun..."

                adminRepo.createAdminWithFirebase(
                    context = this,
                    nama = fullName,
                    email = email,
                    hp = phone,
                    password = password
                ) { result ->
                    sheetBinding.btnSaveAdminForm.isEnabled = true
                    sheetBinding.btnSaveAdminForm.text = "Simpan & Buat Akun"

                    result.onSuccess { created ->
                        dialog.dismiss()
                        refreshAdminList()
                        MaterialAlertDialogBuilder(this)
                            .setTitle("Akun Admin Berhasil Dibuat")
                            .setMessage(
                                "Nama Admin: ${created.nama}\n" +
                                    "Email: ${created.email}\n" +
                                    "No. HP: ${created.hp}\n\n" +
                                    "Tautan aktivasi telah dikirim ke ${created.email}. Minta admin memeriksa kotak masuk (atau folder spam) emailnya untuk mengaktifkan akun sebelum login."
                            )
                            .setPositiveButton("Mengerti", null)
                            .show()
                    }.onFailure { err ->
                        Toast.makeText(this, err.message ?: "Gagal membuat akun admin.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        dialog.show()
    }

    private fun showResetPasswordDialog(admin: AdminAccountModel) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Kirim Reset Kata Sandi?")
            .setMessage("Tautan untuk mengatur ulang kata sandi akan dikirim ke email ${admin.email}.")
            .setPositiveButton("Kirim Tautan") { _, _ ->
                adminRepo.sendPasswordResetEmail(admin.email) { res ->
                    res.onSuccess { msg ->
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        Toast.makeText(this, err.message ?: "Gagal mengirim tautan reset kata sandi.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun confirmDeleteAdmin(admin: AdminAccountModel) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Hapus Akun Admin?")
            .setMessage("Akun ${admin.nama} (${admin.email}) akan dihapus dari daftar admin. Jika akun ini sudah pernah mencatat pesanan, statusnya akan dinonaktifkan agar riwayat penjualan tetap tersimpan.")
            .setPositiveButton("Hapus") { _, _ ->
                adminRepo.deleteAdmin(admin.idPengguna)
                    .onSuccess { msg ->
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        refreshAdminList()
                    }
                    .onFailure { err ->
                        Toast.makeText(this, err.message ?: "Gagal menghapus akun admin.", Toast.LENGTH_LONG).show()
                    }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private class AdminAccountAdapter(
        private val onToggleActive: (AdminAccountModel, Boolean) -> Unit,
        private val onEditClick: (AdminAccountModel) -> Unit,
        private val onResetPasswordClick: (AdminAccountModel) -> Unit,
        private val onDeleteClick: (AdminAccountModel) -> Unit
    ) : RecyclerView.Adapter<AdminAccountAdapter.ViewHolder>() {

        private val items = mutableListOf<AdminAccountModel>()

        fun submitList(newItems: List<AdminAccountModel>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_admin_account, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val admin = items[position]
            val ctx = holder.itemView.context

            holder.tvAvatar.text = admin.nama.firstOrNull()?.uppercase() ?: "A"
            holder.tvName.text = admin.nama
            holder.tvEmail.text = admin.email
            val joinedDate = FormatUtils.formatShortDate(admin.createdAt)
            holder.tvCreated.text = if (admin.hp.isNotBlank()) {
                "${admin.hp} · Bergabung $joinedDate"
            } else {
                "Bergabung $joinedDate"
            }

            if (admin.aktif) {
                holder.tvStatus.text = "● Aktif"
                holder.tvStatus.setTextColor(ContextCompat.getColor(ctx, R.color.status_green))
                holder.tvStatus.backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(ctx, R.color.status_green_bg)
                )
            } else {
                holder.tvStatus.text = "● Nonaktif"
                holder.tvStatus.setTextColor(ContextCompat.getColor(ctx, R.color.status_red))
                holder.tvStatus.backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(ctx, R.color.status_red_bg)
                )
            }

            holder.switchActive.setOnCheckedChangeListener(null)
            holder.switchActive.isChecked = admin.aktif
            holder.switchActive.setOnCheckedChangeListener { _, isChecked ->
                onToggleActive(admin, isChecked)
            }

            holder.btnEdit.setOnClickListener { onEditClick(admin) }
            holder.btnResetPassword.setOnClickListener { onResetPasswordClick(admin) }
            holder.btnDelete.setOnClickListener { onDeleteClick(admin) }
        }

        override fun getItemCount(): Int = items.size

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val tvAvatar: TextView = itemView.findViewById(R.id.tvAdminItemAvatar)
            val tvName: TextView = itemView.findViewById(R.id.tvAdminItemName)
            val tvStatus: TextView = itemView.findViewById(R.id.tvAdminItemStatus)
            val tvEmail: TextView = itemView.findViewById(R.id.tvAdminItemEmail)
            val tvCreated: TextView = itemView.findViewById(R.id.tvAdminItemCreated)
            val switchActive: SwitchMaterial = itemView.findViewById(R.id.switchAdminActive)
            val btnEdit: TextView = itemView.findViewById(R.id.btnEditAdminItem)
            val btnResetPassword: TextView = itemView.findViewById(R.id.btnResetPasswordAdmin)
            val btnDelete: TextView = itemView.findViewById(R.id.btnDeleteAdminItem)
        }
    }
}
