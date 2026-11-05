package com.lockee.myapplication

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityEvent
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.ProfileManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AppLockService : AccessibilityService() {

    private var lastForegroundPackage: String = ""
    private val scope = CoroutineScope(Dispatchers.IO)

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && event.packageName != null) {
            val currentPackage = event.packageName.toString()

            if (lastForegroundPackage.isNotEmpty() && lastForegroundPackage != currentPackage) {
                if (currentPackage != applicationContext.packageName) {
                    LockStateManager.clearSession(lastForegroundPackage)
                }
            }
            lastForegroundPackage = currentPackage

            if (currentPackage == applicationContext.packageName || isHomeScreen(currentPackage)) return

            if (LockStateManager.isSessionUnlocked(currentPackage)) return

            val activeProfile = ProfileManager.getActiveProfile(this)
            val isLockedByProfile = activeProfile?.lockedApps?.any { it.packageName == currentPackage } == true
            val isGloballyBlocked = LockStateManager.isAppGloballyBlocked(this, currentPackage)

            if (isLockedByProfile || isGloballyBlocked) {
                val lockIntent = Intent(this, LockScreenActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    putExtra("LOCKED_APP_PACKAGE", currentPackage)
                }
                startActivity(lockIntent)

                scope.launch {
                    val appName = getAppName(currentPackage)
                    ActivityLogManager.logEvent(
                        applicationContext,
                        ActivityLogEntry(
                            profileName = activeProfile?.name,
                            appName = appName,
                            packageName = currentPackage,
                            timestamp = System.currentTimeMillis(),
                            successful = false
                        )
                    )
                }
            }
        }
    }

    private fun getAppName(packageName: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            appInfo.loadLabel(packageManager).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            packageName
        }
    }

    private fun isHomeScreen(packageName: String): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = packageManager.resolveActivity(intent, 0)
        return resolveInfo != null && resolveInfo.activityInfo.packageName == packageName
    }

    override fun onInterrupt() {}
}