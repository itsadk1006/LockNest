package com.lockee.myapplication

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.lockee.myapplication.security.recovery.AccountSecurityManager
import com.lockee.myapplication.ui.screens.resetpin.ResetPinActivity

class LockeeApp : Application() {

    private var startedActivities = 0
    private val handler = Handler(Looper.getMainLooper())
    private val lockRunnable = Runnable {
        if (startedActivities == 0 && !LockStateManager.isAwaitingExternalAuth) {
            LockStateManager.setLockeeUnlocked(false)
        }
    }

    override fun onCreate() {
        super.onCreate()

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

            override fun onActivityStarted(activity: Activity) {
                handler.removeCallbacks(lockRunnable)
                startedActivities++
            }

            override fun onActivityResumed(activity: Activity) {
                // Do not intercept the LockScreen or PIN recovery/reset activity, and do not intercept before initial security setup is completed
                if (activity !is LockScreenActivity &&
                    activity !is ResetPinActivity &&
                    AccountSecurityManager.isSecuritySetupComplete(this@LockeeApp) &&
                    !LockStateManager.isLockeeUnlocked()
                ) {
                    val intent = Intent(activity, LockScreenActivity::class.java).apply {
                        putExtra("LOCKED_APP_PACKAGE", packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    activity.startActivity(intent)

                    @Suppress("DEPRECATION")
                    activity.overridePendingTransition(0, 0)
                }
            }

            override fun onActivityPaused(activity: Activity) {}

            override fun onActivityStopped(activity: Activity) {
                if (activity.isChangingConfigurations) {
                    return
                }
                startedActivities = (startedActivities - 1).coerceAtLeast(0)

                if (startedActivities == 0) {
                    // Debounce locking by 1000ms to allow smooth intra-app Activity transitions
                    // without spuriously locking on Android 16 or during activity launches
                    handler.removeCallbacks(lockRunnable)
                    handler.postDelayed(lockRunnable, 1000L)
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
