package com.example.mobile

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.databinding.ActivityMainAdminBinding
import com.example.mobile.ui.fragments.AdminHomeFragment
import com.example.mobile.ui.fragments.MonitorStockFragment
import com.example.mobile.ui.fragments.OrderListFragment
import com.example.mobile.ui.fragments.ProductListFragment
import com.example.mobile.ui.fragments.RecordOrderFragment
import com.example.mobile.util.RefreshableTab
import com.example.mobile.util.TabHostNavigator

class MainActivity : BaseActivity(), TabHostNavigator {

    private lateinit var binding: ActivityMainAdminBinding
    private var activeTabId: Int = R.id.navHome
    private var activeFragment: Fragment? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainAdminBinding.inflate(layoutInflater)
        setContentView(binding.root)

        activeTabId = savedInstanceState?.getInt(STATE_ACTIVE_TAB, R.id.navHome) ?: R.id.navHome

        setupBottomNavListeners()
        setupKeyboardInsetsVisibility()

        if (savedInstanceState == null) {
            val initialTab = intent.getIntExtra(EXTRA_INITIAL_TAB, R.id.navHome)
            val initialFilter = intent.getStringExtra("FILTER_STATUS")
            val initialDraft = intent.getLongExtra(RecordOrderActivity.EXTRA_DRAFT_ORDER_ID, -1L)
                .takeIf { it > 0L }
            switchToTab(initialTab, filterStatus = initialFilter, draftOrderId = initialDraft, animate = false)
        } else {
            activeFragment = supportFragmentManager.findFragmentByTag(tagForTab(activeTabId))
            updateBottomNavState(activeTabId)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (activeTabId != R.id.navHome) {
                    switchToTab(R.id.navHome)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        updateBottomNavState(activeTabId)
        ApiSyncManager.pullAllFromServer { synced ->
            if (synced && !isFinishing) {
                (activeFragment as? RefreshableTab)?.refreshData(force = true)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_ACTIVE_TAB, activeTabId)
    }

    private fun setupBottomNavListeners() {
        val nav = binding.hostBottomNavAdmin
        nav.navHome.setOnClickListener { switchToTab(R.id.navHome) }
        nav.navProducts.setOnClickListener { switchToTab(R.id.navProducts) }
        nav.navRecord.setOnClickListener { switchToTab(R.id.navRecord) }
        nav.navOrders.setOnClickListener { switchToTab(R.id.navOrders) }
        nav.navStock.setOnClickListener { switchToTab(R.id.navStock) }
    }

    private fun setupKeyboardInsetsVisibility() {
        attachKeyboardNavbarHider(
            rootView = binding.root,
            bottomNavView = binding.hostBottomNavAdmin.root
        )
    }

    fun updateBottomNavState(selectedTabId: Int) {
        val nav = binding.hostBottomNavAdmin
        val activePink = Color.parseColor("#F472B6")
        val inactiveGray = Color.parseColor("#94A3B8")

        fun applyTabStyle(icon: ImageView, label: TextView, isActive: Boolean) {
            val color = if (isActive) activePink else inactiveGray
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(color))
            label.setTextColor(color)
            label.setTypeface(null, if (isActive) Typeface.BOLD else Typeface.NORMAL)
        }

        applyTabStyle(nav.ivNavHome, nav.tvNavHome, selectedTabId == R.id.navHome)
        applyTabStyle(nav.ivNavProducts, nav.tvNavProducts, selectedTabId == R.id.navProducts)
        applyTabStyle(nav.ivNavOrders, nav.tvNavOrders, selectedTabId == R.id.navOrders)
        applyTabStyle(nav.ivNavStock, nav.tvNavStock, selectedTabId == R.id.navStock)

        // Khusus tombol tengah "+ Catat": ikon "+" selalu putih solid, teks "Catat" ikut pink saat aktif
        val recordActive = selectedTabId == R.id.navRecord
        ImageViewCompat.setImageTintList(nav.ivNavRecord, ColorStateList.valueOf(Color.WHITE))
        nav.tvNavRecord.setTextColor(if (recordActive) activePink else inactiveGray)
        nav.tvNavRecord.setTypeface(null, if (recordActive) Typeface.BOLD else Typeface.NORMAL)
    }

    override fun switchToTab(tabId: Int, filterStatus: String?, draftOrderId: Long?) {
        switchToTab(tabId, filterStatus, draftOrderId, animate = true)
    }

    private fun switchToTab(
        tabId: Int,
        filterStatus: String?,
        draftOrderId: Long?,
        animate: Boolean
    ) {
        val tag = tagForTab(tabId)
        val fm = supportFragmentManager
        val existingTarget = fm.findFragmentByTag(tag)
        val current = activeFragment

        if (current != null && existingTarget === current) {
            if (tabId == R.id.navOrders && filterStatus != null) {
                (current as? OrderListFragment)?.applyStatusFilterExtra(filterStatus)
            } else if (tabId == R.id.navRecord && draftOrderId != null) {
                (current as? RecordOrderFragment)?.loadDraftById(draftOrderId)
            }
            updateBottomNavState(tabId)
            return
        }

        val tx = fm.beginTransaction()
        if (animate) {
            tx.setCustomAnimations(R.anim.tab_fade_in, R.anim.tab_fade_out)
        }

        if (current != null) {
            tx.hide(current)
        }

        val target: Fragment = if (existingTarget != null) {
            tx.show(existingTarget)
            existingTarget
        } else {
            val created = createFragmentForTab(tabId, filterStatus)
            tx.add(R.id.fragmentContainerAdmin, created, tag)
            created
        }

        tx.commit()

        activeTabId = tabId
        activeFragment = target
        updateBottomNavState(tabId)

        if (existingTarget != null && tabId == R.id.navOrders && filterStatus != null) {
            (target as? OrderListFragment)?.applyStatusFilterExtra(filterStatus)
        }
        if (tabId == R.id.navRecord && draftOrderId != null) {
            (target as? RecordOrderFragment)?.loadDraftById(draftOrderId)
        }
    }

    private fun tagForTab(tabId: Int): String = when (tabId) {
        R.id.navProducts -> "admin_tab_products"
        R.id.navRecord -> "admin_tab_record"
        R.id.navOrders -> "admin_tab_orders"
        R.id.navStock -> "admin_tab_stock"
        else -> "admin_tab_home"
    }

    private fun createFragmentForTab(tabId: Int, filterStatus: String?): Fragment = when (tabId) {
        R.id.navProducts -> ProductListFragment()
        R.id.navRecord -> RecordOrderFragment()
        R.id.navOrders -> OrderListFragment.newInstance(isOwner = false, filterStatus = filterStatus)
        R.id.navStock -> MonitorStockFragment.newInstance(isOwner = false)
        else -> AdminHomeFragment()
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "INITIAL_TAB"
        private const val STATE_ACTIVE_TAB = "state_active_tab"
    }
}
