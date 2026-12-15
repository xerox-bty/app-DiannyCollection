package com.example.mobile.ui.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.mobile.ProfileActivity
import com.example.mobile.R
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.PesananWithItems
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.ActivityDashboardAdminBinding
import com.example.mobile.databinding.DialogAllDraftsBinding
import com.example.mobile.util.BlurBitmapHelper
import com.example.mobile.util.DataChangeTracker
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.RefreshableTab
import com.example.mobile.util.TabHostNavigator
import com.example.mobile.util.TransitionHelper
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AdminHomeFragment : Fragment(), RefreshableTab {

    private var _binding: ActivityDashboardAdminBinding? = null
    private val binding get() = _binding!!
    private val stockRepo: StockRepository = LocalStockRepository.getInstance()
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private lateinit var todayDraftsAdapter: DashboardDraftAdapter
    private var lastLoadedVersion: Long = -1L

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = ActivityDashboardAdminBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.bottomNavAdmin)?.visibility = View.GONE
        view.findViewById<View>(R.id.bottomNavOwner)?.visibility = View.GONE

        BlurBitmapHelper.applyBlurredBackground(
            imageView = binding.ivAdminBannerBg,
            drawableRes = R.drawable.bg_boutique_hero,
            blurRadiusPx = 6f,
            softwareScaleFactor = 0.35f,
            softwareBlurRadius = 3
        )

        setupTodayDraftsRecycler()
        setupClickListeners()
        refreshData(force = true)
    }

    override fun onResume() {
        super.onResume()
        if (!isHidden) {
            refreshData(force = false)
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) {
            refreshData(force = false)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    override fun refreshData(force: Boolean) {
        if (_binding == null || !isAdded) return
        val currentVersion = DataChangeTracker.currentVersion()
        if (!force && lastLoadedVersion == currentVersion) return
        lastLoadedVersion = currentVersion

        val currentUser = SessionManager.getInstance().getCurrentUser()
        val firstName = currentUser?.name?.split(" ")?.firstOrNull() ?: "Admin"
        binding.tvDateAdmin.text = FormatUtils.todayHeaderDate()
        binding.tvGreetingAdmin.text = "Halo, $firstName"
        binding.tvAvatarAdmin.text = firstName.firstOrNull()?.uppercase() ?: "A"

        val orders = orderRepo.getAllOrdersDetailed(includeDrafts = false)
        binding.tvAdminReadyCount.text = orders.count { it.status == OrderStatus.SIAP_DICEK }.toString()
        binding.tvAdminWaitingCount.text = orders.count { it.status == OrderStatus.MENUNGGU_BALASAN }.toString()
        binding.tvAdminConfirmedCount.text = orders.count { it.status == OrderStatus.TERKONFIRMASI }.toString()

        binding.tvAdminLowStockCount.text = stockRepo.getLowStockCount().toString()
        binding.tvAdminOutStockCount.text = "${stockRepo.getOutStockCount()} habis"

        val allDrafts = orderRepo.getDraftOrders()
        val startOfToday = FormatUtils.localStartOfDay(0)
        val todayDrafts = allDrafts.filter {
            it.waktuDiperbarui >= startOfToday || it.waktuDibuat >= startOfToday
        }

        binding.tvDraftTitle.text = if (todayDrafts.isNotEmpty()) {
            "Draft otomatis hari ini (${todayDrafts.size})"
        } else {
            "Draft otomatis hari ini"
        }

        todayDraftsAdapter.submitList(todayDrafts)
        if (todayDrafts.isEmpty()) {
            binding.rvTodayDrafts.visibility = View.GONE
            binding.tvDraftEmpty.visibility = View.VISIBLE
        } else {
            binding.rvTodayDrafts.visibility = View.VISIBLE
            binding.tvDraftEmpty.visibility = View.GONE
        }

        binding.btnViewAllDrafts.text = if (allDrafts.isEmpty()) {
            "Belum ada draft"
        } else {
            "Semua (${allDrafts.size})"
        }
    }

    private fun setupTodayDraftsRecycler() {
        todayDraftsAdapter = DashboardDraftAdapter(
            onDraftClick = { draft -> openDraft(draft) },
            onDeleteClick = { draft -> confirmDeleteDraft(draft) }
        )
        binding.rvTodayDrafts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTodayDrafts.adapter = todayDraftsAdapter
    }

    private fun openDraft(draft: PesananWithItems) {
        (activity as? TabHostNavigator)?.switchToTab(
            tabId = R.id.navRecord,
            draftOrderId = draft.idPesanan
        )
    }

    private fun confirmDeleteDraft(draft: PesananWithItems, onDeleted: (() -> Unit)? = null) {
        val ctx = context ?: return
        val name = draft.namaPelanggan.ifBlank { "Draft Pembeli" }
        MaterialAlertDialogBuilder(ctx)
            .setTitle("Hapus Draft Pesanan?")
            .setMessage("Draft milik \"$name\" akan dihapus permanen dari daftar draft.")
            .setPositiveButton("Hapus") { _, _ ->
                orderRepo.deleteDraft(draft.idPesanan)
                refreshData(force = true)
                onDeleted?.invoke()
                Toast.makeText(ctx, "Draft \"$name\" dihapus.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun setupClickListeners() {
        binding.tvAvatarAdmin.setOnClickListener {
            TransitionHelper.startDetailActivity(
                requireActivity(),
                Intent(requireContext(), ProfileActivity::class.java).putExtra("IS_OWNER", false)
            )
        }

        binding.btnStartRecord.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navRecord)
        }

        binding.btnModeLive.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navRecord)
        }

        binding.btnViewAllDrafts.setOnClickListener {
            showAllDraftsDialog()
        }

        binding.cardReadyToCheck.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navOrders, filterStatus = "READY")
        }

        binding.cardWaiting.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navOrders, filterStatus = "WAITING")
        }

        binding.cardConfirmed.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navOrders, filterStatus = "CONFIRMED")
        }

        binding.cardLowStock.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navStock)
        }
    }

    private fun showAllDraftsDialog() {
        val ctx = context ?: return
        val initialDrafts = orderRepo.getDraftOrders()
        if (initialDrafts.isEmpty()) {
            Toast.makeText(ctx, "Belum ada draft pesanan tersimpan.", Toast.LENGTH_SHORT).show()
            return
        }

        val dialog = BottomSheetDialog(ctx)
        val sheetBinding = DialogAllDraftsBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.setBackgroundResource(android.R.color.transparent)
        }

        lateinit var sheetAdapter: DashboardDraftAdapter
        fun reloadSheet() {
            val latest = orderRepo.getDraftOrders()
            sheetBinding.tvAllDraftsTitle.text = "Semua Draft Pesanan (${latest.size})"
            sheetBinding.btnDeleteAllDrafts.visibility = if (latest.isNotEmpty()) View.VISIBLE else View.GONE
            sheetAdapter.submitList(latest)
            if (latest.isEmpty()) {
                sheetBinding.rvAllDrafts.visibility = View.GONE
                sheetBinding.tvEmptyAllDrafts.visibility = View.VISIBLE
                dialog.dismiss()
            } else {
                sheetBinding.rvAllDrafts.visibility = View.VISIBLE
                sheetBinding.tvEmptyAllDrafts.visibility = View.GONE
            }
        }

        sheetAdapter = DashboardDraftAdapter(
            onDraftClick = { draft ->
                dialog.dismiss()
                openDraft(draft)
            },
            onDeleteClick = { draft ->
                confirmDeleteDraft(draft) { reloadSheet() }
            }
        )

        sheetBinding.rvAllDrafts.layoutManager = LinearLayoutManager(ctx)
        sheetBinding.rvAllDrafts.adapter = sheetAdapter
        sheetBinding.btnCloseAllDrafts.setOnClickListener { dialog.dismiss() }

        sheetBinding.btnDeleteAllDrafts.setOnClickListener {
            val count = orderRepo.getDraftOrders().size
            if (count == 0) {
                dialog.dismiss()
                return@setOnClickListener
            }
            MaterialAlertDialogBuilder(ctx)
                .setTitle("Hapus Semua Draft?")
                .setMessage("Seluruh $count draft pesanan tersimpan akan dihapus permanen.")
                .setPositiveButton("Hapus Semua") { _, _ ->
                    orderRepo.deleteAllDrafts()
                    refreshData(force = true)
                    dialog.dismiss()
                    Toast.makeText(ctx, "Semua draft pesanan telah dihapus.", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        reloadSheet()
        dialog.show()
    }

    private class DashboardDraftAdapter(
        private val onDraftClick: (PesananWithItems) -> Unit,
        private val onDeleteClick: (PesananWithItems) -> Unit
    ) : RecyclerView.Adapter<DashboardDraftAdapter.ViewHolder>() {

        private val items = mutableListOf<PesananWithItems>()

        fun submitList(newItems: List<PesananWithItems>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_dashboard_draft, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val draft = items[position]
            val name = draft.namaPelanggan.ifBlank { "Draft Pembeli" }
            holder.tvAvatar.text = name.firstOrNull()?.uppercase() ?: "D"
            holder.tvName.text = name
            val summary = if (draft.items.isEmpty()) "belum ada produk" else draft.itemsSummary
            holder.tvStatus.text = "$summary · ${FormatUtils.formatTimeShort(draft.waktuDiperbarui)}"
            holder.itemView.setOnClickListener { onDraftClick(draft) }
            holder.btnDelete.setOnClickListener { onDeleteClick(draft) }
        }

        override fun getItemCount(): Int = items.size

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val tvAvatar: TextView = itemView.findViewById(R.id.tvDraftAvatarInitial)
            val tvName: TextView = itemView.findViewById(R.id.tvDraftRowCustomerName)
            val tvStatus: TextView = itemView.findViewById(R.id.tvDraftRowStatus)
            val btnDelete: ImageButton = itemView.findViewById(R.id.btnDeleteDraft)
        }
    }
}
