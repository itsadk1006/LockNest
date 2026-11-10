package com.lockee.myapplication

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import com.lockee.myapplication.ui.screens.resetpin.ResetPinActivity

class LockeeApp : Application() {

    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

            override fun onActivityStarted(activity: Activity) {
                startedActivities++
            }

            override fun onActivityResumed(activity: Activity) {
                // Do not intercept the LockScreen or PIN recovery/reset activity
                if (activity !is LockScreenActivity && activity !is ResetPinActivity && !LockStateManager.isLockeeUnlocked()) {

                    val intent = Intent(activity, LockScreenActivity::class.java).apply {
                        putExtra("LOCKED_APP_PACKAGE", packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    activity.startActivity(intent)

                    @Suppress("DEPRECATION")
                    activity.overridePendingTransition(0, 0)
                }
            }

            override fun onActivityPaused(activity: Activity) {}

            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)

                if (startedActivities == 0) {
                    LockStateManager.setLockeeUnlocked(false)
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}