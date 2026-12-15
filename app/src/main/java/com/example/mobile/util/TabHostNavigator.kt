package com.example.mobile.util

interface TabHostNavigator {
    fun switchToTab(
        tabId: Int,
        filterStatus: String? = null,
        draftOrderId: Long? = null
    )
}

interface RefreshableTab {
    fun refreshData(force: Boolean = false)
}
