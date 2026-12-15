package com.example.mobile

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.mobile.data.local.SessionManager

object BottomNavHelper {

    fun resolveIsOwner(activity: Activity): Boolean {
        val currentUser = SessionManager.getInstance().getCurrentUser()
        return if (currentUser != null) {
            SessionManager.getInstance().isOwner()
        } else {
            activity.intent.getBooleanExtra("IS_OWNER", false)
        }
    }

    fun bindAdminTabs(
        activity: Activity,
        initialActiveId: Int,
        onTabSelected: (Int) -> Unit
    ) {
        val root = activity.findViewById<View>(R.id.bottomNavAdmin) ?: activity.window.decorView
        val tabIds = listOf(R.id.navHome, R.id.navProducts, R.id.navRecord, R.id.navOrders, R.id.navStock)
        highlightAdminBar(activity, initialActiveId)
        tabIds.forEach { tabId ->
            root.findViewById<View>(tabId)?.setOnClickListener {
                onTabSelected(tabId)
            }
        }
    }

    fun highlightAdminBar(activity: Activity, activeItemId: Int) {
        val root = activity.findViewById<View>(R.id.bottomNavAdmin) ?: activity.window.decorView
        highlightAdminTab(activity, root.findViewById(R.id.navHome), activeItemId == R.id.navHome)
        highlightAdminTab(activity, root.findViewById(R.id.navProducts), activeItemId == R.id.navProducts)
        highlightAdminTab(activity, root.findViewById(R.id.navRecord), activeItemId == R.id.navRecord)
        highlightAdminTab(activity, root.findViewById(R.id.navOrders), activeItemId == R.id.navOrders)
        highlightAdminTab(activity, root.findViewById(R.id.navStock), activeItemId == R.id.navStock)
    }

    fun bindOwnerTabs(
        activity: Activity,
        initialActiveId: Int,
        onTabSelected: (Int) -> Unit
    ) {
        val root = activity.findViewById<View>(R.id.bottomNavOwner) ?: activity.window.decorView
        val tabIds = listOf(R.id.navHome, R.id.navOrders, R.id.navStock, R.id.navReport)
        highlightOwnerBar(activity, initialActiveId)
        tabIds.forEach { tabId ->
            root.findViewById<View>(tabId)?.setOnClickListener {
                onTabSelected(tabId)
            }
        }
    }

    fun highlightOwnerBar(activity: Activity, activeItemId: Int) {
        val root = activity.findViewById<View>(R.id.bottomNavOwner) ?: activity.window.decorView
        highlightOwnerTab(activity, root.findViewById(R.id.navHome), activeItemId == R.id.navHome)
        highlightOwnerTab(activity, root.findViewById(R.id.navOrders), activeItemId == R.id.navOrders)
        highlightOwnerTab(activity, root.findViewById(R.id.navStock), activeItemId == R.id.navStock)
        highlightOwnerTab(activity, root.findViewById(R.id.navReport), activeItemId == R.id.navReport)
    }

    fun setupAdminNav(activity: Activity, activeItemId: Int) {
        val root = activity.findViewById<View>(R.id.bottomNavAdmin) ?: activity.window.decorView
        val navHome = root.findViewById<View>(R.id.navHome)
        val navProducts = root.findViewById<View>(R.id.navProducts)
        val navRecord = root.findViewById<View>(R.id.navRecord)
        val navOrders = root.findViewById<View>(R.id.navOrders)
        val navStock = root.findViewById<View>(R.id.navStock)

        highlightAdminTab(activity, navHome, activeItemId == R.id.navHome)
        highlightAdminTab(activity, navProducts, activeItemId == R.id.navProducts)
        highlightAdminTab(activity, navRecord, activeItemId == R.id.navRecord)
        highlightAdminTab(activity, navOrders, activeItemId == R.id.navOrders)
        highlightAdminTab(activity, navStock, activeItemId == R.id.navStock)

        navHome?.setOnClickListener {
            if (activeItemId != R.id.navHome) {
                activity.startActivity(Intent(activity, DashboardAdminActivity::class.java))
                activity.finish()
            }
        }
        navProducts?.setOnClickListener {
            if (activeItemId != R.id.navProducts) {
                activity.startActivity(Intent(activity, ProductListActivity::class.java))
                activity.finish()
            }
        }
        navRecord?.setOnClickListener {
            if (activeItemId != R.id.navRecord) {
                activity.startActivity(Intent(activity, RecordOrderActivity::class.java))
                activity.finish()
            }
        }
        navOrders?.setOnClickListener {
            if (activeItemId != R.id.navOrders) {
                activity.startActivity(
                    Intent(activity, OrderListActivity::class.java).putExtra("IS_OWNER", false)
                )
                activity.finish()
            }
        }
        navStock?.setOnClickListener {
            if (activeItemId != R.id.navStock) {
                activity.startActivity(
                    Intent(activity, MonitorStockActivity::class.java).putExtra("IS_OWNER", false)
                )
                activity.finish()
            }
        }
    }

