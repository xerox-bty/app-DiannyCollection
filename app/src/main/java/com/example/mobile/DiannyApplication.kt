package com.example.mobile

import android.app.Application
import com.example.mobile.data.local.DiannyDbHelper
import com.example.mobile.data.local.SessionManager
import com.example.mobile.data.remote.ServerConfig

class DiannyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DiannyDbHelper.init(this)
        SessionManager.init(this)
        ServerConfig.init(this)
    }
}
