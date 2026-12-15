package com.example.mobile

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.databinding.ActivityMainOwnerBinding
import com.example.mobile.ui.fragments.MonitorStockFragment
import com.example.mobile.ui.fragments.OrderListFragment
import com.example.mobile.ui.fragments.OwnerHomeFragment
import com.example.mobile.ui.fragments.SalesReportFragment
import com.example.mobile.util.RefreshableTab
import com.example.mobile.util.TabHostNavigator

class OwnerMainActivity : BaseActivity(), TabHostNavigator {

    private lateinit var binding: ActivityMainOwnerBinding
    private var activeTabId: Int = R.id.navHome
    private var activeFragment: Fragment? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainOwnerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        activeTabId = savedInstanceState?.getInt(STATE_ACTIVE_TAB, R.id.navHome) ?: R.id.navHome

        setupBottomNavListeners()
        attachKeyboardNavbarHider(
            rootView = binding.root,
            bottomNavView = binding.hostBottomNavOwner.root
        )

        if (savedInstanceState == null) {
            val initialTab = intent.getIntExtra(EXTRA_INITIAL_TAB, R.id.navHome)
            val initialFilter = intent.getStringExtra("FILTER_STATUS")
            switchToTab(initialTab, filterStatus = initialFilter, animate = false)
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
        val nav = binding.hostBottomNavOwner
        nav.navHome.setOnClickListener { switchToTab(R.id.navHome) }
        nav.navOrders.setOnClickListener { switchToTab(R.id.navOrders) }
        nav.navStock.setOnClickListener { switchToTab(R.id.navStock) }
        nav.navReport.setOnClickListener { switchToTab(R.id.navReport) }
    }

    fun updateBottomNavState(selectedTabId: Int) {
        val nav = binding.hostBottomNavOwner
        val activePink = Color.parseColor("#F472B6")
        val inactiveGray = Color.parseColor("#94A3B8")

        fun applyTabStyle(icon: ImageView, label: TextView, isActive: Boolean) {
            val color = if (isActive) activePink else inactiveGray
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(color))
            label.setTextColor(color)
            label.setTypeface(null, if (isActive) Typeface.BOLD else Typeface.NORMAL)
        }

        applyTabStyle(nav.ivNavHome, nav.tvNavHome, selectedTabId == R.id.navHome)
        applyTabStyle(nav.ivNavOrders, nav.tvNavOrders, selectedTabId == R.id.navOrders)
        applyTabStyle(nav.ivNavStock, nav.tvNavStock, selectedTabId == R.id.navStock)
        applyTabStyle(nav.ivNavReport, nav.tvNavReport, selectedTabId == R.id.navReport)
    }

    override fun switchToTab(tabId: Int, filterStatus: String?, draftOrderId: Long?) {
        switchToTab(tabId, filterStatus, animate = true)
    }

    private fun switchToTab(
        tabId: Int,
        filterStatus: String?,
        animate: Boolean
    ) {
        val tag = tagForTab(tabId)
        val fm = supportFragmentManager
        val existingTarget = fm.findFragmentByTag(tag)
        val current = activeFragment

        if (current != null && existingTarget === current) {
            if (tabId == R.id.navOrders && filterStatus != null) {
                (current as? OrderListFragment)?.applyStatusFilterExtra(filterStatus)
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
            tx.add(R.id.fragmentContainerOwner, created, tag)
            created
        }

        tx.commit()

        activeTabId = tabId
        activeFragment = target
        updateBottomNavState(tabId)

        if (existingTarget != null && tabId == R.id.navOrders && filterStatus != null) {
            (target as? OrderListFragment)?.applyStatusFilterExtra(filterStatus)
        }
    }

    private fun tagForTab(tabId: Int): String = when (tabId) {
        R.id.navOrders -> "owner_tab_orders"
        R.id.navStock -> "owner_tab_stock"
        R.id.navReport -> "owner_tab_report"
        else -> "owner_tab_home"
    }

    private fun createFragmentForTab(tabId: Int, filterStatus: String?): Fragment = when (tabId) {
        R.id.navOrders -> OrderListFragment.newInstance(isOwner = true, filterStatus = filterStatus)
        R.id.navStock -> MonitorStockFragment.newInstance(isOwner = true)
        R.id.navReport -> SalesReportFragment()
        else -> OwnerHomeFragment()
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "INITIAL_TAB"
        private const val STATE_ACTIVE_TAB = "state_active_tab"
    }
}
