package com.example.mobile

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.model.OrderStatus
import com.example.mobile.data.model.PesananWithItems
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.data.repository.LocalOrderRepository
import com.example.mobile.data.repository.LocalProductRepository
import com.example.mobile.data.repository.LocalStockRepository
import com.example.mobile.data.repository.OrderRepository
import com.example.mobile.data.repository.ProductRepository
import com.example.mobile.data.repository.StockRepository
import com.example.mobile.databinding.ActivityDashboardOwnerBinding
import com.example.mobile.util.BlurBitmapHelper
import com.example.mobile.util.FormatUtils
import java.util.Calendar

class DashboardOwnerActivity : BaseActivity() {

    private lateinit var binding: ActivityDashboardOwnerBinding
    private val stockRepo: StockRepository = LocalStockRepository.getInstance()
    private val orderRepo: OrderRepository = LocalOrderRepository.getInstance()
    private val productRepo: ProductRepository = LocalProductRepository.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDashboardOwnerBinding.inflate(layoutInflater)
        setContentView(binding.root)

          BottomNavHelper.setupOwnerNav(this, R.id.navHome)
        attachKeyboardNavbarHider(
            rootView = binding.root,
            bottomNavView = findViewById(R.id.bottomNavOwner)
        )

        BlurBitmapHelper.applyBlurredBackground(
            imageView = binding.ivOwnerBannerBg,
            drawableRes = R.drawable.bg_boutique_hero,
            blurRadiusPx = 6f,
            softwareScaleFactor = 0.35f,
            softwareBlurRadius = 3
        )

        setupClickListeners()
        refreshDashboardData()
    }

    override fun onResume() {
        super.onResume()
        refreshDashboardData()
        ApiSyncManager.pullAllFromServer { synced ->
            if (synced && !isFinishing) refreshDashboardData()
        }
    }

    private fun refreshDashboardData() {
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
        val container = binding.containerRecentSales
        container.removeAllViews()

        if (recentOrders.isEmpty()) {
            val tvEmpty = TextView(this).apply {
                text = "Belum ada aktivitas penjualan terbaru."
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(this@DashboardOwnerActivity, R.color.text_hint_on_light))
                val p = FormatUtils.dp(this@DashboardOwnerActivity, 14)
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
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    startActivity(
                        Intent(this@DashboardOwnerActivity, OrderDetailActivity::class.java)
                            .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, order.idPesanan)
                            .putExtra("ORDER_CODE", order.kodePesanan)
                            .putExtra("IS_OWNER", true)
                    )
                }
            }

            val avatarSize = FormatUtils.dp(this, 40)
            val tvAvatar = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize)
                gravity = Gravity.CENTER
                text = order.namaPelanggan.firstOrNull()?.uppercase() ?: "P"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(fgPastel)
                setBackgroundResource(R.drawable.bg_avatar_circle)
                backgroundTintList = ColorStateList.valueOf(bgPastel)
            }

            val centerCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = FormatUtils.dp(this@DashboardOwnerActivity, 12)
                    marginEnd = FormatUtils.dp(this@DashboardOwnerActivity, 10)
                }
            }

            val tvBuyerAndCode = TextView(this).apply {
                text = "${order.namaPelanggan} · ${order.kodePesanan}"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@DashboardOwnerActivity, R.color.text_primary))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val adminFirstName = order.namaAdmin.split(" ").firstOrNull().orEmpty().ifBlank { "Admin" }
            val tvSubInfo = TextView(this).apply {
                text = "${order.itemsSummary} · Admin: $adminFirstName · ${FormatUtils.formatTimeShort(order.waktuDibuat)}"
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@DashboardOwnerActivity, R.color.text_secondary))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(this@DashboardOwnerActivity, 2)
                }
            }
            centerCol.addView(tvBuyerAndCode)
            centerCol.addView(tvSubInfo)

            val rightCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            val tvAmount = TextView(this).apply {
                text = FormatUtils.formatRupiah(order.totalHarga)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@DashboardOwnerActivity, R.color.text_primary))
            }

            val (badgeLabel, badgeTextColor, badgeBgColor) = when {
                order.isShipped -> Triple("Dikirim", R.color.status_green, R.color.status_green_bg)
                order.status == OrderStatus.TERKONFIRMASI -> Triple("Terkonfirmasi", R.color.status_green, R.color.status_green_bg)
                order.status == OrderStatus.MENUNGGU_BALASAN -> Triple("Menunggu", R.color.status_warning, R.color.status_warning_bg)
                order.status == OrderStatus.SIAP_DICEK -> Triple("Siap Dicek", R.color.status_blue, R.color.status_blue_bg)
                else -> Triple("Dibatalkan", R.color.status_cancel, R.color.status_cancel_bg)
            }
            val tvStatusPill = TextView(this).apply {
                text = badgeLabel
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@DashboardOwnerActivity, badgeTextColor))
                setBackgroundResource(R.drawable.bg_pill_badge)
                backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(this@DashboardOwnerActivity, badgeBgColor)
                )
                setPadding(
                    FormatUtils.dp(this@DashboardOwnerActivity, 8),
                    FormatUtils.dp(this@DashboardOwnerActivity, 2),
                    FormatUtils.dp(this@DashboardOwnerActivity, 8),
                    FormatUtils.dp(this@DashboardOwnerActivity, 2)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = FormatUtils.dp(this@DashboardOwnerActivity, 4)
                }
            }
            rightCol.addView(tvAmount)
            rightCol.addView(tvStatusPill)

            row.addView(tvAvatar)
            row.addView(centerCol)
            row.addView(rightCol)
            container.addView(row)

            if (idx < recentOrders.lastIndex) {
                container.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        FormatUtils.dp(this@DashboardOwnerActivity, 1)
                    ).apply {
                        topMargin = FormatUtils.dp(this@DashboardOwnerActivity, 12)
                        bottomMargin = FormatUtils.dp(this@DashboardOwnerActivity, 12)
                    }
                    setBackgroundColor(ContextCompat.getColor(this@DashboardOwnerActivity, R.color.divider_stroke))
                })
            }
        }
    }

    private fun setupClickListeners() {
        binding.tvAvatar.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java).putExtra("IS_OWNER", true))
        }

        binding.btnQuickReport.setOnClickListener {
            startActivity(Intent(this, SalesReportActivity::class.java))
        }

        binding.btnQuickStock.setOnClickListener {
            startActivity(Intent(this, MonitorStockActivity::class.java).putExtra("IS_OWNER", true))
        }

        binding.btnQuickCustomers.setOnClickListener {
            startActivity(Intent(this, CustomerListActivity::class.java))
        }

        binding.btnQuickManageAdmin.setOnClickListener {
            startActivity(Intent(this, ManageAdminActivity::class.java))
        }

        binding.cardOrdersToday.setOnClickListener {
            startActivity(Intent(this, OrderListActivity::class.java).putExtra("IS_OWNER", true))
        }

        binding.cardStockAlert.setOnClickListener {
            startActivity(Intent(this, MonitorStockActivity::class.java).putExtra("IS_OWNER", true))
        }
    }
}
