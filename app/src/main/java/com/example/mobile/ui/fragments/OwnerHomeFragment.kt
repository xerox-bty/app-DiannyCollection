package com.example.mobile.ui.fragments

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.example.mobile.CustomerListActivity
import com.example.mobile.ManageAdminActivity
import com.example.mobile.OrderDetailActivity
import com.example.mobile.ProfileActivity
import com.example.mobile.R
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.PesananWithItems
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.ActivityDashboardOwnerBinding
import com.example.mobile.util.BlurBitmapHelper
import com.example.mobile.util.DataChangeTracker
import com.example.mobile.util.FormatUtils
import com.example.mobile.util.RefreshableTab
import com.example.mobile.util.TabHostNavigator
import com.example.mobile.util.TransitionHelper
import java.util.Calendar

class OwnerHomeFragment : Fragment(), RefreshableTab {

    private var _binding: ActivityDashboardOwnerBinding? = null
    private val binding get() = _binding!!
    private val stockRepo: StockRepository = LocalStockRepository.getInstance()
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private val productRepo: ProductRepository = LocalProductRepository.getInstance()
    private var lastLoadedVersion: Long = -1L

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = ActivityDashboardOwnerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.bottomNavOwner)?.visibility = View.GONE
        view.findViewById<View>(R.id.bottomNavAdmin)?.visibility = View.GONE

        BlurBitmapHelper.applyBlurredBackground(
            imageView = binding.ivOwnerBannerBg,
            drawableRes = R.drawable.bg_boutique_hero,
            blurRadiusPx = 6f,
            softwareScaleFactor = 0.35f,
            softwareBlurRadius = 3
        )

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
        val displayName = currentUser?.name ?: "Bu Dianny"
        binding.tvDate.text = FormatUtils.todayHeaderDate()
        binding.tvGreeting.text = "Selamat datang,\n$displayName"
        binding.tvAvatar.text = displayName.firstOrNull()?.uppercase() ?: "D"

        val orders = orderRepo.getAllOrdersDetailed(includeDrafts = false)
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val startOfYesterday = startOfToday - 86_400_000L

        val todayCount = orders.count { it.waktuDibuat >= startOfToday }
        val yesterdayCount = orders.count { it.waktuDibuat in startOfYesterday until startOfToday }
        val diff = todayCount - yesterdayCount
        val trendText = when {
            diff > 0 -> "▲ $diff dari kemarin"
            diff < 0 -> "▼ ${-diff} dari kemarin"
            else -> "● Sama dengan kemarin"
        }

        binding.tvTotalOrdersToday.text = todayCount.toString()
        binding.tvOrderTrend.text = trendText

        binding.tvReadyToCheckCount.text = orders.count { it.status == OrderStatus.SIAP_DICEK }.toString()
        binding.tvWaitingCount.text = orders.count { it.status == OrderStatus.MENUNGGU_BALASAN }.toString()
        binding.tvConfirmedCount.text = orders.count { it.status == OrderStatus.TERKONFIRMASI }.toString()

        binding.tvStockAlertTitle.text =
            "${stockRepo.getOutStockCount()} habis · ${stockRepo.getLowStockCount()} menipis"
        binding.tvTotalProducts.text = FormatUtils.formatNumber(productRepo.getAllProductsWithVariants().size)
        binding.tvTotalStock.text = FormatUtils.formatNumber(stockRepo.getTotalStock())

        renderRecentSalesActivity(orders.sortedByDescending { it.waktuDibuat }.take(5))
    }

    private fun renderRecentSalesActivity(recentOrders: List<PesananWithItems>) {
        val ctx = context ?: return
        val container = binding.containerRecentSales
        container.removeAllViews()

        if (recentOrders.isEmpty()) {
            val tvEmpty = TextView(ctx).apply {
                text = "Belum ada aktivitas penjualan terbaru."
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(ctx, R.color.text_hint_on_light))
                val p = FormatUtils.dp(ctx, 14)
                setPadding(p, p, p, p)
            }
            container.addView(tvEmpty)
            return
        }

        val pastelPalette = listOf(
            Color.parseColor("#FCE7F3") to Color.parseColor("#9D174D"),
            Color.parseColor("#E0F2FE") to Color.parseColor("#075985"),
            Color.parseColor("#FEF3C7") to Color.parseColor("#92400E"),
            Color.parseColor("#DCFCE7") to Color.parseColor("#166534"),
            Color.parseColor("#EDE9FE") to Color.parseColor("#5B21B6")
        )

        recentOrders.forEachIndexed { idx, order ->
            val (bgPastel, fgPastel) = pastelPalette[idx % pastelPalette.size]
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    TransitionHelper.startDetailActivity(
                        requireActivity(),
                        Intent(ctx, OrderDetailActivity::class.java)
                            .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, order.idPesanan)
                            .putExtra("ORDER_CODE", order.kodePesanan)
                            .putExtra("IS_OWNER", true)
                    )
                }
            }

            val avatarSize = FormatUtils.dp(ctx, 40)
            val tvAvatar = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize)
                gravity = Gravity.CENTER
                text = order.namaPelanggan.firstOrNull()?.uppercase() ?: "P"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(fgPastel)
                setBackgroundResource(R.drawable.bg_avatar_circle)
                backgroundTintList = ColorStateList.valueOf(bgPastel)
            }

            val centerCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = FormatUtils.dp(ctx, 12)
                    marginEnd = FormatUtils.dp(ctx, 10)
                }
            }

            val tvBuyerAndCode = TextView(ctx).apply {
                text = "${order.namaPelanggan} · ${order.kodePesanan}"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val adminFirstName = order.namaAdmin.split(" ").firstOrNull().orEmpty().ifBlank { "Admin" }
            val tvSubInfo = TextView(ctx).apply {
                text = "${order.itemsSummary} · Admin: $adminFirstName · ${FormatUtils.formatTimeShort(order.waktuDibuat)}"
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(ctx, 2)
                }
            }
            centerCol.addView(tvBuyerAndCode)
            centerCol.addView(tvSubInfo)

            val rightCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            val tvAmount = TextView(ctx).apply {
                text = FormatUtils.formatRupiah(order.totalHarga)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
            }

            val (badgeLabel, badgeTextColor, badgeBgColor) = when {
                order.isShipped -> Triple("Dikirim", R.color.status_green, R.color.status_green_bg)
                order.status == OrderStatus.TERKONFIRMASI -> Triple("Terkonfirmasi", R.color.status_green, R.color.status_green_bg)
                order.status == OrderStatus.MENUNGGU_BALASAN -> Triple("Menunggu", R.color.status_warning, R.color.status_warning_bg)
                order.status == OrderStatus.SIAP_DICEK -> Triple("Siap Dicek", R.color.status_blue, R.color.status_blue_bg)
                else -> Triple("Dibatalkan", R.color.status_cancel, R.color.status_cancel_bg)
            }
            val tvStatusPill = TextView(ctx).apply {
                text = badgeLabel
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, badgeTextColor))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, badgeBgColor))
                setPadding(
                    FormatUtils.dp(ctx, 8),
                    FormatUtils.dp(ctx, 2),
                    FormatUtils.dp(ctx, 8),
                    FormatUtils.dp(ctx, 2)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(ctx, 4)
                }
            }
            rightCol.addView(tvAmount)
            rightCol.addView(tvStatusPill)

            row.addView(tvAvatar)
            row.addView(centerCol)
            row.addView(rightCol)
            container.addView(row)

            if (idx < recentOrders.lastIndex) {
                container.addView(View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        FormatUtils.dp(ctx, 1)
                    ).apply {
                        topMargin = FormatUtils.dp(ctx, 12)
                        bottomMargin = FormatUtils.dp(ctx, 12)
                    }
                    setBackgroundColor(ContextCompat.getColor(ctx, R.color.divider_stroke))
                })
            }
        }
    }

    private fun setupClickListeners() {
        binding.tvAvatar.setOnClickListener {
            TransitionHelper.startDetailActivity(
                requireActivity(),
                Intent(requireContext(), ProfileActivity::class.java).putExtra("IS_OWNER", true)
            )
        }

        binding.btnQuickReport.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navReport)
        }

        binding.btnQuickStock.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navStock)
        }

        binding.btnQuickCustomers.setOnClickListener {
            TransitionHelper.startDetailActivity(
                requireActivity(),
                Intent(requireContext(), CustomerListActivity::class.java)
            )
        }

        binding.btnQuickManageAdmin.setOnClickListener {
            TransitionHelper.startDetailActivity(
                requireActivity(),
                Intent(requireContext(), ManageAdminActivity::class.java)
            )
        }

        binding.cardOrdersToday.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navOrders)
        }

        binding.cardStockAlert.setOnClickListener {
            (activity as? TabHostNavigator)?.switchToTab(R.id.navStock)
        }
    }
}
