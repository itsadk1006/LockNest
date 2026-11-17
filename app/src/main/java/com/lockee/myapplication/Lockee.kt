package com.lockee.myapplication

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.lockee.myapplication.security.recovery.AccountSecurityManager
import com.lockee.myapplication.ui.screens.resetpin.ResetPinActivity

class LockeeApp : Application() {

    private var startedActivities = 0
    private val handler = Handler(Looper.getMainLooper())

    private val lockRunnable = Runnable {
        val isExternalFlowActive = LockStateManager.isAwaitingExternalAuth ||
                LockStateManager.isAwaitingEmailVerification()
        if (startedActivities == 0 && !isExternalFlowActive) {
            LockStateManager.setLockeeUnlocked(false)
        }
    }

    private val emailAuthTimeoutRunnable = Runnable {
        if (LockStateManager.isEmailVerificationExpired()) {
            LockStateManager.stopAwaitingEmailVerification()
            LockStateManager.setLockeeUnlocked(false)
        }
    }

    companion object {
        private var instance: LockeeApp? = null

        fun scheduleEmailAuthTimeout(timeoutMs: Long = 300_000L) {
            instance?.let { app ->
                LockStateManager.startAwaitingEmailVerification(timeoutMs)
                app.handler.removeCallbacks(app.emailAuthTimeoutRunnable)
                app.handler.postDelayed(app.emailAuthTimeoutRunnable, timeoutMs)
            }
        }

        fun cancelEmailAuthTimeout() {
            instance?.let { app ->
                app.handler.removeCallbacks(app.emailAuthTimeoutRunnable)
                LockStateManager.stopAwaitingEmailVerification()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this

        // Initialize Firebase App Check: Debug provider in debug mode, Play Integrity in release mode
        try {
            val appCheck = FirebaseAppCheck.getInstance()
            val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            if (isDebuggable) {
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.d("LockNestAppCheck", "Initialized Firebase App Check with DebugAppCheckProviderFactory")
            } else {
                appCheck.installAppCheckProviderFactory(
                    PlayIntegrityAppCheckProviderFactory.getInstance()
                )
                Log.d("LockNestAppCheck", "Initialized Firebase App Check with PlayIntegrityAppCheckProviderFactory")
            }
        } catch (e: Exception) {
            Log.w("LockNestAppCheck", "App Check initialization warning", e)
        }

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

            override fun onActivityStarted(activity: Activity) {
                handler.removeCallbacks(lockRunnable)
                startedActivities++
            }

            override fun onActivityResumed(activity: Activity) {
                // If email verification deadline expired while in background, actively force relock
                if (LockStateManager.isEmailVerificationExpired()) {
                    cancelEmailAuthTimeout()
                    LockStateManager.setLockeeUnlocked(false)
                }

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
