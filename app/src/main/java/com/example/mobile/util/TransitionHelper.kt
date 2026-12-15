package com.example.mobile.util

import android.app.Activity
import android.content.Intent
import android.os.Build
import com.example.mobile.R

object TransitionHelper {

    fun startDetailActivity(activity: Activity, intent: Intent) {
        activity.startActivity(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(
                Activity.OVERRIDE_TRANSITION_OPEN,
                R.anim.detail_enter,
                R.anim.detail_exit
            )
        } else {
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(R.anim.detail_enter, R.anim.detail_exit)
        }
    }

    fun finishDetailActivity(activity: Activity) {
        activity.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(
                Activity.OVERRIDE_TRANSITION_CLOSE,
                R.anim.detail_pop_enter,
                R.anim.detail_pop_exit
            )
        } else {
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(R.anim.detail_pop_enter, R.anim.detail_pop_exit)
        }
    }
}