    fun setupOwnerNav(activity: Activity, activeItemId: Int) {
        val root = activity.findViewById<View>(R.id.bottomNavOwner) ?: activity.window.decorView
        val navHome = root.findViewById<View>(R.id.navHome)
        val navOrders = root.findViewById<View>(R.id.navOrders)
        val navStock = root.findViewById<View>(R.id.navStock)
        val navReport = root.findViewById<View>(R.id.navReport)

        highlightOwnerTab(activity, navHome, activeItemId == R.id.navHome)
        highlightOwnerTab(activity, navOrders, activeItemId == R.id.navOrders)
        highlightOwnerTab(activity, navStock, activeItemId == R.id.navStock)
        highlightOwnerTab(activity, navReport, activeItemId == R.id.navReport)

        navHome?.setOnClickListener {
            if (activeItemId != R.id.navHome) {
                activity.startActivity(Intent(activity, DashboardOwnerActivity::class.java))
                activity.finish()
            }
        }
        navOrders?.setOnClickListener {
            if (activeItemId != R.id.navOrders) {
                activity.startActivity(
                    Intent(activity, OrderListActivity::class.java).putExtra("IS_OWNER", true)
                )
                activity.finish()
            }
        }
        navStock?.setOnClickListener {
            if (activeItemId != R.id.navStock) {
                activity.startActivity(
                    Intent(activity, MonitorStockActivity::class.java).putExtra("IS_OWNER", true)
                )
                activity.finish()
            }
        }
        navReport?.setOnClickListener {
            if (activeItemId != R.id.navReport) {
                activity.startActivity(Intent(activity, SalesReportActivity::class.java))
                activity.finish()
            }
        }
    }

    fun setupSharedNav(activity: Activity, isOwner: Boolean, activeItemId: Int) {
        val adminContainer = activity.findViewById<View>(R.id.bottomNavAdmin)
        val ownerContainer = activity.findViewById<View>(R.id.bottomNavOwner)

        if (isOwner) {
            adminContainer?.visibility = View.GONE
            ownerContainer?.visibility = View.VISIBLE
            setupOwnerNav(activity, activeItemId)
        } else {
            ownerContainer?.visibility = View.GONE
            adminContainer?.visibility = View.VISIBLE
            setupAdminNav(activity, activeItemId)
        }
    }

    private fun highlightAdminTab(activity: Activity, tabView: View?, isActive: Boolean) {
        if (tabView == null) return
        val colorSelector = ContextCompat.getColorStateList(activity, R.color.nav_item_color_selector)
        val whiteColor = ContextCompat.getColor(activity, android.R.color.white)

        val recordIconView = tabView.findViewById<ImageView>(R.id.ivNavRecord)
        val iconView = tabView.findViewById<ImageView>(R.id.ivNavHome)
            ?: tabView.findViewById<ImageView>(R.id.ivNavProducts)
            ?: tabView.findViewById<ImageView>(R.id.ivNavOrders)
            ?: tabView.findViewById<ImageView>(R.id.ivNavStock)

        val textView = tabView.findViewById<TextView>(R.id.tvNavHome)
            ?: tabView.findViewById<TextView>(R.id.tvNavProducts)
            ?: tabView.findViewById<TextView>(R.id.tvNavRecord)
            ?: tabView.findViewById<TextView>(R.id.tvNavOrders)
            ?: tabView.findViewById<TextView>(R.id.tvNavStock)

        tabView.isSelected = isActive
        if (recordIconView != null) {
            recordIconView.imageTintList = ColorStateList.valueOf(whiteColor)
        } else {
            iconView?.imageTintList = colorSelector
            iconView?.isSelected = isActive
        }
        if (colorSelector != null) {
            textView?.setTextColor(colorSelector)
        }
        textView?.isSelected = isActive
        textView?.paint?.isFakeBoldText = isActive
    }

    private fun highlightOwnerTab(activity: Activity, tabView: View?, isActive: Boolean) {
        if (tabView == null) return
        val colorSelector = ContextCompat.getColorStateList(activity, R.color.nav_item_color_selector)

        val iconView = tabView.findViewById<ImageView>(R.id.ivNavHome)
            ?: tabView.findViewById<ImageView>(R.id.ivNavOrders)
            ?: tabView.findViewById<ImageView>(R.id.ivNavStock)
            ?: tabView.findViewById<ImageView>(R.id.ivNavReport)

        val textView = tabView.findViewById<TextView>(R.id.tvNavHome)
            ?: tabView.findViewById<TextView>(R.id.tvNavOrders)
            ?: tabView.findViewById<TextView>(R.id.tvNavStock)
            ?: tabView.findViewById<TextView>(R.id.tvNavReport)

        tabView.isSelected = isActive
        iconView?.imageTintList = colorSelector
        iconView?.isSelected = isActive
        if (colorSelector != null) {
            textView?.setTextColor(colorSelector)
        }
        textView?.isSelected = isActive
        textView?.paint?.isFakeBoldText = isActive
    }
}
